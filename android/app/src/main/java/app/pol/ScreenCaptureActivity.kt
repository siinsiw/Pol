package app.pol

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import org.json.JSONObject

/** Prompts Android's system screen-capture consent dialog and starts [ScreenMirrorService]. */
class ScreenCaptureActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            @Suppress("DEPRECATION")
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE)
        } catch (_: Exception) {
            LinkService.postIfConnected(JSONObject().put("t", "screen_state").put("active", false).put("err", "unavailable"))
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                val svc = Intent(this, ScreenMirrorService::class.java)
                    .putExtra(ScreenMirrorService.EXTRA_CODE, resultCode)
                    .putExtra(ScreenMirrorService.EXTRA_DATA, data)
                try {
                    startForegroundService(svc)
                } catch (_: Exception) {
                    LinkService.postIfConnected(JSONObject().put("t", "screen_state").put("active", false).put("err", "fgs"))
                }
            } else {
                LinkService.postIfConnected(JSONObject().put("t", "screen_state").put("active", false).put("err", "denied"))
            }
            finish()
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    companion object {
        private const val REQ_CAPTURE = 41
    }
}
