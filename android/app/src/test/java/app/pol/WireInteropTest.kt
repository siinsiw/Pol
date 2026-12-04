package app.pol

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64

/**
 * Talks to the real Python implementation (pc/tests/interop_peer.py), in both
 * directions, validating Wire v2 (P-256 ECDH + PSK + JSON + Binary + UDP MAC parity).
 * Skipped unless that script is running and POL_TEST_* are set.
 */
class WireInteropTest {
    private val psk: ByteArray? = System.getenv("POL_TEST_PSK")?.let { Base64.getDecoder().decode(it) }
    private val sample = "سلام — رمز ۴۵۸۹۱۲ / code \"quoted\" \\ end"

    private fun exchange(wire: Wire) {
        wire.send(JSONObject().put("t", "hello").put("name", sample))
        val hello = wire.recv()
        assertEquals("hello", hello.getString("t"))
        assertEquals(sample, hello.getString("echo"))

        // Verify exact UDP HMAC parity between Python and Kotlin
        val nonce = "0123456789abcdef".toByteArray(Charsets.US_ASCII)
        val expectedWhere = Base64.getEncoder().encodeToString(Wire.udpWhereMac(psk!!, "testpair", 47821, 1700000000L, nonce))
        val expectedHere = Base64.getEncoder().encodeToString(Wire.udpHereMac(psk, "testpair", 47822, nonce))
        assertEquals(expectedWhere, hello.getString("wmac"))
        assertEquals(expectedHere, hello.getString("hmac"))

        for (i in 1..3) {
            wire.send(JSONObject().put("t", "n").put("i", i))
            assertEquals(i * 2, wire.recv().getInt("i"))
        }

        // Binary chunk frame roundtrip
        val forward = ByteArray(256) { it.toByte() }
        val reverse = ByteArray(256) { (255 - it).toByte() }
        wire.sendBin(777, forward)
        val frame = wire.recvFrame()
        assertTrue(frame is Wire.Frame.Bin)
        val bin = frame as Wire.Frame.Bin
        assertEquals(888, bin.xferId)
        assertArrayEquals(reverse, bin.data)

        wire.close()
    }

    @Test
    fun phoneDialsPc() {
        val port = System.getenv("POL_TEST_PC_PORT")?.toIntOrNull()
        assumeTrue(psk != null && port != null)
        val socket = Socket()
        socket.connect(InetSocketAddress("127.0.0.1", port!!), 3000)
        exchange(Wire.dial(socket, "testpair", psk!!))
    }

    @Test
    fun pcDialsPhone() {
        val port = System.getenv("POL_TEST_PHONE_PORT")?.toIntOrNull()
        assumeTrue(psk != null && port != null)
        ServerSocket(port!!).use { server ->
            server.soTimeout = 30000
            val socket = server.accept()
            exchange(Wire.accept(socket) { id -> if (id == "testpair") psk else null })
        }
    }
}
