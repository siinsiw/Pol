package app.pol

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** A paired computer. */
data class Pairing(
    val id: String,
    val psk: ByteArray,
    val hosts: List<String>,   // addresses to try, most recent first
    val port: Int,
    val pcName: String,
    val manualHost: String = "",
)

/**
 * Multi-PC pairing storage backed by Android Keystore (AES-256-GCM hardware-wrapped PSKs),
 * plus lightweight app preferences (VPN mode, privacy pause).
 */
object Prefs {
    private const val FILE = "pairing"
    private const val KEY_ALIAS = "pol_psk_master_v1"
    private const val ENC_PREFIX = "ks1:"

    @Volatile private var cachedList: List<Pairing>? = null
    @Volatile private var cachedActiveId: String? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // --------------------------------------------------------- Android Keystore

    private fun masterKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
                val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                gen.init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
                gen.generateKey()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun wrapPsk(psk: ByteArray): String {
        val key = masterKey() ?: return Base64.encodeToString(psk, Base64.NO_WRAP)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ct = cipher.doFinal(psk)
            val combined = ByteArray(1 + iv.size + ct.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
            ENC_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            Base64.encodeToString(psk, Base64.NO_WRAP)
        }
    }

    private fun unwrapPsk(stored: String): ByteArray? {
        return try {
            if (!stored.startsWith(ENC_PREFIX)) {
                return Base64.decode(stored, Base64.NO_WRAP)
            }
            val key = masterKey() ?: return null
            val raw = Base64.decode(stored.substring(ENC_PREFIX.length), Base64.NO_WRAP)
            if (raw.size < 14) return null
            val ivLen = raw[0].toInt() and 0xFF
            if (raw.size <= 1 + ivLen) return null
            val iv = raw.copyOfRange(1, 1 + ivLen)
            val ct = raw.copyOfRange(1 + ivLen, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.doFinal(ct)
        } catch (_: Exception) {
            null
        }
    }

    // ------------------------------------------------------------- Multi-PC API

    @Synchronized
    fun loadAll(ctx: Context): List<Pairing> {
        cachedList?.let { return it }
        val p = prefs(ctx)
        val result = ArrayList<Pairing>()
        val rawArr = p.getString("pairings_v2", null)
        if (rawArr != null) {
            try {
                val arr = JSONArray(rawArr)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val psk = unwrapPsk(o.optString("psk", "")) ?: continue
                    if (psk.size != 32) continue
                    val hosts = o.optString("hosts", "").split(',').filter { it.isNotBlank() }
                    result.add(
                        Pairing(
                            id = o.getString("id"),
                            psk = psk,
                            hosts = hosts,
                            port = o.optInt("port", 47821),
                            pcName = o.optString("pc", ""),
                            manualHost = o.optString("manual", ""),
                        )
                    )
                }
            } catch (_: Exception) {
            }
        } else {
            // Migrate legacy v1 single-PC pairing and re-wrap with Android Keystore
            val id = p.getString("id", null)
            val keyStr = p.getString("psk", null)
            if (id != null && keyStr != null) {
                val psk = unwrapPsk(keyStr)
                if (psk != null && psk.size == 32) {
                    val hosts = (p.getString("hosts", "") ?: "").split(',').filter { it.isNotBlank() }
                    val migrated = Pairing(id, psk, hosts, p.getInt("port", 47821), p.getString("pc", "") ?: "")
                    result.add(migrated)
                    cachedList = result
                    cachedActiveId = id
                    persist(ctx, result, id)
                    return result
                }
            }
        }
        val active = p.getString("active_id", null)
        cachedList = result
        cachedActiveId = if (active != null && result.any { it.id == active }) active else result.firstOrNull()?.id
        return result
    }

    fun load(ctx: Context): Pairing? {
        val all = loadAll(ctx)
        if (all.isEmpty()) return null
        val act = cachedActiveId
        return all.firstOrNull { it.id == act } ?: all.first()
    }

    fun findById(ctx: Context, id: String): Pairing? = loadAll(ctx).firstOrNull { it.id == id }

    @Synchronized
    fun save(ctx: Context, pairing: Pairing) {
        val current = loadAll(ctx).filterNot { it.id == pairing.id } + pairing
        cachedList = current
        cachedActiveId = pairing.id
        persist(ctx, current, pairing.id)
    }

    @Synchronized
    fun select(ctx: Context, id: String): Boolean {
        val all = loadAll(ctx)
        if (all.none { it.id == id }) return false
        cachedActiveId = id
        prefs(ctx).edit().putString("active_id", id).apply()
        return true
    }

    @Synchronized
    fun remove(ctx: Context, id: String) {
        val remaining = loadAll(ctx).filterNot { it.id == id }
        val nextActive = if (cachedActiveId == id) remaining.firstOrNull()?.id else cachedActiveId
        cachedList = remaining
        cachedActiveId = nextActive
        persist(ctx, remaining, nextActive)
    }

    @Synchronized
    fun clear(ctx: Context) {
        val active = load(ctx)
        if (active != null) {
            remove(ctx, active.id)
        } else {
            cachedList = emptyList()
            cachedActiveId = null
            persist(ctx, emptyList(), null)
        }
    }

    @Synchronized
    fun remember(ctx: Context, id: String, host: String, port: Int, pcName: String?) {
        val all = loadAll(ctx)
        val cur = all.firstOrNull { it.id == id } ?: return
        val hosts = if (host.isBlank() || host == "127.0.0.1") cur.hosts
        else (listOf(host) + cur.hosts).distinct().take(6)
        val name = if (pcName.isNullOrBlank()) cur.pcName else pcName
        val newPort = if (port in 1..65535) port else cur.port
        if (hosts == cur.hosts && newPort == cur.port && name == cur.pcName) return
        val updated = cur.copy(hosts = hosts, port = newPort, pcName = name)
        val nextList = all.map { if (it.id == id) updated else it }
        cachedList = nextList
        persist(ctx, nextList, cachedActiveId)
    }

    @Synchronized
    fun setManualHost(ctx: Context, id: String, host: String) {
        val all = loadAll(ctx)
        val cur = all.firstOrNull { it.id == id } ?: return
        val updated = cur.copy(manualHost = host.trim())
        val nextList = all.map { if (it.id == id) updated else it }
        cachedList = nextList
        persist(ctx, nextList, cachedActiveId)
    }

    private fun persist(ctx: Context, list: List<Pairing>, activeId: String?) {
        val arr = JSONArray()
        for (item in list) {
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("psk", wrapPsk(item.psk))
                    .put("hosts", item.hosts.joinToString(","))
                    .put("port", item.port)
                    .put("pc", item.pcName)
                    .put("manual", item.manualHost)
            )
        }
        val ed = prefs(ctx).edit()
            .remove("id").remove("psk").remove("hosts").remove("port").remove("pc")
            .putString("pairings_v2", arr.toString())
        if (activeId != null) ed.putString("active_id", activeId) else ed.remove("active_id")
        ed.apply()
    }

    // ------------------------------------------------------------- App toggles

    fun vpnMode(ctx: Context): Boolean = prefs(ctx).getBoolean("vpn_mode", false)
    fun setVpnMode(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("vpn_mode", on).apply()

    fun privacyMode(ctx: Context): Boolean = prefs(ctx).getBoolean("privacy_mode", false)
    fun setPrivacyMode(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("privacy_mode", on).apply()

    fun autoSyncPhotos(ctx: Context): Boolean = prefs(ctx).getBoolean("auto_sync_photos", false)
    fun setAutoSyncPhotos(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("auto_sync_photos", on).apply()

    fun scratchpad(ctx: Context): String = prefs(ctx).getString("scratchpad", "") ?: ""
    fun setScratchpad(ctx: Context, text: String) = prefs(ctx).edit().putString("scratchpad", text.take(100_000)).apply()

    /** Reads the text of the PC's QR code:  pol://pair?v=2&id=..&k=..&h=ip,ip&p=port&n=name */
    fun parse(text: String): Pairing? {
        return try {
            val uri = Uri.parse(text.trim())
            if (uri.scheme != "pol" || uri.host != "pair") return null
            val id = uri.getQueryParameter("id") ?: return null
            val key = Base64.decode(uri.getQueryParameter("k") ?: return null, Base64.URL_SAFE or Base64.NO_PADDING)
            val hosts = (uri.getQueryParameter("h") ?: "").split(',').filter { it.isNotBlank() }
            val port = uri.getQueryParameter("p")?.toIntOrNull() ?: return null
            if (key.size != 32 || id.isBlank() || hosts.isEmpty() || port !in 1..65535) return null
            Pairing(id, key, hosts, port, uri.getQueryParameter("n") ?: "")
        } catch (_: Exception) {
            null
        }
    }
}
