package app.pol

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Fast SMS, Contacts, and Call Log reader + multipart SMS sender. */
object SmsStore {
    private val SMS: Uri = Uri.parse("content://sms")
    private val names = ConcurrentHashMap<String, String>()
    private val requestCodes = AtomicInteger(1)

    @Volatile private var phoneBookLoadedAt = 0L
    @Volatile private var phoneBook: List<Pair<String, String>> = emptyList()  // (name, number)
    private val byDigits = ConcurrentHashMap<String, String>()                // last 10 digits -> name

    private const val TYPE_DRAFT = 3
    private const val BOOK_TTL_MS = 120_000L

    fun has(ctx: Context, permission: String) =
        ctx.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun digitsKey(address: String): String {
        val sb = StringBuilder(address.length)
        for (ch in address) {
            when (ch) {
                in '0'..'9' -> sb.append(ch)
                in '\u06F0'..'\u06F9' -> sb.append(('0'.code + (ch.code - 0x06F0)).toChar())
                in '\u0660'..'\u0669' -> sb.append(('0'.code + (ch.code - 0x0660)).toChar())
            }
        }
        val d = sb.toString()
        return if (d.length >= 7) d.takeLast(10) else ""
    }

    /** Preload all phone contacts in a single fast ContentResolver query (avoids N+1 PhoneLookup IPCs). */
    private fun ensurePhoneBook(ctx: Context) {
        if (!has(ctx, Manifest.permission.READ_CONTACTS)) return
        val now = System.currentTimeMillis()
        if (now - phoneBookLoadedAt < BOOK_TTL_MS && phoneBook.isNotEmpty()) return
        synchronized(this) {
            if (now - phoneBookLoadedAt < BOOK_TTL_MS && phoneBook.isNotEmpty()) return
            val list = ArrayList<Pair<String, String>>(256)
            val map = HashMap<String, String>(256)
            val seenPairs = HashSet<String>(256)
            try {
                ctx.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ),
                    null,
                    null,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC",
                )?.use { c ->
                    while (c.moveToNext()) {
                        val name = c.getString(0)?.trim() ?: continue
                        val num = c.getString(1)?.trim() ?: continue
                        if (name.isEmpty() || num.isEmpty()) continue
                        val key = digitsKey(num)
                        if (key.isNotEmpty()) {
                            map.putIfAbsent(key, name)
                            if (seenPairs.add("$name|$key")) list.add(name to num)
                        } else if (seenPairs.add("$name|$num")) {
                            list.add(name to num)
                        }
                    }
                }
            } catch (_: Exception) {
            }
            byDigits.clear()
            byDigits.putAll(map)
            phoneBook = list
            phoneBookLoadedAt = System.currentTimeMillis()
        }
    }

    /** Rows of content://sms, newest first. Some phones lack the sub_id column. */
    private fun query(ctx: Context, where: String?, args: Array<String>?): Cursor? {
        val base = arrayOf("_id", "thread_id", "address", "body", "date", "type", "read")
        return try {
            ctx.contentResolver.query(SMS, base + "sub_id", where, args, "date DESC")
        } catch (_: SecurityException) {
            throw SecurityException("sms")
        } catch (_: Exception) {
            ctx.contentResolver.query(SMS, base, where, args, "date DESC")
        }
    }

    private fun Cursor.sub(): Int {
        val i = getColumnIndex("sub_id")
        return if (i >= 0 && !isNull(i)) getInt(i) else -1
    }

    /** The newest message of each conversation, newest conversation first. */
    fun threads(ctx: Context, limit: Int, before: Long): JSONObject {
        ensurePhoneBook(ctx)
        val unread = HashMap<Long, Int>()
        ctx.contentResolver.query(SMS, arrayOf("thread_id"), "read=0 AND type=1", null, null)?.use { c ->
            while (c.moveToNext()) unread.merge(c.getLong(0), 1, Int::plus)
        }
        val items = JSONArray()
        val seen = HashSet<Long>(limit + 8)
        var more = false
        val where = if (before > 0) "date<? AND type!=3" else "type!=3"
        val args = if (before > 0) arrayOf(before.toString()) else null
        query(ctx, where, args)?.use { c ->
            while (c.moveToNext()) {
                val tid = c.getLong(1)
                if (!seen.add(tid)) continue
                if (seen.size > limit) {
                    more = true
                    break
                }
                val address = c.getString(2) ?: ""
                items.put(
                    JSONObject()
                        .put("tid", tid)
                        .put("address", address)
                        .put("name", contactName(ctx, address) ?: "")
                        .put("body", (c.getString(3) ?: "").take(200))
                        .put("date", c.getLong(4))
                        .put("type", c.getInt(5))
                        .put("unread", unread[tid] ?: 0)
                        .put("sub", c.sub())
                )
            }
        }
        return JSONObject().put("items", items).put("more", more)
    }

    fun messages(ctx: Context, tid: Long, limit: Int, before: Long): JSONObject {
        val items = JSONArray()
        var more = false
        val where = if (before > 0) "thread_id=? AND date<? AND type!=3" else "thread_id=? AND type!=3"
        val args = if (before > 0) arrayOf(tid.toString(), before.toString()) else arrayOf(tid.toString())
        query(ctx, where, args)?.use { c ->
            while (c.moveToNext()) {
                if (items.length() >= limit) {
                    more = true
                    break
                }
                items.put(
                    JSONObject()
                        .put("id", c.getLong(0))
                        .put("body", c.getString(3) ?: "")
                        .put("date", c.getLong(4))
                        .put("type", c.getInt(5))
                        .put("sub", c.sub())
                )
            }
        }
        return JSONObject().put("tid", tid).put("items", items).put("more", more)
    }

    /** Fast scan of recent incoming SMS messages (used in RAM on PC for local Bank Dashboard). */
    fun recentIncoming(ctx: Context, limit: Int): JSONObject {
        val items = JSONArray()
        query(ctx, "type=1", null)?.use { c ->
            while (c.moveToNext() && items.length() < limit) {
                items.put(
                    JSONObject()
                        .put("id", c.getLong(0))
                        .put("address", c.getString(2) ?: "")
                        .put("body", c.getString(3) ?: "")
                        .put("date", c.getLong(4))
                        .put("type", 1)
                )
            }
        }
        return JSONObject().put("items", items)
    }

    /** Full-history search across message bodies, sender numbers, and contact names. */
    fun search(ctx: Context, q: String, limit: Int): JSONObject {
        ensurePhoneBook(ctx)
        val needle = q.trim().lowercase()
        val items = JSONArray()
        if (needle.isEmpty()) return JSONObject().put("items", items)

        // Matching contact digit keys so searching a contact name also finds their SMS threads
        val matchedKeys = HashSet<String>()
        for ((name, num) in phoneBook) {
            if (name.lowercase().contains(needle) || num.lowercase().contains(needle)) {
                val dk = digitsKey(num)
                if (dk.isNotEmpty()) matchedKeys.add(dk)
            }
        }

        val seenThreads = HashSet<Long>()
        val like = "%$needle%"
        // First pass: fast SQL LIKE on body or address
        query(ctx, "(body LIKE ? OR address LIKE ?) AND type!=3", arrayOf(like, like))?.use { c ->
            while (c.moveToNext() && items.length() < limit) {
                val tid = c.getLong(1)
                if (!seenThreads.add(tid)) continue
                val address = c.getString(2) ?: ""
                items.put(
                    JSONObject()
                        .put("tid", tid)
                        .put("address", address)
                        .put("name", contactName(ctx, address) ?: "")
                        .put("body", (c.getString(3) ?: "").take(220))
                        .put("date", c.getLong(4))
                        .put("type", c.getInt(5))
                        .put("sub", c.sub())
                )
            }
        }

        // Second pass: if query matched contact names, find latest threads for those contacts
        if (matchedKeys.isNotEmpty() && items.length() < limit) {
            query(ctx, "type!=3", null)?.use { c ->
                var scanned = 0
                while (c.moveToNext() && items.length() < limit && scanned < 3000) {
                    scanned++
                    val tid = c.getLong(1)
                    if (tid in seenThreads) continue
                    val address = c.getString(2) ?: ""
                    if (digitsKey(address) in matchedKeys) {
                        seenThreads.add(tid)
                        items.put(
                            JSONObject()
                                .put("tid", tid)
                                .put("address", address)
                                .put("name", contactName(ctx, address) ?: "")
                                .put("body", (c.getString(3) ?: "").take(220))
                                .put("date", c.getLong(4))
                                .put("type", c.getInt(5))
                                .put("sub", c.sub())
                        )
                    }
                }
            }
        }
        return JSONObject().put("items", items)
    }

    /** Contact autocomplete for New Message and quick dialing. */
    fun contacts(ctx: Context, q: String, limit: Int): JSONObject {
        val out = JSONArray()
        if (!has(ctx, Manifest.permission.READ_CONTACTS)) return JSONObject().put("items", out)
        ensurePhoneBook(ctx)
        val needle = q.trim().lowercase()
        val needleDigits = digitsKey(needle).ifEmpty { needle.filter { it.isDigit() } }
        for ((name, num) in phoneBook) {
            if (out.length() >= limit) break
            val match = needle.isEmpty() ||
                name.lowercase().contains(needle) ||
                num.lowercase().contains(needle) ||
                (needleDigits.length >= 3 && digitsKey(num).contains(needleDigits))
            if (match) {
                out.put(JSONObject().put("name", name).put("number", num))
            }
        }
        return JSONObject().put("items", out)
    }

    /** Recent call log entries (missed, incoming, outgoing, rejected). */
    fun calls(ctx: Context, limit: Int): JSONObject {
        val out = JSONArray()
        if (!has(ctx, Manifest.permission.READ_CALL_LOG)) return JSONObject().put("items", out)
        ensurePhoneBook(ctx)
        val cols = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
        )
        try {
            ctx.contentResolver.query(CallLog.Calls.CONTENT_URI, cols, null, null, CallLog.Calls.DATE + " DESC")?.use { c ->
                while (c.moveToNext() && out.length() < limit) {
                    val number = c.getString(0) ?: ""
                    val cachedName = c.getString(1)?.takeIf { it.isNotBlank() }
                    val name = cachedName ?: contactName(ctx, number) ?: ""
                    val type = when (c.getInt(2)) {
                        CallLog.Calls.INCOMING_TYPE -> "in"
                        CallLog.Calls.OUTGOING_TYPE -> "out"
                        CallLog.Calls.MISSED_TYPE -> "missed"
                        CallLog.Calls.REJECTED_TYPE -> "rejected"
                        else -> "other"
                    }
                    out.put(
                        JSONObject()
                            .put("number", number)
                            .put("name", name)
                            .put("type", type)
                            .put("date", c.getLong(3))
                            .put("duration", c.getLong(4))
                    )
                }
            }
        } catch (_: Exception) {
        }
        return JSONObject().put("items", out)
    }

    fun contactName(ctx: Context, address: String): String? {
        if (address.isBlank() || !has(ctx, Manifest.permission.READ_CONTACTS)) return null
        names[address]?.let { return it.ifEmpty { null } }
        val dk = digitsKey(address)
        if (dk.isNotEmpty()) {
            byDigits[dk]?.let {
                names[address] = it
                return it
            }
        }
        var name = ""
        try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: "" }
        } catch (_: Exception) {
        }
        if (names.size > 2000) names.clear()
        names[address] = name
        return name.ifEmpty { null }
    }

    fun forgetNames() {
        names.clear()
        byDigits.clear()
        phoneBook = emptyList()
        phoneBookLoadedAt = 0L
    }

    fun sims(ctx: Context): JSONArray {
        val out = JSONArray()
        if (!has(ctx, Manifest.permission.READ_PHONE_STATE)) return out
        try {
            val sm = ctx.getSystemService(SubscriptionManager::class.java)
            for (info in sm.activeSubscriptionInfoList ?: emptyList()) {
                val label = (info.displayName ?: info.carrierName ?: "").toString()
                out.put(JSONObject().put("id", info.subscriptionId).put("slot", info.simSlotIndex).put("label", label))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun defaultSim(): Int = try {
        SubscriptionManager.getDefaultSmsSubscriptionId()
    } catch (_: Exception) {
        -1
    }

    /** Sends through the phone's SIM. The result comes back to [SentReceiver] and on to the PC. */
    @Suppress("DEPRECATION")
    fun send(ctx: Context, address: String, body: String, sub: Int, rid: Long) {
        val manager: SmsManager = when {
            sub >= 0 && Build.VERSION.SDK_INT >= 31 ->
                ctx.getSystemService(SmsManager::class.java).createForSubscriptionId(sub)
            sub >= 0 -> SmsManager.getSmsManagerForSubscriptionId(sub)
            Build.VERSION.SDK_INT >= 31 -> ctx.getSystemService(SmsManager::class.java)
            else -> SmsManager.getDefault()
        }
        val parts = manager.divideMessage(body)
        SentReceiver.expect(rid, parts.size)
        val intents = ArrayList<PendingIntent>(parts.size)
        for (i in parts.indices) {
            val intent = Intent(ctx, SentReceiver::class.java).putExtra("rid", rid)
            intents.add(
                PendingIntent.getBroadcast(
                    ctx, requestCodes.incrementAndGet(), intent,
                    PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
                )
            )
        }
        manager.sendMultipartTextMessage(address, null, parts, intents, null)
    }
}

/** Collects the per-part results of one outgoing SMS and reports once (with TTL cleanup). */
class SentReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val rid = intent.getLongExtra("rid", -1)
        val ok = resultCode == Activity.RESULT_OK
        val done = synchronized(waiting) {
            val entry = waiting[rid] ?: return
            when {
                !ok -> {
                    waiting.remove(rid)
                    true
                }
                entry.first <= 1 -> {
                    waiting.remove(rid)
                    true
                }
                else -> {
                    waiting[rid] = (entry.first - 1) to entry.second
                    false
                }
            }
        }
        if (done) {
            LinkService.post(
                ctx,
                JSONObject().put("t", "sms_result").put("rid", rid).put("ok", ok).put("err", if (ok) 0 else resultCode),
            )
        }
    }

    companion object {
        private val waiting = HashMap<Long, Pair<Int, Long>>()

        fun expect(rid: Long, parts: Int) = synchronized(waiting) {
            val now = System.currentTimeMillis()
            val it = waiting.entries.iterator()
            while (it.hasNext()) {
                if (now - it.next().value.second > 90_000L) it.remove()
            }
            waiting[rid] = parts to now
        }
    }
}
