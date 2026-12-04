package app.pol

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/** Main screen styled in the Pol 2.0 Liquid Glass system (recessed trays + specular glass pills). */
class MainActivity : Activity() {

    private lateinit var content: LinearLayout
    private var askedOnce = HashSet<String>()

    private val smsPerms = arrayOf(
        Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS,
    )
    private val callPerms = arrayOf(
        Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.ANSWER_PHONE_CALLS,
    )
    private val photoPerms: Array<String>
        get() = if (Build.VERSION.SDK_INT >= 33) {
            arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(36))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(getColor(R.color.paper))
            isFillViewport = true
            addView(content, MATCH_PARENT, WRAP_CONTENT)
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(WindowInsets.Type.systemBars())
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                }
                insets
            }
        }
        setContentView(scroll)
        handleLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    override fun onResume() {
        super.onResume()
        LinkService.onChange = { runOnUiThread { draw() } }
        LinkService.start(this)
        LinkService.instance?.apply {
            stopRing()
            sendStatus()
        }
        draw()
    }

    override fun onPause() {
        LinkService.onChange = null
        super.onPause()
    }

    // ---------------------------------------------------------------- pairing

    private fun handleLink(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "pol") return
        val candidate = Prefs.parse(data.toString())
        if (candidate == null) {
            Toast.makeText(this, R.string.bad_code, Toast.LENGTH_LONG).show()
            return
        }
        val name = candidate.pcName.ifBlank { candidate.hosts.firstOrNull() ?: "?" }
        val hostList = candidate.hosts.joinToString(", ")
        AlertDialog.Builder(this)
            .setTitle(R.string.confirm_pair_title)
            .setMessage(getString(R.string.confirm_pair_msg, name, hostList))
            .setPositiveButton(R.string.confirm_pair_yes) { _, _ -> applyPairing(candidate) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun scan() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, ScanActivity::class.java), SCAN)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.scan_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun pickFilesToSend() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(pick, PICK_FILES)
        } catch (_: Exception) {
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == SCAN) {
            if (resultCode == RESULT_OK) data?.getStringExtra(ScanActivity.EXTRA_TEXT)?.let { pairWith(it) }
            return
        }
        if (requestCode == PICK_FILES && resultCode == RESULT_OK && data != null) {
            val service = LinkService.instance
            if (service == null || !LinkService.connected) {
                Toast.makeText(this, R.string.share_not_connected, Toast.LENGTH_SHORT).show()
                return
            }
            val clip = data.clipData
            if (clip != null && clip.itemCount > 0) {
                for (i in 0 until clip.itemCount) service.sendUri(clip.getItemAt(i).uri, "file")
                Toast.makeText(this, getString(R.string.share_sending_many, clip.itemCount), Toast.LENGTH_SHORT).show()
            } else if (data.data != null) {
                service.sendUri(data.data!!, "file")
                Toast.makeText(this, R.string.share_sending_one, Toast.LENGTH_SHORT).show()
            }
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    private fun pairWith(text: String) {
        val pairing = Prefs.parse(text)
        if (pairing == null) {
            Toast.makeText(this, R.string.bad_code, Toast.LENGTH_LONG).show()
            return
        }
        applyPairing(pairing)
    }

    private fun applyPairing(pairing: Pairing) {
        Prefs.save(this, pairing)
        LinkService.start(this)
        LinkService.instance?.reconnectNow()
        draw()
    }

    private fun confirmUnpair(pairing: Pairing) {
        val name = pairing.pcName.ifBlank { getString(R.string.your_computer) }
        AlertDialog.Builder(this)
            .setTitle(R.string.unpair)
            .setMessage(getString(R.string.confirm_unpair_msg, name))
            .setPositiveButton(R.string.unpair) { _, _ ->
                Prefs.remove(this, pairing.id)
                if (Prefs.loadAll(this).isEmpty()) LinkService.stop(this)
                else LinkService.instance?.reconnectNow()
                draw()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun editManualHost(pairing: Pairing) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            hint = "100.64.0.1"
            setText(pairing.manualHost)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.manual_host_title)
            .setMessage(R.string.manual_host_hint)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                Prefs.setManualHost(this, pairing.id, input.text.toString())
                LinkService.instance?.reconnectNow()
                draw()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun editScratchpad() {
        val input = EditText(this).apply {
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
            setText(Prefs.scratchpad(this@MainActivity))
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.opt_scratchpad)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val txt = input.text.toString()
                Prefs.setScratchpad(this, txt)
                LinkService.postIfConnected(JSONObject().put("t", "scratchpad").put("text", txt))
                draw()
            }
            .setNeutralButton(R.string.crash_copy) { _, _ ->
                val txt = input.text.toString()
                if (txt.isNotBlank()) {
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Pol", txt))
                    Toast.makeText(this, R.string.crash_copied, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun sendClipboardNow() {
        val cm = getSystemService(ClipboardManager::class.java)
        val txt = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        if (txt.isNullOrBlank()) {
            Toast.makeText(this, R.string.clip_empty, Toast.LENGTH_SHORT).show()
            return
        }
        LinkService.post(this, JSONObject().put("t", "clip").put("text", txt.take(200_000)))
        Toast.makeText(this, R.string.clip_sent, Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------ permissions

    private fun granted(perms: Array<String>) = perms.all { SmsStore.has(this, it) }

    private fun ask(perms: Array<String>) {
        val missing = perms.filter { !SmsStore.has(this, it) }
        val blocked = missing.any { it in askedOnce && !shouldShowRequestPermissionRationale(it) }
        if (blocked) openAppInfo()
        else {
            askedOnce.addAll(missing)
            requestPermissions(missing.toTypedArray(), 1)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        SmsStore.forgetNames()
        LinkService.instance?.sendStatus()
        draw()
    }

    private fun openAppInfo() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    private fun openNotificationAccess() {
        val mine = ComponentName(this, NotifListener::class.java)
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                        .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, mine.flattenToString())
                )
                return
            }
        } catch (_: Exception) {
        }
        startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    private fun batteryExempt() =
        getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)

    @Suppress("BatteryLife")
    private fun askBattery() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    // ---------------------------------------------------- Liquid Glass layout

    private fun draw() {
        content.removeAllViews()
        val all = Prefs.loadAll(this)
        val pairing = Prefs.load(this)
        val pc = pairing?.pcName?.ifBlank { null } ?: getString(R.string.your_computer)

        // Hero Glass Card
        val hero = glassTray(pad = 18)
        val mark = SpannableString("Pol.").apply {
            setSpan(ForegroundColorSpan(Color.parseColor("#2D7DFF")), 3, 4, 0)
        }
        hero.addView(text(mark, 44f, R.color.ink, bold = true).apply { letterSpacing = -0.04f })

        val headline = when {
            pairing == null -> getString(R.string.head_unpaired)
            LinkService.connected -> getString(R.string.head_connected, pc)
            else -> getString(R.string.head_searching, pc)
        }
        hero.addView(text(headline, 21f, R.color.ink, bold = true), margins(top = 10))

        val subText = when {
            pairing == null -> getString(R.string.sub_unpaired)
            LinkService.connected -> {
                val diag = listOf(LinkService.connectedTransport, LinkService.connectedPeerIp)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                if (diag.isNotEmpty()) "${getString(R.string.sub_connected)}\n$diag · E2E v2" else getString(R.string.sub_connected)
            }
            else -> getString(R.string.sub_searching)
        }
        hero.addView(text(subText, 13.5f, R.color.ink2), margins(top = 6))

        if (pairing == null) {
            hero.addView(pillButton(getString(R.string.scan), tone = Tone.COBALT) { scan() }, margins(top = 18))
        } else {
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            if (LinkService.connected) {
                actions.addView(
                    pillButton(getString(R.string.action_send_clip), tone = Tone.COBALT, compact = true) { sendClipboardNow() },
                    LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) },
                )
                actions.addView(
                    pillButton(getString(R.string.action_send_file), tone = Tone.GLASS, compact = true) { pickFilesToSend() },
                    WRAP_CONTENT, WRAP_CONTENT,
                )
            } else {
                actions.addView(
                    pillButton(getString(R.string.action_reconnect), tone = Tone.COBALT, compact = true) {
                        LinkService.start(this)
                        LinkService.instance?.reconnectNow()
                    },
                    WRAP_CONTENT, WRAP_CONTENT,
                )
            }
            hero.addView(actions, margins(top = 16))
        }
        content.addView(hero)

        PolApp.lastCrash(this)?.let { crashNote(it) }

        // Permissions Tray
        content.addView(sectionLabel(R.string.section_access), margins(top = 22, bottom = 8))
        val permTray = glassTray()
        addPermPill(permTray, R.string.perm_sms, R.string.perm_sms_hint, granted(smsPerms)) { ask(smsPerms) }
        addPermPill(permTray, R.string.perm_contacts, R.string.perm_contacts_hint, granted(arrayOf(Manifest.permission.READ_CONTACTS))) {
            ask(arrayOf(Manifest.permission.READ_CONTACTS))
        }
        addPermPill(permTray, R.string.perm_calls, R.string.perm_calls_hint, granted(callPerms)) { ask(callPerms) }
        addPermPill(permTray, R.string.perm_photos, R.string.perm_photos_hint, MediaStoreBridge.hasPhotoPermission(this)) { ask(photoPerms) }
        val notifOn = NotifListener.enabled(this)
        addPermPill(permTray, R.string.perm_notif, R.string.perm_notif_hint, notifOn) { openNotificationAccess() }
        val controlOn = RemoteControlService.isEnabled()
        addPermPill(permTray, R.string.perm_control, R.string.perm_control_hint, controlOn) {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
            }
        }
        if ((!notifOn || !controlOn) && Build.VERSION.SDK_INT >= 33) {
            permTray.addView(text(getString(R.string.restricted_hint), 12.5f, R.color.ink3).apply {
                setPadding(dp(10), dp(4), dp(10), dp(4))
            })
            permTray.addView(pillButton(getString(R.string.app_info), tone = Tone.GLASS, compact = true) { openAppInfo() }, margins(top = 4, bottom = 6))
        }
        addPermPill(permTray, R.string.perm_battery, R.string.perm_battery_hint, batteryExempt()) { askBattery() }
        if (Build.VERSION.SDK_INT >= 33) {
            val perm = arrayOf(Manifest.permission.POST_NOTIFICATIONS)
            addPermPill(permTray, R.string.perm_status, R.string.perm_status_hint, granted(perm)) { ask(perm) }
        }
        content.addView(permTray)

        // Connection & Privacy Tray
        if (pairing != null) {
            content.addView(sectionLabel(R.string.section_options), margins(top = 22, bottom = 8))
            val optTray = glassTray()
            val autoSync = Prefs.autoSyncPhotos(this)
            addActionPill(
                optTray, getString(R.string.opt_auto_sync), getString(R.string.opt_auto_sync_hint),
                getString(if (autoSync) R.string.on else R.string.off),
                if (autoSync) Tone.COBALT else Tone.GLASS,
            ) {
                Prefs.setAutoSyncPhotos(this, !autoSync)
                LinkService.instance?.sendStatus()
                draw()
            }
            val note = Prefs.scratchpad(this)
            addActionPill(
                optTray, getString(R.string.opt_scratchpad),
                note.ifBlank { getString(R.string.opt_scratchpad_empty) }.take(70),
                getString(R.string.edit), Tone.GLASS,
            ) { editScratchpad() }
            val priv = Prefs.privacyMode(this)
            addActionPill(
                optTray, getString(R.string.opt_privacy), getString(R.string.opt_privacy_hint),
                getString(if (priv) R.string.on else R.string.off),
                if (priv) Tone.CRIMSON else Tone.GLASS,
            ) {
                Prefs.setPrivacyMode(this, !priv)
                LinkService.instance?.sendStatus()
                draw()
            }
            val vpn = Prefs.vpnMode(this)
            addActionPill(
                optTray, getString(R.string.opt_vpn), getString(R.string.opt_vpn_hint),
                getString(if (vpn) R.string.on else R.string.off),
                if (vpn) Tone.COBALT else Tone.GLASS,
            ) {
                Prefs.setVpnMode(this, !vpn)
                LinkService.instance?.reconnectNow()
                draw()
            }
            addActionPill(
                optTray, getString(R.string.manual_host_title),
                pairing.manualHost.ifBlank { getString(R.string.manual_host_none) },
                getString(R.string.edit), Tone.GLASS,
            ) { editManualHost(pairing) }
            content.addView(optTray)

            // Paired Computers Tray
            content.addView(sectionLabel(R.string.section_computers), margins(top = 22, bottom = 8))
            val pcTray = glassTray()
            for (item in all) {
                val isActive = item.id == pairing.id
                val title = item.pcName.ifBlank { item.hosts.firstOrNull() ?: item.id }
                val subtitle = if (isActive && LinkService.connected) getString(R.string.connected_badge)
                else if (isActive) getString(R.string.active_badge)
                else item.hosts.firstOrNull() ?: ""
                addActionPill(
                    pcTray, title, subtitle,
                    if (isActive) getString(R.string.unpair_short) else getString(R.string.switch_pc),
                    if (isActive) Tone.CRIMSON else Tone.COBALT,
                ) {
                    if (isActive) confirmUnpair(item)
                    else {
                        Prefs.select(this, item.id)
                        LinkService.instance?.reconnectNow()
                        draw()
                    }
                }
            }
            pcTray.addView(
                pillButton(getString(R.string.add_computer), tone = Tone.GLASS, compact = true) { scan() },
                margins(top = 6),
            )
            content.addView(pcTray)
        }
    }

    private fun crashNote(details: String) {
        val box = glassTray(pad = 14)
        box.addView(text(getString(R.string.crash_title), 15f, R.color.signal, bold = true))
        box.addView(text(getString(R.string.crash_hint), 12.5f, R.color.ink3), margins(top = 4))
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(
            pillButton(getString(R.string.crash_copy), tone = Tone.GLASS, compact = true) {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Pol", details))
                Toast.makeText(this, R.string.crash_copied, Toast.LENGTH_SHORT).show()
            },
            LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginEnd = dp(8) },
        )
        actions.addView(
            pillButton(getString(R.string.crash_dismiss), tone = Tone.CRIMSON, compact = true) {
                PolApp.forgetCrash(this)
                draw()
            },
            WRAP_CONTENT, WRAP_CONTENT,
        )
        box.addView(actions, margins(top = 10))
        content.addView(box, margins(top = 16))
    }

    private enum class Tone { GLASS, COBALT, CRIMSON }

    private fun sectionLabel(res: Int) = text(getString(res).uppercase(), 11.5f, R.color.ink3, bold = true).apply {
        letterSpacing = 0.08f
        setPadding(dp(10), 0, dp(10), 0)
    }

    private fun glassTray(pad: Int = 10) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        background = GradientDrawable().apply {
            cornerRadius = dp(26).toFloat()
            setColor(getColor(R.color.tray))
            setStroke(dp(1), getColor(R.color.line))
        }
    }

    private fun pillCardDrawable() = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(getColor(R.color.pill_top), getColor(R.color.pill_bot)),
    ).apply {
        cornerRadius = dp(20).toFloat()
        setStroke(dp(1), getColor(R.color.rim))
    }

    private fun addPermPill(parent: ViewGroup, label: Int, hint: Int, on: Boolean, allow: () -> Unit) {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(14), dp(12))
            background = pillCardDrawable()
            elevation = dp(2).toFloat()
        }
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(text(getString(label), 14.5f, R.color.ink, bold = true))
        words.addView(text(getString(hint), 12f, R.color.ink3))
        line.addView(words, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        if (on) {
            val badge = text(getString(R.string.on), 12f, R.color.ok, bold = true).apply {
                setPadding(dp(12), dp(5), dp(12), dp(5))
                background = GradientDrawable().apply {
                    cornerRadius = dp(99).toFloat()
                    setColor(getColor(R.color.ok_soft))
                }
            }
            line.addView(badge, WRAP_CONTENT, WRAP_CONTENT)
        } else {
            line.addView(pillButton(getString(R.string.allow), tone = Tone.COBALT, compact = true, onClick = allow), WRAP_CONTENT, WRAP_CONTENT)
        }
        parent.addView(line, margins(bottom = 7))
    }

    private fun addActionPill(
        parent: ViewGroup,
        title: String,
        subtitle: String,
        btnLabel: String,
        tone: Tone,
        onClick: () -> Unit,
    ) {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(14), dp(12))
            background = pillCardDrawable()
            elevation = dp(2).toFloat()
        }
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        words.addView(text(title, 14.5f, R.color.ink, bold = true))
        if (subtitle.isNotBlank()) words.addView(text(subtitle, 12f, R.color.ink3))
        line.addView(words, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        line.addView(pillButton(btnLabel, tone = tone, compact = true, onClick = onClick), WRAP_CONTENT, WRAP_CONTENT)
        parent.addView(line, margins(bottom = 7))
    }

    private fun text(value: CharSequence, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(getColor(color))
        if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        setLineSpacing(0f, if (size > 20f) 1.15f else 1.28f)
    }

    private fun pillButton(label: String, tone: Tone, compact: Boolean = false, onClick: () -> Unit) =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (compact) 13f else 15.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            if (compact) setPadding(dp(16), dp(7), dp(16), dp(7)) else setPadding(dp(24), dp(13), dp(24), dp(13))
            elevation = dp(3).toFloat()
            when (tone) {
                Tone.COBALT -> {
                    setTextColor(Color.WHITE)
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(getColor(R.color.cobalt_top), getColor(R.color.cobalt)),
                    ).apply {
                        cornerRadius = dp(99).toFloat()
                        setStroke(dp(1), Color.parseColor("#88FFFFFF"))
                    }
                }
                Tone.CRIMSON -> {
                    setTextColor(Color.WHITE)
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(getColor(R.color.signal_top), getColor(R.color.signal)),
                    ).apply {
                        cornerRadius = dp(99).toFloat()
                        setStroke(dp(1), Color.parseColor("#88FFFFFF"))
                    }
                }
                Tone.GLASS -> {
                    setTextColor(getColor(R.color.ink))
                    background = GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM,
                        intArrayOf(getColor(R.color.pill_top), getColor(R.color.pill_bot)),
                    ).apply {
                        cornerRadius = dp(99).toFloat()
                        setStroke(dp(1), getColor(R.color.rim))
                    }
                }
            }
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun margins(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val SCAN = 7
        const val PICK_FILES = 8
    }
}
