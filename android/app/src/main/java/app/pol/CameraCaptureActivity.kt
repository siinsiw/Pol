package app.pol

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Continuity Camera: launched remotely from the PC to capture a photo or document
 * with the phone's camera and stream it straight to the PC clipboard / Downloads.
 */
class CameraCaptureActivity : Activity() {

    private var captureUri: Uri? = null
    private var mode: String = "clipboard"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mode = intent?.getStringExtra(EXTRA_MODE) ?: "clipboard"

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "Pol_Cam_$stamp.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= 29) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Pol")
            }
        }
        val uri = try {
            contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv)
        } catch (_: Exception) {
            null
        }
        if (uri == null) {
            LinkService.postIfConnected(JSONObject().put("t", "camera_canceled"))
            Toast.makeText(this, R.string.scan_failed, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        captureUri = uri
        try {
            val cam = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            @Suppress("DEPRECATION")
            startActivityForResult(cam, REQ_CAM)
        } catch (_: Exception) {
            try { contentResolver.delete(uri, null, null) } catch (_: Exception) {}
            LinkService.postIfConnected(JSONObject().put("t", "camera_canceled"))
            Toast.makeText(this, R.string.scan_failed, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_CAM) {
            val uri = captureUri
            if (resultCode == RESULT_OK && uri != null) {
                val purpose = if (mode == "clipboard") "camera_clip" else "camera_save"
                LinkService.instance?.sendUri(uri, purpose)
                Toast.makeText(this, R.string.cam_sending, Toast.LENGTH_SHORT).show()
            } else {
                if (uri != null) {
                    try { contentResolver.delete(uri, null, null) } catch (_: Exception) {}
                }
                LinkService.postIfConnected(JSONObject().put("t", "camera_canceled"))
            }
            finish()
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    companion object {
        const val EXTRA_MODE = "mode"
        private const val REQ_CAM = 31
    }
}
