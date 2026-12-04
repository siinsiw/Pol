package app.pol

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Official Android AccessibilityService powering wireless touch, swipe, scroll,
 * system navigation (Back/Home/Recents/Shade/Lock/Screenshot), and keyboard input
 * from the paired PC over Pol's encrypted Wire v2 link. Zero root, zero cable.
 */
class RemoteControlService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        LinkService.notifyStateChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // We only act on explicit remote commands from the paired PC.
    }

    override fun onInterrupt() {
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        LinkService.notifyStateChanged()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        LinkService.notifyStateChanged()
        super.onDestroy()
    }

    private fun screenSize(): Pair<Float, Float> {
        val wm = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            b.width().toFloat().coerceAtLeast(1f) to b.height().toFloat().coerceAtLeast(1f)
        } else {
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealMetrics(dm)
            dm.widthPixels.toFloat().coerceAtLeast(1f) to dm.heightPixels.toFloat().coerceAtLeast(1f)
        }
    }

    fun tap(nx: Float, ny: Float, durationMs: Long = 45L) {
        main.post {
            try {
                val (w, h) = screenSize()
                val x = (nx.coerceIn(0.002f, 0.998f) * w)
                val y = (ny.coerceIn(0.002f, 0.998f) * h)
                val path = Path().apply { moveTo(x, y) }
                val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(25L, 2500L))
                dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
            } catch (_: Exception) {
            }
        }
    }

    fun swipe(nx1: Float, ny1: Float, nx2: Float, ny2: Float, durationMs: Long = 220L) {
        main.post {
            try {
                val (w, h) = screenSize()
                val x1 = nx1.coerceIn(0.002f, 0.998f) * w
                val y1 = ny1.coerceIn(0.002f, 0.998f) * h
                var x2 = nx2.coerceIn(0.002f, 0.998f) * w
                var y2 = ny2.coerceIn(0.002f, 0.998f) * h
                if (kotlin.math.abs(x2 - x1) < 2f && kotlin.math.abs(y2 - y1) < 2f) {
                    y2 = (y1 + 2f).coerceAtMost(h - 1f)
                }
                val path = Path().apply {
                    moveTo(x1, y1)
                    lineTo(x2, y2)
                }
                val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(50L, 1500L))
                dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
            } catch (_: Exception) {
            }
        }
    }

    fun globalAction(action: String) {
        main.post {
            try {
                when (action) {
                    "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
                    "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
                    "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
                    "notifs" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                    "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
                    "power" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
                    "lock" -> if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                    "screenshot" -> if (Build.VERSION.SDK_INT >= 28) performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun inputText(text: String) {
        if (text.isEmpty()) return
        main.post {
            try {
                val node = findEditableFocus() ?: return@post
                val cur = currentText(node)
                val (start, end) = currentSelection(node, cur.length)
                val updated = cur.substring(0, start) + text + cur.substring(end)
                setNodeText(node, updated, start + text.length)
            } catch (_: Exception) {
            }
        }
    }

    fun inputKey(key: String) {
        main.post {
            try {
                val node = findEditableFocus()
                when (key) {
                    "backspace" -> {
                        node ?: return@post
                        val cur = currentText(node)
                        if (cur.isEmpty()) return@post
                        val (start, end) = currentSelection(node, cur.length)
                        val updated: String
                        val nextPos: Int
                        if (end > start) {
                            updated = cur.substring(0, start) + cur.substring(end)
                            nextPos = start
                        } else if (start > 0) {
                            updated = cur.substring(0, start - 1) + cur.substring(start)
                            nextPos = start - 1
                        } else {
                            return@post
                        }
                        setNodeText(node, updated, nextPos)
                    }
                    "enter" -> {
                        node ?: return@post
                        var handled = false
                        if (Build.VERSION.SDK_INT >= 30) {
                            handled = node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                        }
                        if (!handled && node.isMultiLine) {
                            val cur = currentText(node)
                            val (start, end) = currentSelection(node, cur.length)
                            setNodeText(node, cur.substring(0, start) + "\n" + cur.substring(end), start + 1)
                        }
                    }
                    "paste" -> node?.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                    "clear" -> node?.let { setNodeText(it, "", 0) }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun currentText(node: AccessibilityNodeInfo): String {
        if (Build.VERSION.SDK_INT >= 26 && node.isShowingHintText) return ""
        return node.text?.toString() ?: ""
    }

    private fun currentSelection(node: AccessibilityNodeInfo, len: Int): Pair<Int, Int> {
        val s = node.textSelectionStart
        val e = node.textSelectionEnd
        if (s < 0 || e < 0) return len to len
        val a = minOf(s, e).coerceIn(0, len)
        val b = maxOf(s, e).coerceIn(0, len)
        return a to b
    }

    private fun setNodeText(node: AccessibilityNodeInfo, text: String, cursor: Int) {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        val pos = cursor.coerceIn(0, text.length)
        val sel = Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, pos)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, pos)
        }
        node.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel)
    }

    private fun findEditableFocus(): AccessibilityNodeInfo? {
        val focused = try {
            findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        } catch (_: Exception) {
            null
        }
        if (focused != null && focused.isEditable) return focused
        val root = rootInActiveWindow ?: return focused
        return searchEditable(root, 0) ?: focused
    }

    private fun searchEditable(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 16) return null
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val hit = searchEditable(child, depth + 1)
            if (hit != null) return hit
        }
        return null
    }

    companion object {
        @Volatile var instance: RemoteControlService? = null

        fun isEnabled(): Boolean = instance != null
    }
}
