package app.pol

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Live Wi-Fi Screen Mirror foreground service (mediaProjection type, Android 14/15/16 compliant).
 * Uses real display bounds (matching RemoteControlService 1:1 for pixel-accurate touch control),
 * supports live portrait/landscape rotation, and streams encrypted JPEG frames over Wire v2.
 */
class ScreenMirrorService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private val busy = AtomicBoolean(false)
    @Volatile private var lastSentAt = 0L
    @Volatile private var curW = 0
    @Volatile private var curH = 0

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopMirror()
            return START_NOT_STICKY
        }
        val code = intent?.getIntExtra(EXTRA_CODE, Activity.RESULT_CANCELED) ?: Activity.RESULT_CANCELED
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        } else {
            intent?.getParcelableExtra(EXTRA_DATA)
        }
        if (code != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startMirrorForeground()
        startCapture(code, data)
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!active || projection == null) return
        val hnd = handler ?: return
        hnd.post { resizeIfChanged() }
    }

    private fun startMirrorForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.channel_mirror), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stopIntent = Intent(this, ScreenMirrorService::class.java).setAction(ACTION_STOP)
        val stopPi = PendingIntent.getService(
            this, 55, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notif = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(getString(R.string.mirror_active_title))
            .setContentText(getString(R.string.mirror_active_text))
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, getString(R.string.mirror_stop), stopPi).build())
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(2, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(2, notif)
        }
    }

    private fun computeCaptureSize(): Triple<Int, Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val srcW: Int
        val srcH: Int
        val baseDpi = resources.displayMetrics.densityDpi.coerceAtLeast(160)
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            srcW = b.width().coerceAtLeast(360)
            srcH = b.height().coerceAtLeast(360)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            srcW = dm.widthPixels.coerceAtLeast(360)
            srcH = dm.heightPixels.coerceAtLeast(360)
        }
        val scale = minOf(1f, 600f / minOf(srcW, srcH).toFloat())
        val w = ((srcW * scale).toInt() and 0xFFFE).coerceAtLeast(240)
        val h = ((srcH * scale).toInt() and 0xFFFE).coerceAtLeast(240)
        val dpi = (baseDpi * scale).toInt().coerceAtLeast(120)
        return Triple(w, h, dpi)
    }

    private fun buildReader(w: Int, h: Int, hnd: Handler): ImageReader {
        val ir = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        ir.setOnImageAvailableListener({ r ->
            val img = try { r.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
            try {
                val now = SystemClock.elapsedRealtime()
                if (now - lastSentAt < 55L || !busy.compareAndSet(false, true)) return@setOnImageAvailableListener
                lastSentAt = now
                val plane = img.planes[0]
                val buf = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * w
                val bmpWidth = w + rowPadding / pixelStride
                var rawBmp: Bitmap? = null
                var cropped: Bitmap? = null
                try {
                    rawBmp = Bitmap.createBitmap(bmpWidth, h, Bitmap.Config.ARGB_8888)
                    rawBmp.copyPixelsFromBuffer(buf)
                    cropped = if (bmpWidth != w) Bitmap.createBitmap(rawBmp, 0, 0, w, h) else rawBmp
                    val baos = ByteArrayOutputStream(40_960)
                    cropped.compress(Bitmap.CompressFormat.JPEG, 68, baos)
                    val ok = LinkService.instance?.sendScreenFrame(baos.toByteArray()) ?: false
                    if (!ok) stopMirror()
                } finally {
                    if (cropped != null && cropped !== rawBmp) cropped.recycle()
                    rawBmp?.recycle()
                    busy.set(false)
                }
            } catch (_: Exception) {
                busy.set(false)
            } finally {
                img.close()
            }
        }, hnd)
        return ir
    }

    private fun resizeIfChanged() {
        val vd = virtualDisplay ?: return
        val hnd = handler ?: return
        val (w, h, dpi) = computeCaptureSize()
        if (w == curW && h == curH) return
        curW = w
        curH = h
        val oldReader = reader
        val newReader = buildReader(w, h, hnd)
        reader = newReader
        try {
            vd.resize(w, h, dpi)
            vd.setSurface(newReader.surface)
        } catch (_: Exception) {
        }
        try { oldReader?.close() } catch (_: Exception) {}
        LinkService.postIfConnected(JSONObject().put("t", "screen_state").put("active", true).put("w", w).put("h", h))
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        teardown()
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val mp = mpm.getMediaProjection(resultCode, data) ?: run {
            stopMirror()
            return
        }
        projection = mp

        val (w, h, dpi) = computeCaptureSize()
        curW = w
        curH = h

        val ht = HandlerThread("pol-mirror").apply { start() }
        val hnd = Handler(ht.looper)
        thread = ht
        handler = hnd

        mp.registerCallback(
            object : MediaProjection.Callback() {
                override fun onStop() {
                    stopMirror()
                }
            },
            hnd,
        )

        val ir = buildReader(w, h, hnd)
        reader = ir

        virtualDisplay = mp.createVirtualDisplay(
            "PolMirror", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            ir.surface, null, hnd,
        )
        active = true
        LinkService.postIfConnected(JSONObject().put("t", "screen_state").put("active", true).put("w", w).put("h", h))
    }

    private fun teardown() {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { reader?.close() } catch (_: Exception) {}
        reader = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        try { thread?.quitSafely() } catch (_: Exception) {}
        thread = null
        handler = null
        curW = 0
        curH = 0
    }

    private fun stopMirror() {
        val was = active
        active = false
        teardown()
        if (was) {
            LinkService.postIfConnected(JSONObject().put("t", "screen_state").put("active", false))
        }
        stopSelf()
    }

    override fun onDestroy() {
        stopMirror()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "app.pol.STOP_MIRROR"
        const val XFER_SCREEN = 1
        private const val CHANNEL = "mirror"

        @Volatile var active = false
    }
}
