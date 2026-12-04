package app.pol

import android.app.Activity
import android.content.ClipboardManager
import android.os.Bundle
import android.widget.Toast
import org.json.JSONObject

/**
 * Translucent one-frame Activity launched from the status notification button or Quick Settings Tile.
 * Having window focus lets Android 10–16 legally read the clipboard and send it to the PC.
 */
class ClipSendActivity : Activity() {
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        handled = true
        val cm = getSystemService(ClipboardManager::class.java)
        val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        when {
            !LinkService.connected -> Toast.makeText(this, R.string.share_not_connected, Toast.LENGTH_SHORT).show()
            text.isNullOrBlank() -> Toast.makeText(this, R.string.clip_empty, Toast.LENGTH_SHORT).show()
            else -> {
                LinkService.post(this, JSONObject().put("t", "clip").put("text", text.take(200_000)))
                Toast.makeText(this, R.string.clip_sent, Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }
}
