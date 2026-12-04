package app.pol

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.Socket
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted, framed JSON and binary streams between the phone and the PC (Wire v2).
 * Uses ephemeral P-256 ECDH + static PSK for forward secrecy and mutual authentication.
 * Plain JVM code, no Android dependencies.
 */
class Wire private constructor(
    private val socket: Socket,
    private val input: DataInputStream,
    private val output: OutputStream,
    sendKey: ByteArray,
    recvKey: ByteArray,
) {
    sealed class Frame {
        class Json(val obj: JSONObject) : Frame()
        class Bin(val xferId: Int, val data: ByteArray) : Frame()
    }

    private val sendKey = SecretKeySpec(sendKey, "AES")
    private val recvKey = SecretKeySpec(recvKey, "AES")
    private var sent = 0L
    private var received = 0L

    val peerAddress: String get() = socket.inetAddress?.hostAddress ?: ""

    @Synchronized
    private fun sendRaw(type: Byte, payload: ByteArray) {
        val plain = ByteArray(1 + payload.size)
        plain[0] = type
        System.arraycopy(payload, 0, plain, 1, payload.size)
        val counter = sent++
        val sealed = crypt(Cipher.ENCRYPT_MODE, sendKey, counter, plain)
        output.write(ByteBuffer.allocate(4 + sealed.size).putInt(sealed.size).put(sealed).array())
        output.flush()
    }

    fun send(msg: JSONObject) {
        sendRaw(FRAME_JSON, msg.toString().toByteArray(Charsets.UTF_8))
    }

    fun sendBin(xferId: Int, chunk: ByteArray, length: Int = chunk.size) {
        val body = ByteArray(4 + length)
        ByteBuffer.wrap(body, 0, 4).putInt(xferId)
        System.arraycopy(chunk, 0, body, 4, length)
        sendRaw(FRAME_BIN, body)
    }

    /** Blocks until a JSON or binary frame arrives. Throws on drop or auth failure. */
    fun recvFrame(): Frame {
        val sealed = readFrame(input)
        val counter = received++
        val plain = try {
            crypt(Cipher.DECRYPT_MODE, recvKey, counter, sealed)
        } catch (e: Exception) {
            throw IOException("authentication failed", e)
        }
        if (plain.isEmpty()) throw IOException("empty frame")
        return when (plain[0]) {
            FRAME_JSON -> Frame.Json(JSONObject(String(plain, 1, plain.size - 1, Charsets.UTF_8)))
            FRAME_BIN -> {
                if (plain.size < 5) throw IOException("short bin frame")
                val xferId = ByteBuffer.wrap(plain, 1, 4).int
                val data = plain.copyOfRange(5, plain.size)
                Frame.Bin(xferId, data)
            }
            else -> throw IOException("unknown frame type ${plain[0]}")
        }
    }

    /** Blocks until a JSON frame arrives. */
    fun recv(): JSONObject = when (val f = recvFrame()) {
        is Frame.Json -> f.obj
        is Frame.Bin -> throw IOException("expected json frame")
    }

    fun setReadTimeout(ms: Int) {
        socket.soTimeout = ms
    }

    fun close() {
        try {
            socket.close()
        } catch (_: Exception) {
        }
    }

    companion object {
        const val VERSION = 2
        private const val MAX_FRAME = 16 * 1024 * 1024
        private const val HANDSHAKE_MS = 6000
        private const val FRAME_JSON: Byte = 1
        private const val FRAME_BIN: Byte = 2

        /** We opened the connection. */
        fun dial(socket: Socket, pairId: String, psk: ByteArray): Wire {
            socket.soTimeout = HANDSHAKE_MS
            socket.tcpNoDelay = true
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = socket.getOutputStream()
            val dialR = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val kp = genEc()
            writePlain(
                output,
                JSONObject()
                    .put("pol", VERSION)
                    .put("id", pairId)
                    .put("r", b64(dialR))
                    .put("ec", b64(kp.public.encoded)),
            )
            val reply = JSONObject(String(readFrame(input), Charsets.UTF_8))
            if (reply.optInt("pol") != VERSION) throw IOException("version")
            val listenR = Base64.getDecoder().decode(reply.getString("r"))
            if (listenR.size != 32) throw IOException("bad random")
            val listenEc = Base64.getDecoder().decode(reply.getString("ec"))
            val peerAuth = Base64.getDecoder().decode(reply.getString("auth"))
            val ecdh = ecdh(kp, listenEc)
            val (lAuth, phoneKey, pcKey) = deriveSession(psk, ecdh, dialR, listenR)
            if (!MessageDigest.isEqual(lAuth, peerAuth)) throw IOException("peer authentication failed")
            return Wire(socket, input, output, phoneKey, pcKey)
        }

        /** The PC opened the connection. `lookup` returns the key for a pair id, or null. */
        fun accept(socket: Socket, lookup: (String) -> ByteArray?): Wire {
            socket.soTimeout = HANDSHAKE_MS
            socket.tcpNoDelay = true
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = socket.getOutputStream()
            val hello = JSONObject(String(readFrame(input), Charsets.UTF_8))
            if (hello.optInt("pol") != VERSION) throw IOException("version")
            val psk = lookup(hello.optString("id")) ?: throw IOException("unknown pair id")
            val dialR = Base64.getDecoder().decode(hello.getString("r"))
            if (dialR.size != 32) throw IOException("bad random")
            val dialEc = Base64.getDecoder().decode(hello.getString("ec"))
            val listenR = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val kp = genEc()
            val ecdh = ecdh(kp, dialEc)
            val (lAuth, phoneKey, pcKey) = deriveSession(psk, ecdh, dialR, listenR)
            writePlain(
                output,
                JSONObject()
                    .put("pol", VERSION)
                    .put("r", b64(listenR))
                    .put("ec", b64(kp.public.encoded))
                    .put("auth", b64(lAuth)),
            )
            return Wire(socket, input, output, phoneKey, pcKey)
        }

        fun udpWhereMac(psk: ByteArray, pairId: String, port: Int, ts: Long, nonce: ByteArray): ByteArray {
            val prefix = "pol/udp/where|$pairId|$port|$ts|".toByteArray(Charsets.UTF_8)
            return hmac(psk, prefix, nonce).copyOf(16)
        }

        fun udpHereMac(psk: ByteArray, pairId: String, port: Int, nonce: ByteArray): ByteArray {
            val prefix = "pol/udp/here|$pairId|$port|".toByteArray(Charsets.UTF_8)
            return hmac(psk, prefix, nonce).copyOf(16)
        }

        private fun genEc(): KeyPair {
            val kpg = KeyPairGenerator.getInstance("EC")
            kpg.initialize(ECGenParameterSpec("secp256r1"))
            return kpg.generateKeyPair()
        }

        private fun ecdh(local: KeyPair, peerDer: ByteArray): ByteArray {
            val peerPub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(peerDer))
            val ka = KeyAgreement.getInstance("ECDH")
            ka.init(local.private)
            ka.doPhase(peerPub, true)
            return ka.generateSecret()
        }

        private fun deriveSession(
            psk: ByteArray,
            ecdh: ByteArray,
            dialR: ByteArray,
            listenR: ByteArray,
        ): Triple<ByteArray, ByteArray, ByteArray> {
            val master = hmac(psk, "pol/v2/master".toByteArray(Charsets.US_ASCII), ecdh, dialR, listenR)
            val lAuth = hmac(master, "pol/v2/l_auth".toByteArray(Charsets.US_ASCII), dialR, listenR)
            val phoneKey = hmac(master, "pol/v2/phone".toByteArray(Charsets.US_ASCII), dialR, listenR)
            val pcKey = hmac(master, "pol/v2/pc".toByteArray(Charsets.US_ASCII), dialR, listenR)
            return Triple(lAuth, phoneKey, pcKey)
        }

        private fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key, "HmacSHA256"))
            for (p in parts) mac.update(p)
            return mac.doFinal()
        }

        private fun crypt(mode: Int, key: SecretKeySpec, counter: Long, data: ByteArray): ByteArray {
            val nonce = ByteBuffer.allocate(12).putInt(0).putLong(counter).array()
            val aad = ByteBuffer.allocate(8).putLong(counter).array()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(mode, key, GCMParameterSpec(128, nonce))
            cipher.updateAAD(aad)
            return cipher.doFinal(data)
        }

        private fun readFrame(input: DataInputStream): ByteArray {
            val size = input.readInt()
            if (size <= 0 || size > MAX_FRAME) throw IOException("bad frame size")
            return ByteArray(size).also { input.readFully(it) }
        }

        private fun writePlain(output: OutputStream, msg: JSONObject) {
            val data = msg.toString().toByteArray(Charsets.UTF_8)
            output.write(ByteBuffer.allocate(4 + data.size).putInt(data.size).put(data).array())
            output.flush()
        }

        private fun b64(data: ByteArray): String = Base64.getEncoder().encodeToString(data)
    }
}
