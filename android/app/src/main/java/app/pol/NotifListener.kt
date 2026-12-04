package app.pol

import android.app.Notification
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Mirrors phone notifications (with images, inline replies, and action buttons) to the PC,
 * and exposes active phone media playback controls via MediaSessionManager.
 */
class NotifListener : NotificationListenerService() {

    private val lastSent = HashMap<String, Int>()
    private val labels = ConcurrentHashMap<String, String>()
    private var mediaManager: MediaSessionManager? = null
    private var activeController: MediaController? = null

    private val mediaCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = pushMediaState()
        override fun onMetadataChanged(metadata: MediaMetadata?) = pushMediaState()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        attachMediaController(controllers)
    }

    override fun onListenerConnected() {
        instance = this
        LinkService.start(this)
        startMediaWatcher()
        LinkService.instance?.let { service ->
            service.sendStatus()
            if (!Prefs.privacyMode(this)) {
                LinkService.postIfConnected(JSONObject().put("t", "notifs").put("items", snapshot()))
            }
            pushMediaState()
        }
    }

    override fun onListenerDisconnected() {
        stopMediaWatcher()
        instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (Prefs.privacyMode(this)) return
        val item = describe(sbn, includeImage = true) ?: return
        val hash = (item.optString("title") + "\u0000" + item.optString("text")).hashCode()
        synchronized(lastSent) {
            if (lastSent[sbn.key] == hash) return
            if (lastSent.size > 500) lastSent.clear()
            lastSent[sbn.key] = hash
        }
        LinkService.postIfConnected(item.put("t", "notif"))
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        val known = synchronized(lastSent) { lastSent.remove(sbn.key) != null }
        if (known) LinkService.postIfConnected(JSONObject().put("t", "notif_gone").put("key", sbn.key))
    }

    /** Everything currently in the shade that is worth showing, for a PC that just connected. */
    fun snapshot(): JSONArray {
        val out = JSONArray()
        if (Prefs.privacyMode(this)) return out
        try {
            for (sbn in activeNotifications ?: emptyArray()) {
                val item = describe(sbn, includeImage = false) ?: continue
                synchronized(lastSent) {
                    lastSent[sbn.key] = (item.optString("title") + "\u0000" + item.optString("text")).hashCode()
                }
                out.put(item.put("silent", true))
            }
        } catch (_: Exception) {
        }
        return out
    }

    @Suppress("DEPRECATION")
    private fun describe(sbn: StatusBarNotification, includeImage: Boolean): JSONObject? {
        val n = sbn.notification ?: return null
        if (sbn.packageName == packageName || sbn.isOngoing) return null
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        when (n.category) {
            Notification.CATEGORY_CALL, Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_SERVICE, Notification.CATEGORY_SYSTEM -> return null
        }
        if (sbn.packageName == Telephony.Sms.getDefaultSmsPackage(this)) return null

        val extras = n.extras ?: return null
        val title = (extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE))?.toString()?.trim() ?: ""
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim() ?: ""
        if (title.isEmpty() && text.isEmpty()) return null

        var silent = false
        try {
            val ranking = Ranking()
            if (currentRanking.getRanking(sbn.key, ranking)) {
                silent = ranking.importance < android.app.NotificationManager.IMPORTANCE_DEFAULT
            }
        } catch (_: Exception) {
        }

        val actionsJson = JSONArray()
        n.actions?.forEachIndexed { idx, act ->
            val hasFreeForm = act.remoteInputs?.any { it.allowFreeFormInput } == true
            val titleStr = act.title?.toString()?.trim()
            if (!hasFreeForm && !titleStr.isNullOrEmpty() && act.actionIntent != null) {
                actionsJson.put(JSONObject().put("i", idx).put("label", titleStr.take(32)))
            }
        }

        val obj = JSONObject()
            .put("key", sbn.key)
            .put("pkg", sbn.packageName)
            .put("app", label(sbn.packageName))
            .put("title", title.take(200))
            .put("text", text.take(1000))
            .put("time", if (n.`when` > 0) n.`when` else sbn.postTime)
            .put("reply", replyAction(n) != null)
            .put("actions", actionsJson)
            .put("silent", silent)

        if (includeImage) {
            extractPicture(extras)?.let { obj.put("img", it) }
        }
        return obj
    }

    @Suppress("DEPRECATION")
    private fun extractPicture(extras: Bundle): String? {
        return try {
            val raw: Bitmap? = when {
                extras.containsKey(Notification.EXTRA_PICTURE) ->
                    extras.getParcelable(Notification.EXTRA_PICTURE) as? Bitmap
                Build.VERSION.SDK_INT >= 31 && extras.containsKey(Notification.EXTRA_PICTURE_ICON) -> {
                    val icon = extras.getParcelable(Notification.EXTRA_PICTURE_ICON) as? Icon
                    (icon?.loadDrawable(this) as? BitmapDrawable)?.bitmap
                }
                else -> null
            }
            val bmp = raw ?: return null
            if (bmp.width <= 0 || bmp.height <= 0) return null
            val maxDim = 480
            val scale = minOf(1f, maxDim.toFloat() / maxOf(bmp.width, bmp.height))
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
            } else bmp
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
            if (scaled !== bmp) scaled.recycle()
            val bytes = out.toByteArray()
            if (bytes.size > 65_000) null else Base64.encodeToString(bytes, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun label(pkg: String): String = labels.getOrPut(pkg) {
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }
    }

    private fun replyAction(n: Notification): Notification.Action? =
        n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }

    fun dismiss(key: String) {
        try {
            cancelNotification(key)
        } catch (_: Exception) {
        }
    }

    fun dismissAll() {
        try {
            cancelAllNotifications()
        } catch (_: Exception) {
        }
    }

    fun reply(key: String, text: String): Boolean {
        return try {
            val sbn = activeNotifications?.firstOrNull { it.key == key } ?: return false
            val action = replyAction(sbn.notification) ?: return false
            val inputs = action.remoteInputs ?: return false
            val results = Bundle()
            for (input in inputs) results.putCharSequence(input.resultKey, text)
            val intent = Intent()
            RemoteInput.addResultsToIntent(inputs, intent, results)
            action.actionIntent.send(this, 0, intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun invokeAction(key: String, index: Int): Boolean {
        return try {
            val sbn = activeNotifications?.firstOrNull { it.key == key } ?: return false
            val act = sbn.notification.actions?.getOrNull(index) ?: return false
            act.actionIntent?.send()
            true
        } catch (_: Exception) {
            false
        }
    }

    // --------------------------------------------------- Now Playing / Media

    private fun startMediaWatcher() {
        try {
            val mm = getSystemService(MediaSessionManager::class.java) ?: return
            mediaManager = mm
            val comp = ComponentName(this, NotifListener::class.java)
            mm.addOnActiveSessionsChangedListener(sessionsListener, comp)
            attachMediaController(mm.getActiveSessions(comp))
        } catch (_: Exception) {
        }
    }

    private fun stopMediaWatcher() {
        try {
            activeController?.unregisterCallback(mediaCallback)
            activeController = null
            mediaManager?.removeOnActiveSessionsChangedListener(sessionsListener)
            mediaManager = null
        } catch (_: Exception) {
        }
    }

    private fun attachMediaController(controllers: List<MediaController>?) {
        try {
            activeController?.unregisterCallback(mediaCallback)
            activeController = controllers?.firstOrNull { c ->
                c.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: controllers?.firstOrNull()
            activeController?.registerCallback(mediaCallback)
            pushMediaState()
        } catch (_: Exception) {
        }
    }

    fun currentMediaJson(): JSONObject {
        val c = activeController ?: return JSONObject().put("t", "media").put("active", false)
        val meta = c.metadata
        val state = c.playbackState?.state
        val playing = state == PlaybackState.STATE_PLAYING
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)?.take(120) ?: ""
        val artist = (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "").take(120)
        return JSONObject()
            .put("t", "media")
            .put("active", title.isNotEmpty() || playing)
            .put("playing", playing)
            .put("title", title)
            .put("artist", artist)
            .put("app", label(c.packageName))
    }

    fun pushMediaState() {
        LinkService.postIfConnected(currentMediaJson())
    }

    fun mediaCmd(cmd: String): Boolean {
        val ctrl = activeController ?: return false
        return try {
            when (cmd) {
                "play_pause" -> {
                    if (ctrl.playbackState?.state == PlaybackState.STATE_PLAYING) ctrl.transportControls.pause()
                    else ctrl.transportControls.play()
                }
                "play" -> ctrl.transportControls.play()
                "pause" -> ctrl.transportControls.pause()
                "next" -> ctrl.transportControls.skipToNext()
                "prev" -> ctrl.transportControls.skipToPrevious()
                else -> return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        @Volatile var instance: NotifListener? = null

        fun enabled(ctx: Context): Boolean {
            val list = Settings.Secure.getString(ctx.contentResolver, "enabled_notification_listeners") ?: return false
            val mine = LinkService.listenerComponent(ctx)
            return list.split(':').any { it == mine.flattenToString() || it == mine.flattenToShortString() }
        }
    }
}
