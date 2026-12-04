"""Encrypted, framed JSON and binary streams between the PC and the phone (Wire v2).

One TCP connection, either side may have dialled it. The two ends share a
32-byte key (PSK) from the pairing QR code and perform an ephemeral P-256 ECDH
key exchange on every session for forward secrecy.

Handshake (plain, length-prefixed JSON):
    dialler  -> {"pol": 2, "id": <pair id>, "r": <32B b64>, "ec": <P-256 SPKI DER b64>}
    listener -> {"pol": 2, "r": <32B b64>, "ec": <P-256 SPKI DER b64>, "auth": <32B b64>}

Key derivation:
    ecdh   = ECDH(local_ec_priv, peer_ec_pub)
    master = HMAC-SHA256(psk, "pol/v2/master" + ecdh + dial_r + listen_r)
    l_auth = HMAC-SHA256(master, "pol/v2/l_auth" + dial_r + listen_r)
    phone->pc : HMAC-SHA256(master, "pol/v2/phone" + dial_r + listen_r)
    pc->phone : HMAC-SHA256(master, "pol/v2/pc"    + dial_r + listen_r)

The dialler verifies `auth` in constant time before sending any encrypted frame.
Every later frame is <4-byte BE length><AES-256-GCM ciphertext+tag> with:
    nonce = <4 zero bytes><8-byte BE counter>
    aad   = <8-byte BE counter>
    plaintext = <1-byte frame type><payload>
      type 0x01: UTF-8 JSON object
      type 0x02: binary chunk = <4-byte BE transfer_id><raw bytes>

UDP discovery packets are also authenticated with truncated HMAC-SHA256(psk, ...).
"""
import asyncio
import base64
import hashlib
import hmac
import json
import os
import struct

from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

VERSION = 2
MAX_FRAME = 16 * 1024 * 1024
HANDSHAKE_TIMEOUT = 6

FRAME_JSON = 1
FRAME_BIN = 2


class WireError(Exception):
    pass


def b64e(data: bytes) -> str:
    return base64.b64encode(data).decode("ascii")


def b64d(text: str) -> bytes:
    return base64.b64decode(text)


def _hmac(key: bytes, *parts: bytes) -> bytes:
    mac = hmac.new(key, digestmod=hashlib.sha256)
    for p in parts:
        mac.update(p)
    return mac.digest()


def _gen_ec():
    priv = ec.generate_private_key(ec.SECP256R1())
    pub_der = priv.public_key().public_bytes(
        serialization.Encoding.DER,
        serialization.PublicFormat.SubjectPublicKeyInfo,
    )
    return priv, pub_der


def _ecdh(priv, peer_der: bytes) -> bytes:
    try:
        peer = serialization.load_der_public_key(peer_der)
        if not isinstance(peer, ec.EllipticCurvePublicKey):
            raise WireError("bad ec key")
        return priv.exchange(ec.ECDH(), peer)
    except WireError:
        raise
    except Exception as exc:
        raise WireError("ecdh failed") from exc


def derive_session(psk: bytes, ecdh: bytes, dial_r: bytes, listen_r: bytes):
    master = _hmac(psk, b"pol/v2/master", ecdh, dial_r, listen_r)
    l_auth = _hmac(master, b"pol/v2/l_auth", dial_r, listen_r)
    k_phone = _hmac(master, b"pol/v2/phone", dial_r, listen_r)
    k_pc = _hmac(master, b"pol/v2/pc", dial_r, listen_r)
    return l_auth, k_phone, k_pc


def udp_where_mac(psk: bytes, pair_id: str, port: int, ts: int, nonce: bytes) -> str:
    msg = f"pol/udp/where|{pair_id}|{port}|{ts}|".encode("utf-8") + nonce
    return b64e(_hmac(psk, msg)[:16])


def udp_here_mac(psk: bytes, pair_id: str, port: int, nonce: bytes) -> str:
    msg = f"pol/udp/here|{pair_id}|{port}|".encode("utf-8") + nonce
    return b64e(_hmac(psk, msg)[:16])


async def _read_frame(reader: asyncio.StreamReader) -> bytes:
    head = await reader.readexactly(4)
    (size,) = struct.unpack(">I", head)
    if size == 0 or size > MAX_FRAME:
        raise WireError("bad frame size")
    return await reader.readexactly(size)


def _plain(obj: dict) -> bytes:
    data = json.dumps(obj, separators=(",", ":")).encode("utf-8")
    return struct.pack(">I", len(data)) + data


class Channel:
    def __init__(self, reader, writer, send_key: bytes, recv_key: bytes):
        self._reader = reader
        self._writer = writer
        self._enc = AESGCM(send_key)
        self._dec = AESGCM(recv_key)
        self._sent = 0
        self._received = 0
        self._send_lock = asyncio.Lock()
        self.closed = False

    @property
    def peer_ip(self) -> str:
        peer = self._writer.get_extra_info("peername")
        return peer[0] if peer else ""

    async def _send_raw(self, frame_type: int, payload: bytes) -> None:
        async with self._send_lock:
            if self.closed:
                raise WireError("closed")
            counter = self._sent
            self._sent += 1
            nonce = struct.pack(">IQ", 0, counter)
            aad = struct.pack(">Q", counter)
            plain = bytes((frame_type,)) + payload
            sealed = self._enc.encrypt(nonce, plain, aad)
            self._writer.write(struct.pack(">I", len(sealed)) + sealed)
            await self._writer.drain()

    async def send(self, obj: dict) -> None:
        data = json.dumps(obj, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
        await self._send_raw(FRAME_JSON, data)

    async def send_bin(self, xfer_id: int, chunk: bytes) -> None:
        await self._send_raw(FRAME_BIN, struct.pack(">I", xfer_id) + chunk)

    async def recv_frame(self):
        """Returns (FRAME_JSON, dict) or (FRAME_BIN, (xfer_id, bytes))."""
        sealed = await _read_frame(self._reader)
        counter = self._received
        self._received += 1
        nonce = struct.pack(">IQ", 0, counter)
        aad = struct.pack(">Q", counter)
        try:
            plain = self._dec.decrypt(nonce, sealed, aad)
        except Exception as exc:  # InvalidTag
            raise WireError("authentication failed") from exc
        if not plain:
            raise WireError("empty frame")
        ftype = plain[0]
        body = plain[1:]
        if ftype == FRAME_JSON:
            obj = json.loads(body)
            if not isinstance(obj, dict):
                raise WireError("not an object")
            return FRAME_JSON, obj
        if ftype == FRAME_BIN:
            if len(body) < 4:
                raise WireError("short bin frame")
            (xfer_id,) = struct.unpack(">I", body[:4])
            return FRAME_BIN, (xfer_id, body[4:])
        raise WireError(f"unknown frame type {ftype}")

    async def recv(self) -> dict:
        ftype, payload = await self.recv_frame()
        if ftype != FRAME_JSON:
            raise WireError("expected json frame")
        return payload

    def close(self) -> None:
        if self.closed:
            return
        self.closed = True
        try:
            self._writer.close()
        except Exception:
            pass


def _channel(reader, writer, k_phone: bytes, k_pc: bytes, i_am_pc=True) -> Channel:
    if i_am_pc:
        return Channel(reader, writer, k_pc, k_phone)
    return Channel(reader, writer, k_phone, k_pc)


async def accept(reader, writer, lookup_psk, i_am_pc=True):
    """Listener side. `lookup_psk(pair_id)` returns the key or None."""
    async def run():
        hello = json.loads(await _read_frame(reader))
        if hello.get("pol") != VERSION:
            raise WireError("version")
        pair_id = str(hello.get("id", ""))
        psk = lookup_psk(pair_id)
        if psk is None:
            raise WireError("unknown pair id")
        dial_r = b64d(hello["r"])
        if len(dial_r) != 32:
            raise WireError("bad random")
        dial_ec = b64d(hello["ec"])
        listen_r = os.urandom(32)
        priv, listen_ec = _gen_ec()
        ecdh = _ecdh(priv, dial_ec)
        l_auth, k_phone, k_pc = derive_session(psk, ecdh, dial_r, listen_r)
        writer.write(_plain({
            "pol": VERSION,
            "r": b64e(listen_r),
            "ec": b64e(listen_ec),
            "auth": b64e(l_auth),
        }))
        await writer.drain()
        return _channel(reader, writer, k_phone, k_pc, i_am_pc), pair_id

    return await asyncio.wait_for(run(), HANDSHAKE_TIMEOUT)


async def dial(reader, writer, pair_id: str, psk: bytes, i_am_pc=True) -> Channel:
    """Dialler side."""
    async def run():
        dial_r = os.urandom(32)
        priv, dial_ec = _gen_ec()
        writer.write(_plain({
            "pol": VERSION,
            "id": pair_id,
            "r": b64e(dial_r),
            "ec": b64e(dial_ec),
        }))
        await writer.drain()
        reply = json.loads(await _read_frame(reader))
        if reply.get("pol") != VERSION:
            raise WireError("version")
        listen_r = b64d(reply["r"])
        if len(listen_r) != 32:
            raise WireError("bad random")
        listen_ec = b64d(reply["ec"])
        peer_auth = b64d(reply["auth"])
        ecdh = _ecdh(priv, listen_ec)
        l_auth, k_phone, k_pc = derive_session(psk, ecdh, dial_r, listen_r)
        if not hmac.compare_digest(l_auth, peer_auth):
            raise WireError("peer authentication failed")
        return _channel(reader, writer, k_phone, k_pc, i_am_pc)

    return await asyncio.wait_for(run(), HANDSHAKE_TIMEOUT)
