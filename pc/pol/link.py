"""Finds the phone on the local network (or via USB ADB / manual VPN host)
and keeps one Wire v2 encrypted session with it.

Improvements in v2:
  * Virtual network adapters (WSL, Docker, Hyper-V, VMware, VirtualBox) are
    deprioritized so QR codes always carry real Wi-Fi/Ethernet addresses first.
  * UDP discovery packets (`where` / `here`) are authenticated with HMAC-SHA256
    bound to a fresh challenge nonce so LAN attackers cannot spoof or drop sessions.
  * Supports multiple paired phones, manual/VPN peer IPs (e.g. Tailscale/WireGuard),
    and automatic USB ADB bridge fallback when Wi-Fi AP isolation blocks LAN traffic.
  * Supports multiplexed binary frames (`send_bin` / `on_bin`) alongside JSON RPC.
"""
import asyncio
import base64
import hmac
import ipaddress
import json
import logging
import os
import secrets
import shutil
import socket
import subprocess
import threading
import time
from urllib.parse import quote

import psutil

from . import APP_VERSION, PHONE_PORT, TCP_PORT, wire

log = logging.getLogger("pol.link")

PAIRING_SECONDS = 600
PING_EVERY = 25
DEAD_AFTER = 70
USB_FORWARD_PORT = 47829

PC_CAPS = [
    "clipboard", "files", "photos", "contacts", "search_sms",
    "calls_log", "media", "notif_img", "notif_actions", "binary",
]

_VIRTUAL_HINTS = (
    "vethernet", "wsl", "docker", "vmware", "vmnet", "virtualbox", "vbox",
    "hyper-v", "loopback", "bluetooth", "teredo", "isatap", "npcap", "hamachi",
)


class Offline(Exception):
    pass


def _is_virtual_iface(name: str) -> bool:
    low = (name or "").lower()
    return any(h in low for h in _VIRTUAL_HINTS)


def lan_addresses():
    """[(ip, broadcast)] for every private IPv4 network this PC is on, physical LANs first."""
    found = []
    stats = psutil.net_if_stats()
    for name, addrs in psutil.net_if_addrs().items():
        st = stats.get(name)
        if st is None or not st.isup:
            continue
        virt = _is_virtual_iface(name)
        for a in addrs:
            if a.family != socket.AF_INET or not a.netmask:
                continue
            try:
                ip = ipaddress.ip_address(a.address)
                net = ipaddress.ip_network(f"{a.address}/{a.netmask}", strict=False)
            except ValueError:
                continue
            if not ip.is_private or ip.is_loopback or ip.is_link_local or net.prefixlen >= 31:
                continue
            found.append((a.address, str(net.broadcast_address), virt, name.lower()))

    def rank(item):
        ip, _, virt, lname = item
        wifi_bonus = 0 if ("wi-fi" in lname or "wifi" in lname or "wlan" in lname or "ethernet" in lname) else 1
        ip_rank = 0 if ip.startswith("192.168.") else 1 if ip.startswith("10.") else 2
        return (1 if virt else 0, wifi_bonus, ip_rank, ip)

    ranked = sorted(found, key=rank)
    # Prefer physical interfaces; fall back to virtual only if zero physical exist
    physical = [(ip, bcast) for ip, bcast, virt, _ in ranked if not virt]
    return physical if physical else [(ip, bcast) for ip, bcast, _, _ in ranked]


def find_adb() -> str:
    found = shutil.which("adb")
    if found:
        return found
    local = os.environ.get("LOCALAPPDATA", "")
    candidate = os.path.join(local, "Android", "Sdk", "platform-tools", "adb.exe")
    return candidate if os.path.exists(candidate) else ""


class _Session:
    def __init__(self, chan, dialed_by, pair_id, transport="wifi"):
        self.chan = chan
        self.dialed_by = dialed_by
        self.pair_id = pair_id
        self.transport = transport
        self.info = {}
        self.last_rx = time.monotonic()
        self.latency_ms = -1
        self._ping_sent = 0.0


class Link:
    def __init__(self, store, emit, on_bin=None):
        self.store = store
        self.emit = emit            # emit(event_name, data) on the loop thread
        self.on_bin = on_bin        # on_bin(xfer_id: int, chunk: bytes) on loop thread
        self.loop = None
        self.session = None
        self.pending = None         # {"id", "psk", "until"}
        self.port = TCP_PORT
        self.hostname = socket.gethostname()
        self._rid = 0
        self._waiters = {}
        self._dialing = False
        self._wake = None
        self._udp = None
        self._probe_nonces = {}     # nonce_b64 -> (pair_id, monotonic_ts)
        self._last_usb_try = 0.0

    # ---------------------------------------------------------------- lifecycle

    async def run(self):
        self.loop = asyncio.get_running_loop()
        self._wake = asyncio.Event()
        server = None
        for port in range(TCP_PORT, TCP_PORT + 10):
            try:
                server = await asyncio.start_server(self._on_client, "0.0.0.0", port)
                self.port = port
                break
            except OSError:
                continue
        if server is None:
            log.error("no free TCP port; the phone can still be reached by probe")
        self._open_udp()
        self.emit("state", self.state())
        await self._probe_loop()

    def _open_udp(self):
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.setsockopt(socket.SOL_SOCKET, socket.SO_BROADCAST, 1)
        try:
            sock.bind(("0.0.0.0", self.port))
        except OSError:
            sock.bind(("0.0.0.0", 0))
        self._udp = sock
        threading.Thread(target=self._udp_reader, name="pol-udp", daemon=True).start()

    def _udp_reader(self):
        while True:
            try:
                data, addr = self._udp.recvfrom(2048)
            except ConnectionResetError:
                continue
            except OSError:
                return
            try:
                msg = json.loads(data)
            except ValueError:
                continue
            if isinstance(msg, dict) and msg.get("pol") in (1, wire.VERSION):
                self.loop.call_soon_threadsafe(self._on_udp, msg, addr)

    # ------------------------------------------------------------------ pairing

    def _lookup(self, pair_id):
        dev = self.store.get_device(pair_id)
        if dev:
            return dev["psk"]
        pend = self.pending
        if pend and pend["id"] == pair_id and pend["until"] > time.monotonic():
            return pend["psk"]
        return None

    def start_pairing(self):
        hosts = [ip for ip, _ in lan_addresses()][:4]
        if not hosts:
            return {"error": "no_network"}
        self.pending = {
            "id": secrets.token_hex(6),
            "psk": os.urandom(32),
            "until": time.monotonic() + PAIRING_SECONDS,
        }
        key = base64.urlsafe_b64encode(self.pending["psk"]).decode().rstrip("=")
        uri = (
            f"pol://pair?v={wire.VERSION}&id={self.pending['id']}&k={key}"
            f"&h={','.join(hosts)}&p={self.port}&n={quote(self.hostname)}"
        )
        self._wake.set()
        self.emit("state", self.state())
        return {"uri": uri, "hosts": hosts, "port": self.port}

    def cancel_pairing(self):
        self.pending = None
        self.emit("state", self.state())

    def reconnect_now(self):
        sess = self.session
        if sess:
            sess.chan.close()
        self._last_usb_try = 0.0
        if self._wake:
            self._wake.set()

    def switch_device(self, pair_id: str) -> bool:
        if not self.store.select_device(pair_id):
            return False
        sess = self.session
        if sess and sess.pair_id != pair_id:
            sess.chan.close()
        if self._wake:
            self._wake.set()
        self.emit("state", self.state())
        return True

    def set_manual_host(self, host: str):
        dev = self.store.device
        if not dev:
            return
        dev["manual_host"] = (host or "").strip()
        self.store.save()
        if self._wake:
            self._wake.set()
        self.emit("state", self.state())

    async def unpair(self, pair_id=None):
        target = pair_id or (self.store.device["id"] if self.store.device else None)
        sess = self.session
        if sess and (target is None or sess.pair_id == target):
            try:
                await sess.chan.send({"t": "unpair"})
            except Exception:
                pass
            sess.chan.close()
        if target:
            self.store.remove_device(target)
        else:
            self.store.device = None
            self.store.save()
        self.emit("state", self.state())

    # ------------------------------------------------------------------ probing

    async def _probe_loop(self):
        while True:
            now = time.monotonic()
            pend = self.pending
            if pend and pend["until"] <= now:
                self.pending = pend = None
                self.emit("state", self.state())
            # Prune old probe nonces (>30s)
            self._probe_nonces = {k: v for k, v in self._probe_nonces.items() if now - v[1] < 30}

            if self.session is None:
                candidates = []
                dev = self.store.device
                if dev:
                    candidates.append((dev["id"], dev["psk"], dev.get("last_ip", ""), dev.get("manual_host", "")))
                if pend:
                    candidates.append((pend["id"], pend["psk"], "", ""))
                if candidates:
                    self._send_probes(candidates)
                # Direct dial manual/VPN host (broadcast won't reach across VPN/Tailscale)
                if dev and dev.get("manual_host") and not self._dialing:
                    self._dialing = True
                    self.loop.create_task(self._dial(dev["manual_host"], PHONE_PORT, dev["id"], dev["psk"], "vpn"))
                # Optional USB ADB fallback
                elif (
                    dev
                    and self.store.settings_copy().get("usb_fallback", True)
                    and not self._dialing
                    and now - self._last_usb_try >= 8.0
                ):
                    self._last_usb_try = now
                    self.loop.create_task(self._try_usb_bridge(dev))

            delay = 30 if self.session else (1.5 if pend else 3)
            try:
                await asyncio.wait_for(self._wake.wait(), delay)
            except asyncio.TimeoutError:
                pass
            self._wake.clear()

    def _send_probes(self, candidates):
        bcasts = {bcast for _, bcast in lan_addresses()}
        ts = int(time.time())
        now = time.monotonic()
        for pair_id, psk, last_ip, manual_host in candidates:
            nonce = os.urandom(16)
            nonce_b64 = wire.b64e(nonce)
            self._probe_nonces[nonce_b64] = (pair_id, now)
            mac = wire.udp_where_mac(psk, pair_id, self.port, ts, nonce)
            data = json.dumps({
                "pol": wire.VERSION,
                "q": "where",
                "id": pair_id,
                "p": self.port,
                "n": nonce_b64,
                "ts": ts,
                "mac": mac,
            }, separators=(",", ":")).encode("utf-8")
            targets = set(bcasts)
            if last_ip:
                targets.add(last_ip)
            if manual_host:
                targets.add(manual_host)
            for target in targets:
                try:
                    self._udp.sendto(data, (target, PHONE_PORT))
                except OSError:
                    pass

    async def _try_usb_bridge(self, dev):
        adb = find_adb()
        if not adb:
            return
        flags = getattr(subprocess, "CREATE_NO_WINDOW", 0)

        def setup():
            res = subprocess.run([adb, "devices"], capture_output=True, text=True, timeout=3, creationflags=flags)
            lines = [ln.strip() for ln in res.stdout.splitlines()[1:] if ln.strip().endswith("\tdevice")]
            if not lines:
                return False
            subprocess.run([adb, "reverse", f"tcp:{self.port}", f"tcp:{self.port}"],
                           capture_output=True, timeout=3, creationflags=flags)
            r2 = subprocess.run([adb, "forward", f"tcp:{USB_FORWARD_PORT}", f"tcp:{PHONE_PORT}"],
                                capture_output=True, timeout=3, creationflags=flags)
            return r2.returncode == 0

        try:
            ok = await self.loop.run_in_executor(None, setup)
        except Exception:
            return
        if ok and self.session is None and not self._dialing:
            self._dialing = True
            await self._dial("127.0.0.1", USB_FORWARD_PORT, dev["id"], dev["psk"], "usb")

    def _on_udp(self, msg, addr):
        if msg.get("q") == "show" and addr[0] == "127.0.0.1":
            self.emit("show", {})
            return
        if msg.get("pol") != wire.VERSION or msg.get("a") != "here":
            return
        if self.session is not None or self._dialing:
            return
        pair_id = str(msg.get("id", ""))
        psk = self._lookup(pair_id)
        port = msg.get("p")
        nonce_b64 = msg.get("n")
        mac = msg.get("mac")
        if psk is None or not isinstance(port, int) or not isinstance(nonce_b64, str) or not isinstance(mac, str):
            return
        entry = self._probe_nonces.get(nonce_b64)
        if not entry or entry[0] != pair_id:
            return
        try:
            nonce = wire.b64d(nonce_b64)
        except Exception:
            return
        expected = wire.udp_here_mac(psk, pair_id, port, nonce)
        if not hmac.compare_digest(expected, mac):
            log.warning("rejected spoofed UDP 'here' from %s", addr[0])
            return
        self._dialing = True
        self.loop.create_task(self._dial(addr[0], port, pair_id, psk, "wifi"))

    async def _dial(self, ip, port, pair_id, psk, transport="wifi"):
        try:
            reader, writer = await asyncio.wait_for(asyncio.open_connection(ip, port), 4)
            chan = await wire.dial(reader, writer, pair_id, psk)
        except Exception as exc:
            log.info("dial %s:%s failed: %s", ip, port, type(exc).__name__)
            return
        finally:
            self._dialing = False
        await self._serve(chan, "pc", pair_id, transport)

    async def _on_client(self, reader, writer):
        try:
            chan, pair_id = await wire.accept(reader, writer, self._lookup)
        except Exception:
            writer.close()
            return
        transport = "usb" if chan.peer_ip == "127.0.0.1" else "wifi"
        await self._serve(chan, "phone", pair_id, transport)

    # ------------------------------------------------------------------ session

    async def _serve(self, chan, dialed_by, pair_id, transport="wifi"):
        try:
            first = await asyncio.wait_for(chan.recv(), 8)
            if first.get("t") != "hello":
                raise wire.WireError("expected hello")
        except Exception:
            chan.close()
            return

        old = self.session
        if old is not None and not old.chan.closed:
            if old.pair_id == pair_id and old.dialed_by == "phone" and dialed_by == "pc":
                chan.close()
                return
            old.chan.close()

        sess = _Session(chan, dialed_by, pair_id, transport)
        sess.info = {k: v for k, v in first.items() if k != "t"}
        self.session = sess
        self._remember(pair_id, first, "" if transport == "usb" else chan.peer_ip)
        ping = None
        try:
            await chan.send({"t": "hello", "name": self.hostname, "ver": APP_VERSION, "caps": PC_CAPS})
            log.info("phone connected (dialled by %s, transport=%s)", dialed_by, transport)
            log.info("phone allows: %s", sess.info.get("perms"))
            self.emit("state", self.state())
            ping = self.loop.create_task(self._ping(sess))
            while True:
                ftype, payload = await chan.recv_frame()
                sess.last_rx = time.monotonic()
                if ftype == wire.FRAME_BIN:
                    if self.on_bin:
                        xfer_id, chunk = payload
                        self.on_bin(xfer_id, chunk)
                else:
                    self._dispatch(sess, payload)
        except (asyncio.IncompleteReadError, OSError, wire.WireError, ValueError):
            pass
        finally:
            if ping:
                ping.cancel()
            chan.close()
            if self.session is sess:
                self.session = None
                for fut in self._waiters.values():
                    if not fut.done():
                        fut.set_exception(Offline())
                log.info("phone disconnected")
                self.emit("state", self.state())
                self._wake.set()

    def _remember(self, pair_id, hello, ip):
        pend = self.pending
        name = str(hello.get("name") or hello.get("model") or "")
        if pend and pend["id"] == pair_id:
            self.store.device = {
                "id": pair_id,
                "psk": pend["psk"],
                "name": name,
                "last_ip": ip,
                "manual_host": "",
                "read_up_to": {},
            }
            self.pending = None
            self.store.save()
            self.emit("paired", {"name": name, "id": pair_id})
            return
        dev = self.store.get_device(pair_id)
        if dev:
            changed = False
            if ip and dev.get("last_ip") != ip:
                dev["last_ip"] = ip
                changed = True
            if name and dev.get("name") != name:
                dev["name"] = name
                changed = True
            if self.store.active_id != pair_id:
                self.store.active_id = pair_id
                changed = True
            if changed:
                self.store.save()

    async def _ping(self, sess):
        while True:
            await asyncio.sleep(PING_EVERY)
            if time.monotonic() - sess.last_rx > DEAD_AFTER:
                sess.chan.close()
                return
            try:
                sess._ping_sent = time.monotonic()
                await sess.chan.send({"t": "ping"})
            except Exception:
                sess.chan.close()
                return

    def _dispatch(self, sess, msg):
        kind = msg.get("t")
        rid = msg.get("rid")
        if rid is not None and rid in self._waiters:
            fut = self._waiters[rid]
            if not fut.done():
                fut.set_result(msg)
            return
        if kind == "pong":
            if sess._ping_sent > 0:
                sess.latency_ms = int((time.monotonic() - sess._ping_sent) * 1000)
                sess._ping_sent = 0.0
                self.emit("state", self.state())
            return
        if kind == "status":
            before = sess.info.get("perms")
            sess.info.update({k: v for k, v in msg.items() if k != "t"})
            if sess.info.get("perms") != before:
                log.info("phone allows: %s", sess.info.get("perms"))
            self.emit("state", self.state())
            return
        if isinstance(kind, str):
            self.emit(kind, msg)

    # ---------------------------------------------------------------------- api

    def state(self):
        dev = self.store.device
        sess = self.session
        return {
            "paired": dev is not None,
            "connected": sess is not None,
            "pairing": self.pending is not None,
            "name": (dev or {}).get("name", ""),
            "active_id": (dev or {}).get("id", ""),
            "manual_host": (dev or {}).get("manual_host", ""),
            "devices": self.store.public_devices(),
            "pc": self.hostname,
            "version": APP_VERSION,
            "transport": sess.transport if sess else "",
            "peer_ip": sess.chan.peer_ip if sess else "",
            "latency_ms": sess.latency_ms if sess else -1,
            "info": dict(sess.info) if sess else {},
        }

    async def send(self, msg):
        sess = self.session
        if sess is None:
            raise Offline()
        try:
            await sess.chan.send(msg)
        except (OSError, wire.WireError) as exc:
            raise Offline() from exc

    async def send_bin(self, xfer_id: int, chunk: bytes):
        sess = self.session
        if sess is None:
            raise Offline()
        try:
            await sess.chan.send_bin(xfer_id, chunk)
        except (OSError, wire.WireError) as exc:
            raise Offline() from exc

    async def request(self, msg, timeout=12):
        self._rid += 1
        rid = self._rid
        fut = self.loop.create_future()
        self._waiters[rid] = fut
        try:
            await self.send(dict(msg, rid=rid))
            return await asyncio.wait_for(fut, timeout)
        finally:
            self._waiters.pop(rid, None)
