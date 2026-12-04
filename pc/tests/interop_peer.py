"""The PC end for android/app/src/test/.../WireInteropTest.kt (Wire v2: ECDH + JSON + Binary + UDP MAC).

Listens on POL_TEST_PC_PORT for the Kotlin dialler, and keeps dialling
POL_TEST_PHONE_PORT until the Kotlin listener is up. Exits when both passed.
"""
import asyncio
import base64
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from pol import wire

PSK = base64.b64decode(os.environ["POL_TEST_PSK"])
PC_PORT = int(os.environ["POL_TEST_PC_PORT"])
PHONE_PORT = int(os.environ["POL_TEST_PHONE_PORT"])
done = {"accept": False, "dial": False}


async def exchange(chan, which):
    hello = await chan.recv()
    assert hello["t"] == "hello"
    # Echo back + verify UDP MAC parity helper
    nonce = b"0123456789abcdef"
    wmac = wire.udp_where_mac(PSK, "testpair", 47821, 1700000000, nonce)
    hmac_h = wire.udp_here_mac(PSK, "testpair", 47822, nonce)
    await chan.send({"t": "hello", "echo": hello["name"], "wmac": wmac, "hmac": hmac_h})

    for _ in range(3):
        msg = await chan.recv()
        await chan.send({"t": "n", "i": msg["i"] * 2})

    # Binary frame interop test (both directions)
    ftype, payload = await chan.recv_frame()
    assert ftype == wire.FRAME_BIN, ftype
    xfer_id, data = payload
    assert xfer_id == 777 and data == bytes(range(256)), (xfer_id, len(data))
    await chan.send_bin(888, bytes(reversed(range(256))))

    done[which] = True
    print("python:", which, "ok", flush=True)


async def on_client(reader, writer):
    chan, pair_id = await wire.accept(reader, writer, lambda i: PSK if i == "testpair" else None)
    await exchange(chan, "accept")


async def dial_loop():
    while not done["dial"]:
        try:
            reader, writer = await asyncio.open_connection("127.0.0.1", PHONE_PORT)
            chan = await wire.dial(reader, writer, "testpair", PSK)
            await exchange(chan, "dial")
        except (OSError, asyncio.IncompleteReadError, asyncio.TimeoutError, wire.WireError):
            await asyncio.sleep(0.3)


async def main():
    server = await asyncio.start_server(on_client, "127.0.0.1", PC_PORT)
    task = asyncio.create_task(dial_loop())
    for _ in range(int(os.environ.get("POL_TEST_SECONDS", "600")) * 2):
        if all(done.values()):
            break
        await asyncio.sleep(0.5)
    task.cancel()
    server.close()
    print("python: finished", done, flush=True)
    sys.exit(0 if all(done.values()) else 1)


asyncio.run(main())
