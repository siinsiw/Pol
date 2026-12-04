package app.pol

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import org.json.JSONObject

/**
 * Android Share Sheet target ("Share -> Pol"):
 *  - Plain text or URLs -> immediately pushed to the PC's clipboard.
 *  - Single or multiple images/files -> streamed encrypted to PC Downloads/Pol.
 */
class ShareActivity : Activity() {

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val service = LinkService.instance
        if (service == null || !LinkService.connected) {
            LinkService.start(this)
            Toast.makeText(this, R.string.share_not_connected, Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        when (intent?.action) {
            Intent.ACTION_SEND -> {
                val stream: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (stream != null) {
                    service.sendUri(stream, "file")
                    Toast.makeText(this, R.string.share_sending_one, Toast.LENGTH_SHORT).show()
                } else if (!text.isNullOrBlank()) {
                    LinkService.post(this, JSONObject().put("t", "clip").put("text", text.take(200_000)))
                    Toast.makeText(this, R.string.clip_sent, Toast.LENGTH_SHORT).show()
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (!uris.isNullOrEmpty()) {
                    for (u in uris) service.sendUri(u, "file")
                    Toast.makeText(this, getString(R.string.share_sending_many, uris.size), Toast.LENGTH_SHORT).show()
                }
            }
        }
        finish()
    }
}
