"""The Windows app: tray icon, window, clipboard/file/photo bridge, OTP 2.0, and UI glue."""
import asyncio
import base64
import hashlib
import json
import logging
import logging.handlers
import mimetypes
import os
import queue
import re
import socket
import sys
import tempfile
import threading
import time
import webbrowser
from collections import OrderedDict

import pystray
import qrcode
import webview

from . import APP_TITLE, APP_VERSION, TCP_PORT, winutil
from .bank import classify_thread, is_ad_notification, summarize_banking
from .brand import icon_file, make_icon
from .link import Link, Offline
from .otp import OtpHistory, find_code
from .store import Store

log = logging.getLogger("pol")
_PKG = re.compile(r"^[A-Za-z0-9._]{1,120}$")
_URL = re.compile(r"^https?://\S+$", re.I)
CHUNK_SIZE = 256 * 1024
XFER_SCREEN = 1


def _safe_filename(name: str) -> str:
    base = os.path.basename(name or "file").strip()
    base = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "_", base)
    return base or "file"


def _unique_path(folder: str, filename: str) -> str:
    safe = _safe_filename(filename)
    stem, ext = os.path.splitext(safe)
    candidate = os.path.join(folder, safe)
    idx = 1
    while os.path.exists(candidate):
        candidate = os.path.join(folder, f"{stem} ({idx}){ext}")
        idx += 1
    return candidate


def _ui_root() -> str:
    if getattr(sys, "frozen", False) and hasattr(sys, "_MEIPASS"):
        return os.path.join(sys._MEIPASS, "pol", "ui")
    return os.path.join(os.path.dirname(os.path.abspath(__file__)), "ui")


class Api:
    """Everything the web UI may call. Public methods only; state lives in App."""

    def __init__(self, app):
        self._app = app

    # ----------------------------------------------------------- state & pair

    def state(self):
        return self._app.full_state()

    def pair_start(self):
        app = self._app
        res = app.on_loop(app.link.start_pairing)
        if "uri" in res:
            qr = qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_M, border=0)
            qr.add_data(res["uri"])
            qr.make(fit=True)
            res["matrix"] = ["".join("1" if c else "0" for c in row) for row in qr.get_matrix()]
            del res["uri"]
        return res

    def pair_cancel(self):
        self._app.on_loop(self._app.link.cancel_pairing)
        return True

    def switch_device(self, pair_id):
        ok = self._app.on_loop(self._app.link.switch_device, str(pair_id))
        if ok:
            self._app.clear_session_caches()
        return self._app.full_state()

    def set_manual_host(self, host):
        self._app.on_loop(self._app.link.set_manual_host, str(host or ""))
        return self._app.full_state()

    def reconnect(self):
        self._app.on_loop(self._app.link.reconnect_now)
        return True

    def unpair(self, pair_id=None):
        self._app.wait(self._app.link.unpair(pair_id))
        self._app.clear_session_caches()
        return True

    # ----------------------------------------------------------- sms & contacts

    def threads(self, before=0):
        res = self._app.ask({"t": "get_threads", "limit": 60, "before": int(before or 0)})
        if isinstance(res, dict) and "items" in res:
            dev = self._app.store.device
            read_map = self._app.store.read_up_to(dev["id"]) if dev else {}
            for item in res["items"]:
                tid = str(item.get("tid", ""))
                if item.get("unread") and read_map.get(tid, 0) >= int(item.get("date") or 0):
                    item["unread"] = 0
                item["cat"] = classify_thread(item)
        return res

    def bank_summary(self):
        res = self._app.ask({"t": "get_bank_sms", "limit": 400}, 20)
        if not isinstance(res, dict) or res.get("error"):
            return res or {"error": "offline"}
        return summarize_banking(res.get("items", []))

    def mark_read(self, tid, ts):
        dev = self._app.store.device
        if dev and tid is not None and ts:
            self._app.store.mark_read(dev["id"], tid, int(ts))
        return True

    def messages(self, tid, before=0):
        res = self._app.ask({"t": "get_messages", "tid": tid, "limit": 60, "before": int(before or 0)})
        for m in res.get("items", []):
            if m.get("type") == 1:
                code = find_code(m.get("body", ""))
                if code:
                    m["code"] = code
        return res

    def search_sms(self, query):
        q = str(query or "").strip()
        if not q:
            return {"items": []}
        return self._app.ask({"t": "search_sms", "q": q, "limit": 50}, 15)

    def contacts(self, query=""):
        return self._app.ask({"t": "get_contacts", "q": str(query or "").strip(), "limit": 40}, 15)

    def send_sms(self, address, body, sub=-1):
        address, body = str(address).strip(), str(body)
        if not address or not body.strip():
            return {"ok": False, "err": "empty"}
        return self._app.ask({"t": "send_sms", "address": address, "body": body, "sub": int(sub)}, 45)

    # ---------------------------------------------------------- notifications

    def notifs(self):
        return self._app.notifs_list()

    def dismiss(self, key):
        self._app.remove_notif(key)
        self._app.toasts_gone(key)
        return self._app.tell({"t": "notif_dismiss", "key": key})

    def dismiss_all(self):
        keys = self._app.clear_notifs()
        for key in keys:
            self._app.toasts_gone(key)
        return self._app.tell({"t": "notif_dismiss_all"})

    def reply(self, key, text):
        return self._app.ask({"t": "notif_reply", "key": key, "text": str(text)})

    def notif_action(self, key, index):
        return self._app.ask({"t": "notif_action", "key": key, "index": int(index)})

    def icon(self, pkg):
        return self._app.icon_url(pkg)

    # -------------------------------------------------------- calls & media

    def calls(self, limit=40):
        return self._app.ask({"t": "get_calls", "limit": int(limit or 40)}, 15)

    def dial(self, number):
        num = str(number or "").strip()
        if not num:
            return {"ok": False}
        return self._app.ask({"t": "dial", "number": num}, 10)

    def reject_call(self):
        return self._app.tell({"t": "call_reject"})

    def reject_call_sms(self, address, text):
        self._app.tell({"t": "call_reject"})
        if address and str(text).strip():
            return self.send_sms(address, str(text).strip())
        return {"ok": True}

    def ring(self, on=True):
        val = bool(on)
        ok = self._app.tell({"t": "ring", "on": val})
        if ok:
            self._app.ringing = val
            self._app.push_state()
        return ok

    def media_cmd(self, cmd):
        return self._app.tell({"t": "media_cmd", "cmd": str(cmd)})

    # ----------------------------------------------------- clipboard & otp

    def copy(self, text):
        self._app.set_local_clipboard(str(text))
        return True

    def send_clipboard(self, text=None):
        return self._app.send_clipboard_to_phone(text)

    def send_clipboard_image(self):
        return self._app.send_clipboard_to_phone(None, prefer_image=True)

    def open_url_phone(self, url):
        u = str(url or "").strip()
        if not u:
            return False
        return self._app.tell({"t": "open_url", "url": u})

    def otp_history(self):
        return self._app.otp_history.list()

    # ---------------------------------------- controls, scratchpad, camera, mirror

    def set_ringer(self, mode):
        return self._app.ask({"t": "set_ringer", "mode": str(mode)}, 8)

    def set_volume(self, stream, value):
        return self._app.tell({"t": "set_volume", "stream": str(stream), "value": int(value)})

    def set_scratchpad(self, text):
        val = str(text or "")[:100_000]
        self._app.store.update_setting("scratchpad", val)
        self._app.tell({"t": "scratchpad", "text": val})
        return True

    def capture_photo(self, mode="clipboard"):
        return self._app.ask({"t": "capture_photo", "mode": str(mode)}, 10)

    def mirror_start(self):
        return self._app.ask({"t": "screen_start"}, 10)

    def mirror_stop(self):
        self._app.mirroring = False
        self._app.push("screen_state", {"active": False})
        return self._app.tell({"t": "screen_stop"})

    def ctrl_tap(self, x, y, ms=45):
        return self._app.tell({"t": "ctrl_tap", "x": float(x), "y": float(y), "ms": int(ms)})

    def ctrl_swipe(self, x1, y1, x2, y2, ms=220):
        return self._app.tell({
            "t": "ctrl_swipe",
            "x1": float(x1), "y1": float(y1),
            "x2": float(x2), "y2": float(y2),
            "ms": int(ms),
        })

    def ctrl_nav(self, action):
        return self._app.tell({"t": "ctrl_nav", "action": str(action)})

    def ctrl_text(self, text):
        val = str(text or "")
        if not val:
            return False
        return self._app.tell({"t": "ctrl_text", "text": val[:4000]})

    def ctrl_key(self, key):
        return self._app.tell({"t": "ctrl_key", "key": str(key)})

    def open_accessibility(self):
        return self._app.ask({"t": "open_accessibility"}, 8)

    def launch_scrcpy(self):
        return {"ok": winutil.launch_scrcpy()}

    def open_photo_sync(self):
        winutil.open_path(self._app.store.photo_sync_folder())
        return True

    # -------------------------------------------------------- files & photos

    def transfers(self):
        return self._app.transfers_list()

    def pick_files(self):
        win = self._app.window
        if not win:
            return {"ok": False}
        try:
            paths = win.create_file_dialog(webview.OPEN_DIALOG, allow_multiple=True)
        except Exception:
            return {"ok": False}
        if not paths:
            return {"ok": True, "count": 0}
        for p in paths:
            self._app.start_send_file(p)
        return {"ok": True, "count": len(paths)}

    def send_file_b64(self, name, b64_data, mime=""):
        """Used for browser drag-and-drop where only FileReader content is available."""
        try:
            raw = base64.b64decode(b64_data)
        except Exception:
            return {"ok": False, "err": "decode"}
        self._app.start_send_bytes(str(name or "file"), raw, str(mime or ""))
        return {"ok": True}

    def open_file(self, path):
        if path and os.path.exists(path):
            winutil.open_path(path)
            return True
        return False

    def reveal_file(self, path):
        if path and os.path.exists(path):
            winutil.reveal_in_explorer(path)
            return True
        return False

    def open_downloads(self):
        winutil.open_path(self._app.store.downloads_folder())
        return True

    def photos(self, limit=36, offset=0):
        return self._app.ask({"t": "get_photos", "limit": int(limit), "offset": int(offset)}, 20)

    def photo_thumb(self, pid):
        return self._app.ask({"t": "get_photo_thumb", "id": int(pid)}, 15)

    def fetch_photo(self, pid, mode="save"):
        return self._app.fetch_photo(int(pid), mode=str(mode))

    # ------------------------------------------------------ settings & diag

    def test_toast(self):
        toasts = self._app.toasts
        if toasts is None:
            return {"ok": False, "err": "unavailable"}
        return toasts.test()

    def snooze(self, minutes=60):
        self._app.set_snooze(int(minutes))
        return self._app.full_state()

    def set_setting(self, key, value):
        app = self._app
        if key == "autostart":
            winutil.set_autostart(bool(value))
        elif key == "mute_app":
            st = app.store.settings_copy()
            muted = set(st["muted_apps"])
            (muted.add if value.get("muted") else muted.discard)(value.get("pkg"))
            app.store.update_setting("muted_apps", sorted(p for p in muted if p))
        elif key in (
            "copy_codes", "otp_from_apps", "toast_sms", "toast_apps", "toast_calls", "mute_ad_toasts",
            "auto_clipboard", "pause_media_on_call", "privacy_on_lock",
            "low_battery_alert", "usb_fallback", "hotkeys", "jalali", "auto_sync_photos",
        ):
            app.store.update_setting(key, bool(value))
            if key == "hotkeys":
                app.sync_hotkeys()
            elif key == "auto_sync_photos":
                app.tell({"t": "set_phone_opt", "key": "auto_sync_photos", "val": bool(value)})
        elif key == "clear_code_after":
            app.store.update_setting(key, max(0, min(600, int(value or 0))))
        elif key == "theme" and value in ("auto", "light", "dark"):
            app.store.update_setting(key, value)
            app.apply_window_theme()
        elif key == "lang" and value in ("en", "fa"):
            app.store.update_setting(key, value)
        elif key == "downloads_dir":
            app.store.update_setting(key, str(value or "").strip())
        return app.full_state()

    def export_diagnostics(self):
        return self._app.export_diagnostics()


class App:
    def __init__(self, start_hidden=False, data_dir=None):
        self.store = Store(data_dir)
        self.link = Link(self.store, self._on_event, on_bin=self._on_bin)
        self.loop = asyncio.new_event_loop()
        self.otp_history = OtpHistory()

        self._notif_lock = threading.RLock()
        self.notifs = OrderedDict()

        self._xfer_lock = threading.RLock()
        self._incoming = {}          # xfer_id -> dict(file, sha, name, size, received, path, mode)
        self._transfers = OrderedDict()  # id -> public transfer state
        self._next_xfer = 1000
        self._photo_waiters = {}     # xfer_id -> (threading.Event, result_dict)

        self.window = None
        self.tray = None
        self.toasts = None
        self.hotkeys = None
        self.ringing = False
        self.mirroring = False
        self._last_screen_push = 0.0
        self.media = {}
        self.snooze_until = 0.0
        self._low_batt_notified = False
        self._window_visible = False

        self._clip_lock = threading.Lock()
        self._last_pushed_clip = ""
        self._last_clip_seq = winutil.clipboard_seq()

        self._ui = queue.Queue()
        self._ui_ready = threading.Event()
        self._quitting = False
        self._start_hidden = start_hidden
        self._icons = os.path.join(self.store.folder, "icons")
        self._tmp_imgs = os.path.join(self.store.folder, "tmp")
        self._icon_asked = set()
        self._tray_state = (None, None)
        os.makedirs(self._icons, exist_ok=True)
        os.makedirs(self._tmp_imgs, exist_ok=True)

    # ------------------------------------------------------- threads and loop

    def on_loop(self, func, *args):
        async def call():
            return func(*args)
        return self.wait(call())

    def wait(self, coro, timeout=60):
        return asyncio.run_coroutine_threadsafe(coro, self.loop).result(timeout)

    def ask(self, msg, timeout=12):
        try:
            return self.wait(self.link.request(msg, timeout), timeout + 5)
        except Offline:
            return {"error": "offline"}
        except (asyncio.TimeoutError, TimeoutError):
            return {"error": "timeout"}

    def tell(self, msg):
        try:
            self.wait(self.link.send(msg), 10)
            return True
        except Exception:
            return False

    def push(self, event, data=None):
        self._ui.put((event, data or {}))

    def _ui_pump(self):
        self._ui_ready.wait()
        while True:
            event, data = self._ui.get()
            if self._quitting:
                return
            try:
                payload = json.dumps({"event": event, "data": data}, ensure_ascii=False)
                self.window.evaluate_js(f"window.polEvent && window.polEvent({payload})")
            except Exception:
                log.debug("ui push failed", exc_info=True)

    # -------------------------------------------------------- thread-safe data

    def notifs_list(self):
        with self._notif_lock:
            return list(self.notifs.values())

    def remove_notif(self, key):
        with self._notif_lock:
            self.notifs.pop(key, None)
        self._refresh_tray()

    def clear_notifs(self):
        with self._notif_lock:
            keys = list(self.notifs.keys())
            self.notifs.clear()
        self._refresh_tray()
        return keys

    def clear_session_caches(self):
        with self._notif_lock:
            self.notifs.clear()
        self.media = {}
        self.ringing = False
        self._refresh_tray()

    def transfers_list(self):
        with self._xfer_lock:
            return list(self._transfers.values())

    # ------------------------------------------------------------------ state

    def is_snoozed(self) -> bool:
        return time.time() < self.snooze_until

    def set_snooze(self, minutes: int):
        self.snooze_until = time.time() + minutes * 60 if minutes > 0 else 0.0
        self.push_state()
        self._refresh_tray()

    def _can_toast(self) -> bool:
        if not self.toasts or self.is_snoozed():
            return False
        st = self.store.settings_copy()
        if st.get("privacy_on_lock", True) and winutil.is_private_session():
            return False
        return True

    def full_state(self):
        st = self.on_loop(self.link.state)
        st["settings"] = dict(self.store.settings_copy(), autostart=winutil.autostart_enabled())
        st["ringing"] = self.ringing
        st["mirroring"] = self.mirroring
        st["has_scrcpy"] = bool(winutil.find_scrcpy())
        st["media"] = dict(self.media)
        st["snoozed"] = self.is_snoozed()
        st["otps"] = self.otp_history.list()
        st["downloads"] = self.store.downloads_folder()
        st["photo_sync_dir"] = self.store.photo_sync_folder()
        return st

    def push_state(self):
        try:
            self.push("state", self.full_state())
        except Exception:
            pass

    # -------------------------------------------------------- clipboard & otp

    def set_local_clipboard(self, text: str):
        with self._clip_lock:
            self._last_pushed_clip = text
            ok = winutil.set_clipboard(text)
            self._last_clip_seq = winutil.clipboard_seq()
        return ok

    def _handle_otp(self, code: str, source: str, settings: dict) -> bool:
        if not code:
            return False
        self.otp_history.add(code, source)
        self.push("otps", {"items": self.otp_history.list()})
        copied = False
        if settings.get("copy_codes", True):
            copied = self.set_local_clipboard(code)
            clear_s = int(settings.get("clear_code_after") or 0)
            if copied and clear_s > 0:
                threading.Timer(clear_s, self._maybe_clear_otp, args=(code,)).start()
        self._refresh_tray()
        return copied

    def _maybe_clear_otp(self, code: str):
        try:
            if winutil.get_clipboard() == code:
                self.set_local_clipboard("")
                log.info("auto-cleared OTP from clipboard")
        except Exception:
            pass

    def send_clipboard_to_phone(self, text=None, prefer_image=False):
        if text is None and not prefer_image:
            val = winutil.get_clipboard()
            if val and val.strip():
                ok = self.tell({"t": "clip", "text": val[:200_000]})
                if ok:
                    with self._clip_lock:
                        self._last_pushed_clip = val
                return {"ok": ok, "kind": "text"}
            # No text on clipboard -> automatically check for an image (e.g. Win+Shift+S screenshot!)
            prefer_image = True

        if prefer_image and text is None:
            img_bytes = winutil.get_clipboard_image()
            if not img_bytes:
                return {"ok": False, "err": "empty"}
            if self.link.session is None:
                return {"ok": False, "err": "offline"}
            ts = time.strftime("%Y%m%d_%H%M%S")
            self.start_send_bytes(f"Pol_Clip_{ts}.png", img_bytes, "image/png", purpose="clip_image")
            return {"ok": True, "kind": "image"}

        val = str(text or "")
        if not val.strip():
            return {"ok": False, "err": "empty"}
        ok = self.tell({"t": "clip", "text": val[:200_000]})
        if ok:
            with self._clip_lock:
                self._last_pushed_clip = val
        return {"ok": ok, "kind": "text"}

    def _clipboard_watcher(self):
        while not self._quitting:
            time.sleep(0.8)
            if not self.store.settings_copy().get("auto_clipboard"):
                self._last_clip_seq = winutil.clipboard_seq()
                continue
            seq = winutil.clipboard_seq()
            if seq == self._last_clip_seq:
                continue
            self._last_clip_seq = seq
            text = winutil.get_clipboard()
            if not text or len(text) > 100_000:
                continue
            with self._clip_lock:
                if text == self._last_pushed_clip:
                    continue
                self._last_pushed_clip = text
            if self.link.session is not None:
                self.tell({"t": "clip", "text": text})
                self.push("clip_sent", {"preview": text[:80]})

    # -------------------------------------------------------- file transfers

    def _record_transfer(self, tid: str, entry: dict):
        with self._xfer_lock:
            self._transfers[tid] = entry
            while len(self._transfers) > 40:
                self._transfers.popitem(last=False)
        self.push("transfer", dict(entry))

    def start_send_file(self, path: str):
        if not path or not os.path.isfile(path):
            return
        name = os.path.basename(path)
        size = os.path.getsize(path)
        mime = mimetypes.guess_type(path)[0] or "application/octet-stream"
        asyncio.run_coroutine_threadsafe(self._send_file_coro(path, name, size, mime), self.loop)

    def start_send_bytes(self, name: str, raw: bytes, mime: str = "", purpose: str = "file"):
        safe = _safe_filename(name)
        tmp = os.path.join(self._tmp_imgs, f"drop_{int(time.time()*1000)}_{safe}")
        with open(tmp, "wb") as fh:
            fh.write(raw)
        mime = mime or mimetypes.guess_type(safe)[0] or "application/octet-stream"
        asyncio.run_coroutine_threadsafe(
            self._send_file_coro(tmp, safe, len(raw), mime, cleanup=True, purpose=purpose), self.loop
        )

    async def _send_file_coro(self, path: str, name: str, size: int, mime: str, cleanup=False, purpose="file"):
        with self._xfer_lock:
            self._next_xfer += 1
            xfer_id = self._next_xfer
        tid = f"out-{xfer_id}"
        entry = {
            "id": tid, "dir": "out", "name": name, "size": size,
            "done": 0, "state": "sending", "path": path, "time": int(time.time() * 1000),
            "purpose": purpose,
        }
        self._record_transfer(tid, entry)
        try:
            await self.link.send({
                "t": "file_offer", "xfer": xfer_id, "name": name,
                "size": size, "mime": mime, "purpose": purpose,
            })
            h = hashlib.sha256()
            sent = 0
            last_push = 0.0
            with open(path, "rb") as fh:
                while True:
                    chunk = fh.read(CHUNK_SIZE)
                    if not chunk:
                        break
                    h.update(chunk)
                    await self.link.send_bin(xfer_id, chunk)
                    sent += len(chunk)
                    now = time.monotonic()
                    if now - last_push > 0.15 or sent == size:
                        entry = dict(entry, done=sent)
                        self._record_transfer(tid, entry)
                        last_push = now
            await self.link.send({"t": "file_done", "xfer": xfer_id, "sha256": h.hexdigest()})
            entry = dict(entry, done=size, state="done")
            self._record_transfer(tid, entry)
        except Exception as exc:
            log.warning("file send failed: %s", exc)
            entry = dict(entry, state="failed")
            self._record_transfer(tid, entry)
        finally:
            if cleanup:
                try:
                    os.remove(path)
                except OSError:
                    pass

    def _on_file_offer(self, msg: dict):
        xfer_id = int(msg.get("xfer", 0))
        name = _safe_filename(str(msg.get("name") or "file"))
        size = int(msg.get("size") or 0)
        if xfer_id <= 0 or size < 0 or size > 2 * 1024 * 1024 * 1024:
            return
        purpose = str(msg.get("purpose") or "file")
        if purpose == "photo_copy":
            dest = os.path.join(self._tmp_imgs, f"photo_{xfer_id}_{name}")
        elif purpose == "photo_sync":
            dest = _unique_path(self.store.photo_sync_folder(), name)
        else:
            dest = _unique_path(self.store.downloads_folder(), name)
        try:
            fh = open(dest, "wb")
        except OSError:
            return
        tid = f"in-{xfer_id}"
        entry = {
            "id": tid, "dir": "in", "name": os.path.basename(dest), "size": size,
            "done": 0, "state": "receiving", "path": dest, "time": int(time.time() * 1000),
            "purpose": purpose,
        }
        with self._xfer_lock:
            self._incoming[xfer_id] = {
                "fh": fh, "sha": hashlib.sha256(), "entry": entry,
                "last_push": 0.0, "purpose": purpose,
            }
        if purpose != "photo_copy":
            self._record_transfer(tid, entry)

    def _on_bin(self, xfer_id: int, chunk: bytes):
        if xfer_id == XFER_SCREEN:
            now = time.monotonic()
            if now - self._last_screen_push >= 0.055:  # cap UI paint at ~18 fps for zero queue lag
                self._last_screen_push = now
                self.mirroring = True
                self.push("screen_frame", {"jpg": base64.b64encode(chunk).decode("ascii")})
            return
        with self._xfer_lock:
            rec = self._incoming.get(xfer_id)
        if not rec:
            return
        try:
            rec["fh"].write(chunk)
            rec["sha"].update(chunk)
            rec["entry"]["done"] += len(chunk)
            now = time.monotonic()
            if rec["purpose"] != "photo_copy" and now - rec["last_push"] > 0.15:
                rec["last_push"] = now
                self._record_transfer(rec["entry"]["id"], dict(rec["entry"]))
        except OSError:
            pass

    def _on_file_done(self, msg: dict):
        xfer_id = int(msg.get("xfer", 0))
        expected_sha = str(msg.get("sha256") or "")
        with self._xfer_lock:
            rec = self._incoming.pop(xfer_id, None)
        if not rec:
            return
        try:
            rec["fh"].close()
        except OSError:
            pass
        actual_sha = rec["sha"].hexdigest()
        ok = (not expected_sha) or (actual_sha == expected_sha)
        path = rec["entry"]["path"]
        if not ok:
            try:
                os.remove(path)
            except OSError:
                pass
        entry = dict(rec["entry"], state="done" if ok else "failed")
        if rec["purpose"] == "photo_copy":
            copied = False
            if ok:
                try:
                    with open(path, "rb") as fh:
                        copied = winutil.set_clipboard_image(fh.read())
                except OSError:
                    copied = False
                try:
                    os.remove(path)
                except OSError:
                    pass
            waiter = self._photo_waiters.pop(xfer_id, None)
            if waiter:
                waiter[1]["ok"] = copied
                waiter[0].set()
        elif rec["purpose"] in ("camera_clip", "camera_save"):
            self._record_transfer(entry["id"], entry)
            copied = False
            preview = ""
            if ok:
                try:
                    with open(path, "rb") as fh:
                        raw = fh.read()
                    if rec["purpose"] == "camera_clip":
                        copied = winutil.set_clipboard_image(raw)
                    preview = "data:image/jpeg;base64," + base64.b64encode(raw[:2_000_000]).decode("ascii")
                except OSError:
                    pass
                self.push("camera_captured", {"name": entry["name"], "path": path, "copied": copied, "preview": preview})
                if self._can_toast():
                    self.toasts.camera_captured(entry["name"], path, copied=copied)
        elif rec["purpose"] == "photo_sync":
            self._record_transfer(entry["id"], entry)
            if ok:
                self.push("photo_synced", {"name": entry["name"], "path": path})
        else:
            self._record_transfer(entry["id"], entry)
            waiter = self._photo_waiters.pop(xfer_id, None)
            if waiter:
                waiter[1]["ok"] = ok
                waiter[1]["path"] = path if ok else ""
                waiter[0].set()
            if ok and self._can_toast():
                self.toasts.file_received(entry["name"], path)
        self.loop.create_task(self._quiet(self.link.send({"t": "file_ack", "xfer": xfer_id, "ok": ok})))

    def fetch_photo(self, pid: int, mode: str = "save"):
        purpose = "photo_copy" if mode == "copy" else "photo_save"
        res = self.ask({"t": "get_photo_full", "id": pid, "purpose": purpose}, 20)
        if not res or res.get("error") or not res.get("ok"):
            return {"ok": False, "error": res.get("error", "failed") if isinstance(res, dict) else "failed"}
        xfer_id = int(res.get("xfer", 0))
        if xfer_id <= 0:
            return {"ok": False}
        ev = threading.Event()
        box = {"ok": False, "path": ""}
        self._photo_waiters[xfer_id] = (ev, box)
        # Check if already completed before waiter registered
        with self._xfer_lock:
            done_entry = self._transfers.get(f"in-{xfer_id}")
        if done_entry and done_entry.get("state") == "done":
            return {"ok": True, "path": done_entry.get("path", "")}
        ev.wait(30)
        self._photo_waiters.pop(xfer_id, None)
        return box

    # ----------------------------------------------------------------- events

    def _on_event(self, kind, msg):
        """Called on the network thread for everything the phone sends."""
        settings = self.store.settings_copy()
        if kind == "state":
            if not msg["connected"]:
                if self.toasts:
                    self.toasts.call_ended()
                self.ringing = False
                self.mirroring = False
                self.media = {}
            else:
                info = msg.get("info") or {}
                if isinstance(info.get("auto_sync_photos"), bool) and info["auto_sync_photos"] != settings.get("auto_sync_photos"):
                    self.store.update_setting("auto_sync_photos", info["auto_sync_photos"])
                    settings["auto_sync_photos"] = info["auto_sync_photos"]
                batt = info.get("battery", -1)
                charging = bool(info.get("charging"))
                if charging or batt > 20:
                    self._low_batt_notified = False
                elif 0 < batt <= 15 and not charging and not self._low_batt_notified:
                    self._low_batt_notified = True
                    if settings.get("low_battery_alert", True) and self._can_toast():
                        self.toasts.low_battery(msg.get("name") or "Phone", batt)
            self._refresh_tray(connected=msg["connected"])
            self.push("state", dict(
                msg,
                settings=dict(settings, autostart=winutil.autostart_enabled()),
                ringing=self.ringing,
                mirroring=self.mirroring,
                has_scrcpy=bool(winutil.find_scrcpy()),
                media=dict(self.media),
                snoozed=self.is_snoozed(),
                otps=self.otp_history.list(),
                downloads=self.store.downloads_folder(),
                photo_sync_dir=self.store.photo_sync_folder(),
            ))
        elif kind == "paired":
            self.push("paired", msg)
        elif kind == "show":
            self.show()
        elif kind == "sms_new":
            body = str(msg.get("body", ""))
            who = msg.get("name") or msg.get("address") or ""
            code = find_code(body)
            copied = self._handle_otp(code, who, settings) if code else False
            cat = classify_thread(msg)
            suppress_ad = settings.get("mute_ad_toasts", True) and cat == "ads" and not code
            if self._can_toast() and settings["toast_sms"] and not suppress_ad:
                self.toasts.sms(who, msg.get("address", ""), body, code, copied)
            self.push("sms_new", dict(msg, code=code, copied=copied, cat=cat))
        elif kind == "sms_changed":
            self.push("sms_changed")
        elif kind == "notifs":
            with self._notif_lock:
                self.notifs.clear()
                for item in msg.get("items", []):
                    if item.get("key"):
                        self.notifs[item["key"]] = item
                        self._want_icon(item.get("pkg"))
            self._refresh_tray()
            self.push("notifs")
        elif kind == "notif":
            key, pkg = msg.get("key"), msg.get("pkg", "")
            if not key:
                return
            item = {k: v for k, v in msg.items() if k != "t"}
            # Save optional big picture thumbnail to temp for Windows toast hero image
            hero_path = None
            if item.get("img"):
                try:
                    raw = base64.b64decode(item["img"])
                    digest = hashlib.md5(key.encode("utf-8", errors="ignore")).hexdigest()[:12]
                    hero_path = os.path.join(self._tmp_imgs, f"notif_{digest}.jpg")
                    with open(hero_path, "wb") as fh:
                        fh.write(raw)
                except Exception:
                    hero_path = None
            # OTP 2.0: also check app notifications
            code = None
            copied = False
            if settings.get("otp_from_apps", True) and not item.get("silent"):
                combined = f"{item.get('title', '')}\n{item.get('text', '')}"
                code = find_code(combined)
                if code:
                    copied = self._handle_otp(code, item.get("app") or pkg, settings)
                    item["code"] = code
                    item["copied"] = copied
            with self._notif_lock:
                self.notifs.pop(key, None)
                self.notifs[key] = item
                while len(self.notifs) > 300:
                    self.notifs.popitem(last=False)
            self._want_icon(pkg)
            self._refresh_tray()
            is_ad = (
                settings.get("mute_ad_toasts", True)
                and not code
                and not item.get("reply")
                and is_ad_notification(item.get("title", ""), item.get("text", ""), item.get("app", ""), pkg)
            )
            quiet = item.get("silent") or pkg in settings["muted_apps"] or is_ad
            if self._can_toast() and settings["toast_apps"] and not quiet:
                self.toasts.app(
                    key, item.get("app") or pkg, item.get("title", ""), item.get("text", ""),
                    self._icon_path(pkg), bool(item.get("reply")),
                    hero_path=hero_path, actions=item.get("actions"), code=code, copied=copied,
                )
            self.push("notif", item)
        elif kind == "notif_gone":
            key = msg.get("key")
            self.remove_notif(key)
            self.toasts_gone(key)
            self.push("notif_gone", {"key": key})
        elif kind == "call":
            state = msg.get("state")
            if state == "ringing":
                if settings.get("pause_media_on_call", True):
                    threading.Thread(target=winutil.pause_system_media, daemon=True).start()
                if self._can_toast() and settings["toast_calls"]:
                    who = msg.get("name") or msg.get("number") or "Unknown number"
                    self.toasts.call(who, msg.get("number", ""))
            else:
                if self.toasts:
                    self.toasts.call_ended()
            self.push("call", {k: v for k, v in msg.items() if k != "t"})
        elif kind == "clip":
            text = str(msg.get("text") or "")
            if text:
                self.set_local_clipboard(text)
                url = text.strip() if _URL.match(text.strip()) else None
                if self._can_toast():
                    self.toasts.clipboard(text, url=url)
                self.push("clip_received", {"text": text[:200], "url": url})
        elif kind == "open_url":
            url = str(msg.get("url") or "").strip()
            if _URL.match(url):
                webbrowser.open(url)
        elif kind == "media":
            self.media = {k: v for k, v in msg.items() if k != "t"}
            self.push("media", dict(self.media))
        elif kind == "ring_state":
            self.ringing = bool(msg.get("on"))
            self.push("ring_state", {"on": self.ringing})
        elif kind == "screen_state":
            self.mirroring = bool(msg.get("active"))
            self.push("screen_state", {k: v for k, v in msg.items() if k != "t"})
        elif kind == "scratchpad":
            txt = str(msg.get("text") or "")[:100_000]
            self.store.update_setting("scratchpad", txt)
            self.push("scratchpad", {"text": txt})
        elif kind == "camera_canceled":
            self.push("camera_canceled", {})
        elif kind == "file_offer":
            self._on_file_offer(msg)
        elif kind == "file_done":
            self._on_file_done(msg)
        elif kind == "icon":
            pkg = msg.get("pkg", "")
            if _PKG.match(pkg) and msg.get("png"):
                try:
                    with open(self._icon_path(pkg), "wb") as fh:
                        fh.write(base64.b64decode(msg["png"]))
                    self.push("icon", {"pkg": pkg})
                except (OSError, ValueError):
                    pass

    def toasts_gone(self, key):
        if self.toasts:
            self.toasts.gone(key)

    # ------------------------------------------------------------------ icons

    def _icon_path(self, pkg):
        return os.path.join(self._icons, f"{pkg}.png") if _PKG.match(pkg or "") else ""

    def _want_icon(self, pkg):
        path = self._icon_path(pkg)
        if path and not os.path.exists(path) and pkg not in self._icon_asked:
            self._icon_asked.add(pkg)
            self.loop.create_task(self._ask_icon(pkg))

    async def _ask_icon(self, pkg):
        try:
            await self.link.send({"t": "get_icon", "pkg": pkg})
        except Offline:
            self._icon_asked.discard(pkg)

    def icon_url(self, pkg):
        path = self._icon_path(pkg)
        if not path or not os.path.exists(path):
            return None
        with open(path, "rb") as fh:
            return "data:image/png;base64," + base64.b64encode(fh.read()).decode()

    # -------------------------------------------------------- toast callbacks

    def _toast_action(self, kind, data):
        if kind == "copy":
            self.set_local_clipboard(data["text"])
        elif kind == "sms_reply":
            asyncio.run_coroutine_threadsafe(self._send_reply(data), self.loop)
        elif kind == "notif_reply":
            asyncio.run_coroutine_threadsafe(
                self._quiet(self.link.request({"t": "notif_reply", **data})), self.loop)
        elif kind == "notif_action":
            asyncio.run_coroutine_threadsafe(
                self._quiet(self.link.request({"t": "notif_action", **data})), self.loop)
        elif kind == "call_reject":
            asyncio.run_coroutine_threadsafe(self._quiet(self.link.send({"t": "call_reject"})), self.loop)
        elif kind == "call_reject_sms":
            asyncio.run_coroutine_threadsafe(self._quiet(self.link.send({"t": "call_reject"})), self.loop)
            asyncio.run_coroutine_threadsafe(self._send_reply(data), self.loop)
        elif kind == "open_url":
            url = data.get("url", "")
            if _URL.match(url):
                webbrowser.open(url)
        elif kind == "open_path":
            winutil.open_path(data.get("path", ""))
        elif kind == "reveal_path":
            winutil.reveal_in_explorer(data.get("path", ""))
        elif kind == "open":
            self.show()
        elif kind == "open_sms":
            self.show()
            self.push("open_sms", data)
        elif kind == "open_notifs":
            self.show()
            self.push("open_notifs")
        elif kind == "open_files":
            self.show()
            self.push("open_files")

    async def _send_reply(self, data):
        try:
            res = await self.link.request(
                {"t": "send_sms", "address": data["address"], "body": data["text"], "sub": -1}, 45)
            ok = bool(res.get("ok"))
        except (Offline, asyncio.TimeoutError):
            ok = False
        if not ok:
            self.push("send_failed", {"address": data["address"], "body": data["text"]})
            self.show()

    @staticmethod
    async def _quiet(coro):
        try:
            await coro
        except Exception:
            pass

    # ------------------------------------------------------------ diagnostics

    def export_diagnostics(self):
        st = self.full_state()
        safe = {
            "app_version": APP_VERSION,
            "connected": st["connected"],
            "transport": st["transport"],
            "latency_ms": st["latency_ms"],
            "devices_count": len(st["devices"]),
            "phone_model": (st.get("info") or {}).get("model", ""),
            "phone_release": (st.get("info") or {}).get("release", ""),
            "phone_caps": (st.get("info") or {}).get("caps", []),
            "perms": (st.get("info") or {}).get("perms", {}),
            "settings": {k: v for k, v in st["settings"].items() if k != "downloads_dir"},
        }
        log_tail = ""
        log_path = os.path.join(self.store.folder, "pol.log")
        try:
            with open(log_path, encoding="utf-8", errors="ignore") as fh:
                log_tail = "".join(fh.readlines()[-80:])
        except OSError:
            pass
        report = json.dumps(safe, indent=2, ensure_ascii=False) + "\n\n--- LOG TAIL ---\n" + log_tail
        out = os.path.join(self.store.downloads_folder(), "pol-diagnostics.txt")
        with open(out, "w", encoding="utf-8") as fh:
            fh.write(report)
        winutil.reveal_in_explorer(out)
        return {"ok": True, "path": out}

    # -------------------------------------------------------- window and tray

    def effective_dark(self) -> bool:
        pref = self.store.settings_copy().get("theme", "auto")
        if pref == "dark":
            return True
        if pref == "light":
            return False
        return winutil.is_dark_mode()

    def apply_window_theme(self):
        winutil.apply_titlebar_theme(APP_TITLE, dark=self.effective_dark())

    def show(self):
        win = self.window
        if win is None:
            return
        try:
            win.show()
            win.restore()
            win.on_top = True
            win.on_top = False
            self._window_visible = True
            self.apply_window_theme()
        except Exception:
            log.debug("show failed", exc_info=True)

    def toggle_window(self):
        win = self.window
        if win is None:
            return
        if self._window_visible:
            try:
                win.hide()
                self._window_visible = False
            except Exception:
                pass
        else:
            self.show()

    def _tray_copy_otp(self, *_):
        latest = self.otp_history.latest()
        if latest:
            self.set_local_clipboard(latest["code"])

    def _tray_toggle_ring(self, *_):
        target = not self.ringing
        if self.tell({"t": "ring", "on": target}):
            self.ringing = target
            self.push_state()
            self._refresh_tray()

    def _tray_toggle_snooze(self, *_):
        self.set_snooze(0 if self.is_snoozed() else 60)

    def _build_tray_menu(self):
        def otp_label(_item):
            latest = self.otp_history.latest()
            return f"Copy last code ({latest['code']})" if latest else "No recent code"

        return pystray.Menu(
            pystray.MenuItem("Open Pol", lambda *_: self.show(), default=True),
            pystray.MenuItem(otp_label, self._tray_copy_otp, enabled=lambda _: self.otp_history.latest() is not None),
            pystray.MenuItem("Send clipboard to phone", lambda *_: self.send_clipboard_to_phone()),
            pystray.MenuItem(
                lambda _: "Stop ringing phone" if self.ringing else "Find my phone",
                self._tray_toggle_ring,
                enabled=lambda _: self.link.session is not None,
            ),
            pystray.MenuItem(
                lambda _: "Resume notifications" if self.is_snoozed() else "Snooze notifications (1h)",
                self._tray_toggle_snooze,
            ),
            pystray.Menu.SEPARATOR,
            pystray.MenuItem("Quit", self.quit),
        )

    def _refresh_tray(self, connected=None):
        if not self.tray:
            return
        conn = (self.link.session is not None) if connected is None else connected
        with self._notif_lock:
            has_badge = len(self.notifs) > 0
        state = (conn, has_badge)
        try:
            if state != self._tray_state:
                self._tray_state = state
                self.tray.icon = make_icon(64, small=True, connected=conn, badge=has_badge)
            self.tray.update_menu()
        except Exception:
            pass

    def sync_hotkeys(self):
        enabled = self.store.settings_copy().get("hotkeys", True)
        if enabled:
            if not self.hotkeys:
                self.hotkeys = winutil.GlobalHotkeys(self.toggle_window, self.send_clipboard_to_phone)
            self.hotkeys.start()
        elif self.hotkeys:
            self.hotkeys.stop()

    def quit(self, *_):
        self._quitting = True
        self._ui.put(("quit", {}))
        if self.hotkeys:
            self.hotkeys.stop()
        if self.tray:
            self.tray.stop()
        try:
            self.window.destroy()
        except Exception:
            pass

    def _closing(self):
        if self._quitting:
            return True
        self.window.hide()
        self._window_visible = False
        return False

    def _loaded(self):
        self._ui_ready.set()
        self.apply_window_theme()

    def run(self):
        threading.Thread(target=self._run_loop, name="pol-net", daemon=True).start()
        threading.Thread(target=self._clipboard_watcher, name="pol-clip", daemon=True).start()
        winutil.start_instance_pipe(lambda cmd: self.show() if cmd == "show" else None)

        icon_ico = None
        try:
            icon_ico = icon_file()
            winutil.register_toast_identity(APP_TITLE)
            try:
                if not winutil.ensure_start_shortcut(icon_ico):
                    log.warning("no Start menu shortcut; Windows may keep notifications out of sight")
            except Exception:
                log.exception("Start menu shortcut failed")
            from .toasts import Toasts
            self.toasts = Toasts(self._toast_action)
        except Exception:
            log.exception("toasts unavailable")

        self.tray = pystray.Icon(
            "pol", make_icon(64, small=True, connected=False), APP_TITLE,
            menu=self._build_tray_menu(),
        )
        threading.Thread(target=self.tray.run, name="pol-tray", daemon=True).start()
        threading.Thread(target=self._ui_pump, name="pol-ui", daemon=True).start()
        self.sync_hotkeys()

        hidden = self._start_hidden and self.store.device is not None
        self._window_visible = not hidden
        bg = "#0F1012" if self.effective_dark() else "#E8EBEE"
        self.window = webview.create_window(
            APP_TITLE,
            url=os.path.join(_ui_root(), "index.html"),
            js_api=Api(self),
            width=1200, height=780, min_size=(920, 600),
            hidden=hidden, background_color=bg, text_select=True,
        )
        self.window.events.closing += self._closing
        self.window.events.loaded += self._loaded
        webview.start(
            http_server=True, private_mode=False, icon=icon_ico,
            storage_path=os.path.join(self.store.folder, "webview"),
        )
        self._quitting = True
        if self.hotkeys:
            self.hotkeys.stop()
        if self.tray:
            self.tray.stop()

    def _run_loop(self):
        asyncio.set_event_loop(self.loop)
        try:
            self.loop.run_until_complete(self.link.run())
        except Exception:
            log.exception("network loop stopped")


def main():
    data_dir = os.environ.get("POL_DATA_DIR") or None
    if not winutil.first_instance() and not data_dir:
        if not winutil.signal_existing_instance("show"):
            try:
                s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
                s.sendto(json.dumps({"pol": 1, "q": "show"}).encode(), ("127.0.0.1", TCP_PORT))
            except OSError:
                pass
        return
    app = App(start_hidden="--tray" in sys.argv, data_dir=data_dir)
    handler = logging.handlers.RotatingFileHandler(
        os.path.join(app.store.folder, "pol.log"), maxBytes=400_000, backupCount=2, encoding="utf-8")
    logging.basicConfig(
        level=logging.INFO, handlers=[handler],
        format="%(asctime)s %(name)s %(levelname)s %(message)s",
    )
    app.run()
