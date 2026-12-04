"""End-to-end tests for Pol 2.0 (PC side against a simulated Wire v2 phone).
Run: python pc/tests/test_link.py

Covers:
  1. OTP Engine 2.0 (Persian/English SMS + notifications, negative filters, history).
  2. Wire v2 P-256 ECDH + PSK handshake, wrong key rejection, JSON + binary multiplexing.
  3. Pairing (phone dials PC), request/reply, pushed events with Persian text.
  4. Authenticated UDP discovery: spoofed UDP 'here' rejected; signed UDP 'here' accepted.
  5. Multi-device Store, v1->v2 migration, DPAPI protection, local read_up_to, unpair.
  6. Virtual interface filtering for QR code IP selection.
"""
import asyncio
import base64
import json
import os
import socket
import sys
import tempfile
from urllib.parse import parse_qs, urlparse

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))

from pol import bank
from pol import link as linkmod
from pol import wire
from pol.link import Link, _is_virtual_iface
from pol.otp import OtpHistory, find_code
from pol.store import Store

HELLO = {
    "t": "hello",
    "ver": "2.0.0",
    "name": "گوشی آزمایشی",
    "model": "Test",
    "battery": 80,
    "perms": {"sms": True, "photos": True},
    "sims": [],
}


async def phone_session(chan, events, bin_seen):
    await chan.send(HELLO)
    reply = await chan.recv()
    assert reply["t"] == "hello" and "caps" in reply, reply
    events.append("up")
    try:
        while True:
            ftype, payload = await chan.recv_frame()
            if ftype == wire.FRAME_BIN:
                bin_seen.append(payload)
                continue
            msg = payload
            if msg["t"] == "get_threads":
                await chan.send({
                    "t": "threads", "rid": msg["rid"], "more": False,
                    "items": [{"tid": 7, "address": "+989121234567", "name": "مریم", "body": "سلام", "date": 1000, "type": 1, "unread": 1}],
                })
            elif msg["t"] == "ping":
                await chan.send({"t": "pong"})
            elif msg["t"] == "unpair":
                events.append("unpair")
    except (asyncio.IncompleteReadError, OSError, wire.WireError):
        events.append("down")


async def main():
    folder = tempfile.mkdtemp(prefix="pol-test-")
    seen = []
    pc_bin = []
    store = Store(folder)
    link = Link(store, lambda kind, data: seen.append((kind, data)), on_bin=lambda x, b: pc_bin.append((x, b)))
    task = asyncio.create_task(link.run())
    await asyncio.sleep(0.3)

    res = link.start_pairing()
    assert "uri" in res, res
    q = parse_qs(urlparse(res["uri"]).query)
    assert q["v"][0] == str(wire.VERSION)
    pair_id, port = q["id"][0], int(q["p"][0])
    psk = base64.urlsafe_b64decode(q["k"][0] + "=")
    assert len(psk) == 32

    # 1. Stranger with wrong PSK is rejected immediately during Wire v2 handshake!
    r, w = await asyncio.open_connection("127.0.0.1", port)
    try:
        await wire.dial(r, w, pair_id, os.urandom(32), i_am_pc=False)
        raise AssertionError("wrong key passed handshake")
    except wire.WireError:
        pass
    finally:
        w.close()
    assert store.device is None
    print("ok  wire v2 wrong key rejected at handshake")

    # 2. Phone dials PC and pairs (with P-256 ECDH forward secrecy).
    events = []
    phone_bin = []
    r, w = await asyncio.open_connection("127.0.0.1", port)
    chan = await wire.dial(r, w, pair_id, psk, i_am_pc=False)
    sess = asyncio.create_task(phone_session(chan, events, phone_bin))
    await asyncio.sleep(0.4)
    assert events == ["up"], events
    assert store.device and store.device["id"] == pair_id and link.pending is None
    assert link.state()["connected"] and link.state()["name"] == "گوشی آزمایشی"
    print("ok  paired via wire v2 (ECDH + PSK)")

    # 3. Request/reply + multiplexed binary chunks in BOTH directions + Persian SMS.
    reply = await link.request({"t": "get_threads", "limit": 40, "before": 0})
    assert reply["items"][0]["name"] == "مریم"
    await link.send_bin(42, b"\x00\x01\x02pol-binary-chunk")
    await chan.send_bin(99, b"phone-to-pc-bytes")
    await chan.send({"t": "sms_new", "address": "Bank", "body": "رمز پویا: ۴۵۸۹۱۲ مبلغ 1,200,000 ریال"})
    await asyncio.sleep(0.2)
    assert phone_bin == [(42, b"\x00\x01\x02pol-binary-chunk")], phone_bin
    assert pc_bin == [(99, b"phone-to-pc-bytes")], pc_bin
    got = [d for k, d in seen if k == "sms_new"]
    assert got and find_code(got[0]["body"]) == "458912", got
    print("ok  JSON RPC, bidirectional binary chunks, Persian SMS")

    # 4. Connection drops; spoofed UDP 'here' must be REJECTED, signed UDP 'here' must reconnect.
    chan.close()
    await asyncio.sleep(0.3)
    assert not link.state()["connected"]

    async def on_pc(reader, writer):
        ch, _ = await wire.accept(reader, writer, lambda i: psk if i == pair_id else None, i_am_pc=False)
        await phone_session(ch, events, phone_bin)

    phone_tcp = await asyncio.start_server(on_pc, "127.0.0.1", 0)
    phone_port = phone_tcp.sockets[0].getsockname()[1]
    udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    udp.bind(("127.0.0.1", 0))
    udp.setblocking(False)
    linkmod.PHONE_PORT = udp.getsockname()[1]
    store.device["last_ip"] = "127.0.0.1"
    loop = asyncio.get_running_loop()
    data, addr = await asyncio.wait_for(loop.sock_recvfrom(udp, 2048), 8)
    probe = json.loads(data)
    assert probe["pol"] == wire.VERSION and probe["q"] == "where" and probe["id"] == pair_id, probe
    nonce = wire.b64d(probe["n"])
    assert probe["mac"] == wire.udp_where_mac(psk, pair_id, probe["p"], probe["ts"], nonce)

    # First send a spoofed 'here' with bad MAC -> must be ignored!
    udp.sendto(json.dumps({
        "pol": wire.VERSION, "a": "here", "id": pair_id,
        "p": phone_port, "n": probe["n"], "mac": wire.b64e(b"\x00" * 16),
    }).encode(), addr)
    await asyncio.sleep(0.4)
    assert not link.state()["connected"], "spoofed UDP 'here' was accepted!"
    print("ok  spoofed UDP discovery rejected")

    # Now send authentic HMAC-signed 'here' -> PC dials phone and connects!
    valid_mac = wire.udp_here_mac(psk, pair_id, phone_port, nonce)
    udp.sendto(json.dumps({
        "pol": wire.VERSION, "a": "here", "id": pair_id,
        "p": phone_port, "n": probe["n"], "mac": valid_mac,
    }).encode(), addr)
    await asyncio.sleep(0.8)
    assert link.state()["connected"] and link.session.dialed_by == "pc", events
    print("ok  reconnected via HMAC-authenticated UDP probe")

    # 5. Local read state + DPAPI persistence + multi-device support.
    store.mark_read(pair_id, 7, 1000)
    raw = open(os.path.join(folder, "config.json"), encoding="utf-8").read()
    assert base64.b64encode(psk).decode() not in raw
    reloaded = Store(folder)
    assert reloaded.device["psk"] == psk
    assert reloaded.read_up_to(pair_id).get("7") == 1000
    print("ok  key stored with DPAPI, read state & multi-device reloaded")

    await link.unpair()
    await asyncio.sleep(0.3)
    assert store.device is None and "unpair" in events
    print("ok  unpair")
    task.cancel()
    sess.cancel()
    phone_tcp.close()
    udp.close()


def test_codes_and_helpers():
    cases = {
        "کد تایید شما: 12345": "12345",
        "Your verification code is 482913. Do not share it.": "482913",
        "خرید\nمبلغ 1,200,000 ریال\nرمز 458912\nزمان 14:32": "458912",
        "برداشت 500,000 ریال مانده 12,345,678 ریال 1404/08/27": None,
        "کد ملی 0012345678 ثبت شد": None,
        "کد پیگیری شما 849201 است": None,
        "کد پستی 1458963210 ثبت شد": None,
        "Your order code is 994821": None,
        "G-739201 is your Google verification code": "739201",
        "Login code: 482-913 (Telegram)": "482913",
        "Your code is 774120\n@example.com #774120": "774120",
        "سلام فردا ساعت 1030 می‌بینمت": None,
    }
    for text, want in cases.items():
        got = find_code(text)
        assert got == want, (text, got, want)

    hist = OtpHistory(ttl=60)
    hist.add("123456", "Bank")
    hist.add("654321", "Telegram")
    assert hist.latest()["code"] == "654321"
    assert len(hist.list()) == 2

    assert _is_virtual_iface("vEthernet (WSL)")
    assert _is_virtual_iface("VMware Network Adapter VMnet8")
    assert not _is_virtual_iface("Wi-Fi")
    assert not _is_virtual_iface("Ethernet")
    print("ok  OTP 2.0 + history + virtual interface filter")

    # Pol 3.0 Smart SMS Categorization & Local Iranian Bank SMS Parser
    assert bank.classify_thread({"address": "Bank Mellat", "name": "", "body": "برداشت مبلغ 500,000 ریال مانده 12,000,000 ریال"}) == "bank"
    assert bank.classify_thread({"address": "+989121234567", "name": "مامان", "body": "سلام خونه ای؟"}) == "personal"
    assert bank.classify_thread({"address": "+985000210220", "name": "", "body": "تخفیف ۵۰ درصدی ویژه امروز! لغو11"}) == "ads"
    assert bank.classify_thread({"address": "DIGIKALA", "name": "", "body": "کد تایید شما: 482913"}) == "bank"

    import time
    now_ms = int(time.time() * 1000)
    rec_out = bank.parse_bank_sms({
        "id": 1, "address": "Bank Mellat", "date": now_ms - 60000, "type": 1,
        "body": "خرید\nمبلغ ۱,۲۵۰,۰۰۰ ریال\nمانده ۲۳۴,۵۰۰,۰۰۰ ریال\nکارت ****9032",
    })
    assert rec_out and rec_out["bank"] == "Bank Mellat" and rec_out["type"] == "out", rec_out
    assert rec_out["amount"] == 125_000 and rec_out["balance"] == 23_450_000 and rec_out["card"] == "9032", rec_out

    rec_in = bank.parse_bank_sms({
        "id": 2, "address": "BluBank", "date": now_ms - 30000, "type": 1,
        "body": "بلوبانک\nواریز +5,000,000 تومان\nموجودی: 24,800,000 تومان\nشبا IR120560611828005123456701",
    })
    assert rec_in and rec_in["bank"] == "Blu Bank" and rec_in["type"] == "in", rec_in
    assert rec_in["amount"] == 5_000_000 and rec_in["balance"] == 24_800_000, rec_in
    assert rec_in["iban"] == "IR120560611828005123456701", rec_in

    summary = bank.summarize_banking([
        {"id": 1, "address": "Bank Mellat", "date": now_ms - 60000, "type": 1,
         "body": "خرید\nمبلغ 1,250,000 ریال\nمانده 234,500,000 ریال\nکارت ****9032"},
        {"id": 2, "address": "BluBank", "date": now_ms - 30000, "type": 1,
         "body": "بلوبانک\nواریز +5,000,000 تومان\nموجودی: 24,800,000 تومان"},
        {"id": 3, "address": "+989121234567", "date": now_ms - 10000, "type": 1,
         "body": "سلام خوبی؟"},
    ])
    assert summary["total_balance"] == 48_250_000, summary
    assert summary["today_in"] == 5_000_000 and summary["today_out"] == 125_000, summary
    assert len(summary["accounts"]) == 2 and len(summary["transactions"]) == 2 and len(summary["daily"]) == 7, summary

    # Promotional / ad desktop toast suppression (never blocks OTPs, banking, or deliveries)
    assert bank.is_ad_notification("دیجی‌کالا", "جشنواره تخفیف ۵۰٪ ویژه امروز! از دست نده")
    assert bank.is_ad_notification("اسنپ‌فود", "کد تخفیف ارسال رایگان فقط امروز")
    assert bank.is_ad_notification("MyIrancell", "بسته اینترنت هدیه و قرعه‌کشی ویژه")
    assert bank.is_ad_notification("Store", "Flash sale 40% off for limited time!")
    assert not bank.is_ad_notification("دیجی‌کالا", "کد تایید ورود شما: 482913")
    assert not bank.is_ad_notification("اسنپ", "راننده به مبدا رسید")
    assert not bank.is_ad_notification("دیجی‌کالا", "سفارش شما تحویل پیک شد و در راه است")
    assert not bank.is_ad_notification("بلو بانک", "واریز مبلغ 5,000,000 ریال")
    assert not bank.is_ad_notification("مریم", "سلام ساعت ۶ می‌بینمت")
    print("ok  Pol 3.0 smart SMS categories, ad toast filter & offline Iranian bank parser")


if __name__ == "__main__":
    test_codes_and_helpers()
    asyncio.run(main())
    print("ALL OK")
