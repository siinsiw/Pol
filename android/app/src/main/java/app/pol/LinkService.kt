package app.pol

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.Base64
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Keeps one Wire v2 encrypted session with the paired computer over Wi-Fi, USB ADB, or VPN.
 *
 * Security & reliability upgrades in v2:
 *  - UDP discovery (`where` / `here`) is HMAC-authenticated so LAN devices cannot hijack or drop sessions.
 *  - Incoming TCP accept uses a bounded executor pool (no unbounded thread spawn).
 *  - Supports multiplexed binary chunks for fast file & photo streaming alongside JSON RPC.
 *  - Restores original alarm volume when Find My Phone ringing ends.
 */
class LinkService : Service() {

    private class Session(val wire: Wire, val dialedBy: String, val pairId: String) {
        val since = SystemClock.elapsedRealtime()
    }

    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newFixedThreadPool(2)         // SMS/photo queries, icons
    private val acceptPool = Executors.newFixedThreadPool(4)   // bounded TCP handshake pool
    private val xferPool = Executors.newSingleThreadExecutor() // outgoing file/photo streaming
    private val out = Executors.newSingleThreadExecutor()      // ordered encrypted writes
    private val sessionLock = Any()
    private val dialLock = Object()

    private val seenUdpNonces = LinkedHashSet<String>()
    private val incomingSinks = ConcurrentHashMap<Int, MediaStoreBridge.IncomingSink>()
    private val nextXferId = AtomicInteger(50_000)

    @Volatile private var session: Session? = null
    @Volatile private var running = false
    @Volatile private var wifi: Network? = null
    @Volatile private var dialNow = false
    @Volatile private var handshaking = false
    private var server: ServerSocket? = null
    private var udp: DatagramSocket? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var ringtone: Ringtone? = null
    private var savedAlarmVol = -1
    private var lastBattery = -1
    private var lastCharging = false

    // ------------------------------------------------------------- lifecycle

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        running = true
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pol:link").apply { setReferenceCounted(false) }
        showStatus()

        val cm = getSystemService(ConnectivityManager::class.java)
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        try {
            cm.registerNetworkCallback(request, networkCallback)
        } catch (_: Exception) {
        }
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        registerReceiver(ringerReceiver, IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION))
        watchSms()
        watchPhotos()

        Thread(::listenLoop, "pol-listen").start()
        Thread(::udpLoop, "pol-udp").start()
        Thread(::dialLoop, "pol-dial").start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Prefs.loadAll(this).isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        kick()
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        instance = null
        try {
            getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(batteryReceiver)
        } catch (_: Exception) {
        }
        try {
            unregisterReceiver(ringerReceiver)
        } catch (_: Exception) {
        }
        contentResolver.unregisterContentObserver(smsObserver)
        contentResolver.unregisterContentObserver(photoObserver)
        stopService(Intent(this, ScreenMirrorService::class.java))
        stopRing()
        closeAllSinks()
        session?.wire?.close()
        try {
            server?.close()
        } catch (_: Exception) {
        }
        udp?.close()
        kick()
        work.shutdownNow()
        acceptPool.shutdownNow()
        xferPool.shutdownNow()
        out.shutdownNow()
        setConnected(false)
        super.onDestroy()
    }

    private fun closeAllSinks() {
        for (sink in incomingSinks.values) sink.finish(this, false)
        incomingSinks.clear()
    }

    // ------------------------------------------------------------ connecting

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            wifi = network
            bindUdp()
            kick()
        }

        override fun onLost(network: Network) {
            if (wifi == network) {
                wifi = null
                if (!Prefs.vpnMode(this@LinkService)) {
                    session?.wire?.close()
                }
            }
        }
    }

    private fun bindUdp() {
        try {
            val socket = udp ?: return
            if (!Prefs.vpnMode(this)) {
                wifi?.bindSocket(socket)
            }
        } catch (_: Exception) {
        }
    }

    fun kick() {
        wake()
        synchronized(dialLock) {
            dialNow = true
            dialLock.notifyAll()
        }
    }

    fun reconnectNow() {
        session?.wire?.close()
        kick()
    }

    private fun wake() {
        try {
            wakeLock?.acquire(8000)
        } catch (_: Exception) {
        }
    }

    private fun dialLoop() {
        var delay = 3000L
        while (running) {
            val pairing = Prefs.load(this)
            if (pairing != null && session == null && !handshaking && (wifi != null || Prefs.vpnMode(this))) {
                if (tryDial(pairing)) delay = 3000L
            }
            synchronized(dialLock) {
                if (!dialNow) {
                    try {
                        dialLock.wait(if (session != null) 60000L else delay)
                    } catch (_: InterruptedException) {
                    }
                }
                if (dialNow) delay = 3000L else if (session == null) delay = (delay * 2).coerceAtMost(30000L)
                dialNow = false
            }
        }
    }

    private fun tryDial(pairing: Pairing): Boolean {
        val vpn = Prefs.vpnMode(this)
        val targets = buildList {
            if (pairing.manualHost.isNotBlank()) add(pairing.manualHost)
            addAll(pairing.hosts)
            add("127.0.0.1") // ADB reverse USB fallback
        }.distinct()

        for (host in targets) {
            if (session != null || !running) return true
            val useWifiFactory = !vpn && host != "127.0.0.1" && host != pairing.manualHost
            val socket = try {
                if (useWifiFactory) wifi?.socketFactory?.createSocket() ?: Socket() else Socket()
            } catch (_: Exception) {
                Socket()
            }
            val wire = try {
                socket.connect(InetSocketAddress(host, pairing.port), if (host == "127.0.0.1") 600 else 2500)
                Wire.dial(socket, pairing.id, pairing.psk)
            } catch (_: Exception) {
                try {
                    socket.close()
                } catch (_: Exception) {
                }
                continue
            }
            Prefs.remember(this, pairing.id, host, pairing.port, null)
            handshaking = true
            acceptPool.execute { runSession(wire, "phone", pairing.id) }
            return true
        }
        return false
    }

    private fun listenLoop() {
        while (running) {
            var srv: ServerSocket? = null
            try {
                srv = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PORT))
                }
                server = srv
                while (running) {
                    val socket = srv.accept()
                    acceptPool.execute {
                        try {
                            var matchedId = ""
                            val wire = Wire.accept(socket) { id ->
                                val p = Prefs.findById(this, id)
                                if (p != null) {
                                    matchedId = p.id
                                    p.psk
                                } else null
                            }
                            runSession(wire, "pc", matchedId)
                        } catch (_: Exception) {
                            try {
                                socket.close()
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                try {
                    srv?.close()
                } catch (_: Exception) {
                }
                if (running) Thread.sleep(5000)
            }
        }
    }

    /** Authenticated UDP probe responder (HMAC-SHA256 verified against PSK). */
    private fun udpLoop() {
        val buf = ByteArray(2048)
        while (running) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(PORT))
                }
                udp = socket
                bindUdp()
                while (running) {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val msg = try {
                        JSONObject(String(packet.data, 0, packet.length, Charsets.UTF_8))
                    } catch (_: Exception) {
                        continue
                    }
                    if (msg.optInt("pol") != Wire.VERSION || msg.optString("q") != "where") continue
                    val pairId = msg.optString("id")
                    val pairing = Prefs.findById(this, pairId) ?: continue
                    val pcPort = msg.optInt("p", pairing.port)
                    val ts = msg.optLong("ts", 0L)
                    val nonceB64 = msg.optString("n")
                    val macB64 = msg.optString("mac")
                    if (nonceB64.isEmpty() || macB64.isEmpty()) continue

                    // Replay & clock skew check (10 min window)
                    val nowSec = System.currentTimeMillis() / 1000L
                    if (abs(nowSec - ts) > 600L) continue
                    val nonce = try { Base64.decode(nonceB64, Base64.DEFAULT) } catch (_: Exception) { continue }
                    val gotMac = try { Base64.decode(macB64, Base64.DEFAULT) } catch (_: Exception) { continue }
                    if (nonce.size != 16 || gotMac.size != 16) continue
                    val expectedMac = Wire.udpWhereMac(pairing.psk, pairId, pcPort, ts, nonce)
                    if (!MessageDigest.isEqual(expectedMac, gotMac)) continue

                    synchronized(seenUdpNonces) {
                        if (!seenUdpNonces.add(nonceB64)) continue
                        if (seenUdpNonces.size > 128) seenUdpNonces.iterator().let { it.next(); it.remove() }
                    }

                    // Authenticated probe from our real paired PC!
                    val current = session
                    if (current != null && current.pairId == pairId) {
                        if (SystemClock.elapsedRealtime() - current.since < 5000) continue
                        current.wire.close()
                    }
                    val host = packet.address.hostAddress ?: continue
                    Prefs.remember(this, pairId, host, pcPort, null)
                    val replyMac = Base64.encodeToString(
                        Wire.udpHereMac(pairing.psk, pairId, PORT, nonce),
                        Base64.NO_WRAP,
                    )
                    val reply = JSONObject()
                        .put("pol", Wire.VERSION)
                        .put("a", "here")
                        .put("id", pairId)
                        .put("p", PORT)
                        .put("n", nonceB64)
                        .put("mac", replyMac)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                    socket.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
                    kick()
                }
            } catch (_: Exception) {
                try {
                    socket?.close()
                } catch (_: Exception) {
                }
                if (running) Thread.sleep(5000)
            }
        }
    }

    // --------------------------------------------------------------- session

    private fun runSession(wire: Wire, dialedBy: String, pairId: String) {
        val mine = Session(wire, dialedBy, pairId)
        try {
            wire.send(hello("hello"))
            val reply = wire.recv()
            if (reply.optString("t") != "hello") return
            synchronized(sessionLock) {
                session?.wire?.close()
                session = mine
            }
            Prefs.select(this, pairId)
            Prefs.remember(this, pairId, wire.peerAddress, Prefs.findById(this, pairId)?.port ?: 47821, reply.optString("name"))
            if (dialedBy == "phone") handshaking = false
            connectedPeerIp = wire.peerAddress
            connectedTransport = if (wire.peerAddress == "127.0.0.1") "USB" else "Wi-Fi"
            setConnected(true)
            flushPending()
            NotifListener.instance?.let { nl ->
                if (!Prefs.privacyMode(this)) {
                    send(JSONObject().put("t", "notifs").put("items", nl.snapshot()))
                }
                nl.pushMediaState()
            }
            wire.setReadTimeout(120_000)
            while (running) {
                when (val frame = wire.recvFrame()) {
                    is Wire.Frame.Json -> {
                        wake()
                        handle(frame.obj)
                    }
                    is Wire.Frame.Bin -> {
                        wake()
                        handleBin(frame.xferId, frame.data)
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            if (dialedBy == "phone") handshaking = false
            wire.close()
            closeAllSinks()
            val wasCurrent = synchronized(sessionLock) {
                if (session === mine) {
                    session = null
                    true
                } else false
            }
            if (wasCurrent) {
                stopRing()
                stopService(Intent(this, ScreenMirrorService::class.java))
                connectedPeerIp = ""
                connectedTransport = ""
                setConnected(false)
                kick()
            }
        }
    }

    private fun send(msg: JSONObject): Boolean {
        val s = session ?: return false
        return try {
            out.execute {
                try {
                    s.wire.send(msg)
                } catch (_: Exception) {
                    s.wire.close()
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun sendBinSync(s: Session, xferId: Int, data: ByteArray, len: Int): Boolean {
        return try {
            out.submit {
                s.wire.sendBin(xferId, data, len)
            }.get()
            true
        } catch (_: Exception) {
            s.wire.close()
            false
        }
    }

    private fun flushPending() {
        val now = System.currentTimeMillis()
        val items = synchronized(pending) { ArrayList(pending).also { pending.clear() } }
        for ((time, msg) in items) if (now - time < 120_000) send(msg)
    }

    // -------------------------------------------------------- file transfers

    private fun handleBin(xferId: Int, data: ByteArray) {
        val sink = incomingSinks[xferId] ?: return
        try {
            sink.output.write(data)
            sink.sha.update(data)
        } catch (_: Exception) {
            incomingSinks.remove(xferId)?.finish(this, false)
        }
    }

    private fun handleFileOffer(m: JSONObject) {
        val xferId = m.optInt("xfer", 0)
        val name = m.optString("name", "file")
        val mime = m.optString("mime", "application/octet-stream")
        val purpose = m.optString("purpose", "file")
        if (xferId <= 0) return
        val sink = MediaStoreBridge.openDownloadSink(this, name, mime, purpose) ?: return
        incomingSinks[xferId] = sink
    }

    private fun handleFileDone(m: JSONObject) {
        val xferId = m.optInt("xfer", 0)
        val expected = m.optString("sha256", "")
        val sink = incomingSinks.remove(xferId) ?: return
        val actual = MediaStoreBridge.shaHex(sink.sha)
        val ok = expected.isEmpty() || actual.equals(expected, ignoreCase = true)
        sink.finish(this, ok)
        send(JSONObject().put("t", "file_ack").put("xfer", xferId).put("ok", ok))
        if (ok) {
            notifyFileSaved(sink.name, sink.uri, sink.mime, sink.purpose)
        }
    }

    private fun notifyFileSaved(name: String, uri: Uri?, mime: String, purpose: String = "file") {
        try {
            val nm = getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_FILES) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_FILES, getString(R.string.channel_files), NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val title = getString(if (purpose == "clip_image") R.string.clip_img_saved_title else R.string.file_saved_title)
            val builder = Notification.Builder(this, CHANNEL_FILES)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(name)
                .setAutoCancel(true)
            if (uri != null) {
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val pi = PendingIntent.getActivity(
                    this, name.hashCode(), viewIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                builder.setContentIntent(pi)
                if (mime.startsWith("image/")) {
                    val shareIntent = Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = mime
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        },
                        title,
                    )
                    val sharePi = PendingIntent.getActivity(
                        this, name.hashCode() + 7, shareIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    builder.addAction(Notification.Action.Builder(null, getString(R.string.share_short), sharePi).build())
                }
            }
            nm.notify(2000 + (name.hashCode() and 0x3FF), builder.build())
        } catch (_: Exception) {
        }
    }

    /** Sends one live JPEG screen frame over Wire v2 binary stream (XFER_SCREEN = 1). */
    fun sendScreenFrame(jpeg: ByteArray): Boolean {
        val s = session ?: return false
        return sendBinSync(s, ScreenMirrorService.XFER_SCREEN, jpeg, jpeg.size)
    }

    /** Streams a content URI (from Share sheet, file picker, or MediaStore photo) to the PC. */
    fun sendUri(uri: Uri, purpose: String = "file", customXferId: Int? = null): Int {
        val s = session ?: return -1
        val xferId = customXferId ?: nextXferId.incrementAndGet()
        xferPool.execute {
            try {
                val (name, size, mime) = MediaStoreBridge.queryMeta(this, uri)
                send(
                    JSONObject()
                        .put("t", "file_offer")
                        .put("xfer", xferId)
                        .put("name", name)
                        .put("size", size)
                        .put("mime", mime)
                        .put("purpose", purpose)
                )
                val sha = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(MediaStoreBridge.CHUNK_SIZE)
                contentResolver.openInputStream(uri)?.use { ins ->
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        sha.update(buf, 0, n)
                        if (!sendBinSync(s, xferId, buf, n)) return@execute
                    }
                }
                send(
                    JSONObject()
                        .put("t", "file_done")
                        .put("xfer", xferId)
                        .put("sha256", MediaStoreBridge.shaHex(sha))
                )
            } catch (_: Exception) {
            }
        }
        return xferId
    }

    // ------------------------------------------------------------- RPC handle

    private fun handle(m: JSONObject) {
        val rid = m.optLong("rid", -1)
        when (m.optString("t")) {
            "ping" -> send(JSONObject().put("t", "pong"))
            "get_threads" -> background(rid) {
                SmsStore.threads(this, m.optInt("limit", 40), m.optLong("before")).put("t", "threads")
            }
            "get_messages" -> background(rid) {
                SmsStore.messages(this, m.optLong("tid"), m.optInt("limit", 60), m.optLong("before")).put("t", "messages")
            }
            "get_bank_sms" -> background(rid) {
                SmsStore.recentIncoming(this, m.optInt("limit", 400)).put("t", "bank_sms")
            }
            "search_sms" -> background(rid) {
                SmsStore.search(this, m.optString("q"), m.optInt("limit", 50)).put("t", "search_sms_result")
            }
            "get_contacts" -> background(rid) {
                SmsStore.contacts(this, m.optString("q"), m.optInt("limit", 40)).put("t", "contacts")
            }
            "get_calls" -> background(rid) {
                SmsStore.calls(this, m.optInt("limit", 40)).put("t", "calls")
            }
            "dial" -> {
                val ok = openDialer(m.optString("number"))
                send(JSONObject().put("t", "dial_result").put("rid", rid).put("ok", ok))
            }
            "send_sms" -> try {
                SmsStore.send(this, m.getString("address"), m.getString("body"), m.optInt("sub", -1), rid)
            } catch (e: Exception) {
                send(JSONObject().put("t", "sms_result").put("rid", rid).put("ok", false).put("err", e.javaClass.simpleName))
            }
            "notif_dismiss" -> NotifListener.instance?.dismiss(m.optString("key"))
            "notif_dismiss_all" -> NotifListener.instance?.dismissAll()
            "notif_reply" -> {
                val ok = NotifListener.instance?.reply(m.optString("key"), m.optString("text")) ?: false
                send(JSONObject().put("t", "notif_reply_result").put("rid", rid).put("ok", ok))
            }
            "notif_action" -> {
                val ok = NotifListener.instance?.invokeAction(m.optString("key"), m.optInt("index", -1)) ?: false
                send(JSONObject().put("t", "notif_action_result").put("rid", rid).put("ok", ok))
            }
            "media_cmd" -> handleMediaCmd(m.optString("cmd"))
            "clip" -> handleIncomingClip(m.optString("text"))
            "open_url" -> openUrl(m.optString("url"))
            "get_photos" -> background(rid) {
                MediaStoreBridge.photos(this, m.optInt("limit", 36), m.optInt("offset", 0)).put("t", "photos")
            }
            "get_photo_thumb" -> background(rid) {
                val id = m.optLong("id")
                val jpg = MediaStoreBridge.thumbnail(this, id)
                JSONObject().put("t", "photo_thumb").put("id", id).put("jpg", jpg ?: "")
            }
            "get_photo_full" -> {
                val id = m.optLong("id")
                val purpose = m.optString("purpose", "photo_save")
                val xferId = if (MediaStoreBridge.hasPhotoPermission(this)) {
                    sendUri(MediaStoreBridge.photoUri(id), purpose)
                } else -1
                send(JSONObject().put("t", "photo_full_started").put("rid", rid).put("ok", xferId > 0).put("xfer", xferId))
            }
            "file_offer" -> handleFileOffer(m)
            "file_done" -> handleFileDone(m)
            "capture_photo" -> {
                val mode = m.optString("mode", "clipboard")
                val ok = launchRemoteActivity(
                    Intent(this, CameraCaptureActivity::class.java).putExtra(CameraCaptureActivity.EXTRA_MODE, mode)
                )
                send(JSONObject().put("t", "capture_started").put("rid", rid).put("ok", ok))
            }
            "screen_start" -> {
                val ok = launchRemoteActivity(Intent(this, ScreenCaptureActivity::class.java))
                send(JSONObject().put("t", "screen_started").put("rid", rid).put("ok", ok))
            }
            "screen_stop" -> {
                main.post { stopService(Intent(this, ScreenMirrorService::class.java)) }
            }
            "ctrl_tap" -> {
                RemoteControlService.instance?.tap(
                    m.optDouble("x", 0.5).toFloat(),
                    m.optDouble("y", 0.5).toFloat(),
                    m.optLong("ms", 45L),
                )
            }
            "ctrl_swipe" -> {
                RemoteControlService.instance?.swipe(
                    m.optDouble("x1", 0.5).toFloat(),
                    m.optDouble("y1", 0.5).toFloat(),
                    m.optDouble("x2", 0.5).toFloat(),
                    m.optDouble("y2", 0.5).toFloat(),
                    m.optLong("ms", 220L),
                )
            }
            "ctrl_nav" -> {
                RemoteControlService.instance?.globalAction(m.optString("action", ""))
            }
            "ctrl_text" -> {
                RemoteControlService.instance?.inputText(m.optString("text", ""))
            }
            "ctrl_key" -> {
                RemoteControlService.instance?.inputKey(m.optString("key", ""))
            }
            "open_accessibility" -> {
                val ok = launchRemoteActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                send(JSONObject().put("t", "a11y_opened").put("rid", rid).put("ok", ok))
            }
            "set_ringer" -> {
                val res = setRingerMode(m.optString("mode", "normal"))
                send(res.put("t", "ringer_result").put("rid", rid))
                sendStatus()
            }
            "set_volume" -> {
                setStreamVolume(m.optString("stream", "media"), m.optInt("value", 5))
                sendStatus()
            }
            "set_phone_opt" -> {
                if (m.optString("key") == "auto_sync_photos") {
                    val on = m.optBoolean("val", false)
                    Prefs.setAutoSyncPhotos(this, on)
                    if (on) {
                        lastSyncedPhotoId = MediaStoreBridge.latestPhotoId(this)
                        watchPhotos()
                    }
                    main.post { notifyUi() }
                    sendStatus()
                }
            }
            "scratchpad" -> {
                Prefs.setScratchpad(this, m.optString("text", ""))
                main.post { notifyUi() }
            }
            "get_icon" -> work.execute { sendIcon(m.optString("pkg")) }
            "call_reject" -> rejectCall()
            "ring" -> main.post { if (m.optBoolean("on", true)) startRing() else stopRing() }
            "unpair" -> {
                val id = session?.pairId
                if (id != null) Prefs.remove(this, id) else Prefs.clear(this)
                main.post {
                    notifyUi()
                    if (Prefs.loadAll(this).isEmpty()) stopSelf() else reconnectNow()
                }
            }
        }
    }

    private fun background(rid: Long, block: () -> JSONObject) {
        work.execute {
            val reply = try {
                block()
            } catch (e: SecurityException) {
                JSONObject().put("t", "error").put("error", "permission")
            } catch (e: Exception) {
                JSONObject().put("t", "error").put("error", e.javaClass.simpleName)
            }
            send(reply.put("rid", rid))
        }
    }

    private fun handleMediaCmd(cmd: String) {
        when (cmd) {
            "vol_up" -> try {
                getSystemService(AudioManager::class.java)
                    .adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            } catch (_: Exception) {
            }
            "vol_down" -> try {
                getSystemService(AudioManager::class.java)
                    .adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            } catch (_: Exception) {
            }
            else -> NotifListener.instance?.mediaCmd(cmd)
        }
    }

    private fun handleIncomingClip(text: String) {
        if (text.isEmpty()) return
        main.post {
            try {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Pol", text))
                Toast.makeText(this, R.string.clip_received, Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
            }
        }
    }

    private fun openUrl(url: String) {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return
        main.post {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    private fun openDialer(number: String): Boolean {
        val clean = number.trim()
        if (clean.isEmpty()) return false
        return try {
            main.post {
                try {
                    startActivity(
                        Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(clean)))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                } catch (_: Exception) {
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun launchRemoteActivity(intent: Intent): Boolean {
        return try {
            main.post {
                try {
                    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: Exception) {
                }
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun setRingerMode(mode: String): JSONObject {
        val am = getSystemService(AudioManager::class.java)
        return try {
            val target = when (mode) {
                "silent" -> AudioManager.RINGER_MODE_SILENT
                "vibrate" -> AudioManager.RINGER_MODE_VIBRATE
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            am.ringerMode = target
            JSONObject().put("ok", true)
        } catch (_: SecurityException) {
            // Android requires Do Not Disturb access for full silent; gracefully fall back to vibrate
            try {
                if (mode == "silent") am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
            } catch (_: Exception) {
            }
            JSONObject().put("ok", false).put("err", "dnd")
        } catch (_: Exception) {
            JSONObject().put("ok", false)
        }
    }

    private fun setStreamVolume(stream: String, value: Int) {
        try {
            val am = getSystemService(AudioManager::class.java)
            val s = if (stream == "ring") AudioManager.STREAM_RING else AudioManager.STREAM_MUSIC
            val max = am.getStreamMaxVolume(s)
            am.setStreamVolume(s, value.coerceIn(0, max), 0)
        } catch (_: Exception) {
        }
    }

    // ----------------------------------------------------------- phone status

    private fun hello(type: String): JSONObject {
        val name = Settings.Global.getString(contentResolver, "device_name")?.takeIf { it.isNotBlank() } ?: Build.MODEL
        val perms = JSONObject()
            .put(
                "sms",
                SmsStore.has(this, Manifest.permission.READ_SMS) &&
                    SmsStore.has(this, Manifest.permission.RECEIVE_SMS) &&
                    SmsStore.has(this, Manifest.permission.SEND_SMS),
            )
            .put("contacts", SmsStore.has(this, Manifest.permission.READ_CONTACTS))
            .put("calls", SmsStore.has(this, Manifest.permission.READ_PHONE_STATE) && SmsStore.has(this, Manifest.permission.READ_CALL_LOG))
            .put("notif", NotifListener.enabled(this))
            .put("photos", MediaStoreBridge.hasPhotoPermission(this))
            .put("control", RemoteControlService.isEnabled())
        val battery = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        readBattery(battery)
        val am = getSystemService(AudioManager::class.java)
        val ringer = try {
            when (am.ringerMode) {
                AudioManager.RINGER_MODE_SILENT -> "silent"
                AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
                else -> "normal"
            }
        } catch (_: Exception) {
            "normal"
        }
        val volMedia = try { am.getStreamVolume(AudioManager.STREAM_MUSIC) } catch (_: Exception) { 0 }
        val volMediaMax = try { am.getStreamMaxVolume(AudioManager.STREAM_MUSIC) } catch (_: Exception) { 15 }
        val volRing = try { am.getStreamVolume(AudioManager.STREAM_RING) } catch (_: Exception) { 0 }
        val volRingMax = try { am.getStreamMaxVolume(AudioManager.STREAM_RING) } catch (_: Exception) { 7 }

        val caps = JSONArray(
            listOf(
                "clipboard", "clip_image", "files", "photos", "auto_sync_photos",
                "camera", "mirror", "remote_control", "bank_sms", "controls", "scratchpad",
                "contacts", "search_sms", "calls_log", "media", "notif_img", "notif_actions", "binary",
            )
        )
        return JSONObject()
            .put("t", type)
            .put("ver", BuildInfo.version(this))
            .put("caps", caps)
            .put("name", name)
            .put("model", Build.MODEL)
            .put("release", Build.VERSION.RELEASE)
            .put("sdk", Build.VERSION.SDK_INT)
            .put("battery", lastBattery)
            .put("charging", lastCharging)
            .put("ringer", ringer)
            .put("vol_media", volMedia)
            .put("vol_media_max", volMediaMax)
            .put("vol_ring", volRing)
            .put("vol_ring_max", volRingMax)
            .put("auto_sync_photos", Prefs.autoSyncPhotos(this))
            .put("privacy", Prefs.privacyMode(this))
            .put("sims", SmsStore.sims(this))
            .put("default_sim", SmsStore.defaultSim())
            .put("perms", perms)
    }

    fun sendStatus() {
        watchSms()
        watchPhotos()
        if (session != null) work.execute { send(hello("status")) }
    }

    private fun readBattery(intent: Intent?): Boolean {
        intent ?: return false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val changed = percent != lastBattery || charging != lastCharging
        lastBattery = percent
        lastCharging = charging
        return changed
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (readBattery(intent) && session != null) {
                send(JSONObject().put("t", "status").put("battery", lastBattery).put("charging", lastCharging))
            }
        }
    }

    private val ringerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (session != null) sendStatus()
        }
    }

    @Volatile private var watchingPhotos = false
    @Volatile private var lastSyncedPhotoId = 0L

    private fun watchPhotos() {
        if (watchingPhotos || !MediaStoreBridge.hasPhotoPermission(this)) return
        try {
            lastSyncedPhotoId = MediaStoreBridge.latestPhotoId(this)
            contentResolver.registerContentObserver(
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                photoObserver,
            )
            watchingPhotos = true
        } catch (_: Exception) {
        }
    }

    private val syncNewPhotos = Runnable {
        if (session == null || !Prefs.autoSyncPhotos(this) || Prefs.privacyMode(this)) return@Runnable
        work.execute {
            val fresh = MediaStoreBridge.newPhotosSince(this, lastSyncedPhotoId)
            for ((id, uri) in fresh) {
                if (id > lastSyncedPhotoId) lastSyncedPhotoId = id
                sendUri(uri, "photo_sync")
            }
        }
    }

    private val photoObserver = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (session == null || !Prefs.autoSyncPhotos(this@LinkService)) return
            main.removeCallbacks(syncNewPhotos)
            main.postDelayed(syncNewPhotos, 1800)
        }
    }

    @Volatile private var watchingSms = false

    private fun watchSms() {
        if (watchingSms) return
        try {
            contentResolver.registerContentObserver(Uri.parse("content://sms"), true, smsObserver)
            watchingSms = true
        } catch (_: Exception) {
        }
    }

    private val smsChanged = Runnable {
        if (!Prefs.privacyMode(this)) send(JSONObject().put("t", "sms_changed"))
    }

    private val smsObserver = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (session == null) return
            main.removeCallbacks(smsChanged)
            main.postDelayed(smsChanged, 700)
        }
    }

    // ---------------------------------------------------------------- extras

    private fun sendIcon(pkg: String) {
        var bitmap: Bitmap? = null
        try {
            val drawable = packageManager.getApplicationIcon(pkg)
            bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, 96, 96)
            drawable.draw(Canvas(bitmap))
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            send(JSONObject().put("t", "icon").put("pkg", pkg).put("png", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)))
        } catch (_: Exception) {
        } finally {
            bitmap?.recycle()
        }
    }

    @Suppress("DEPRECATION")
    private fun rejectCall() {
        try {
            if (Build.VERSION.SDK_INT >= 28 && SmsStore.has(this, Manifest.permission.ANSWER_PHONE_CALLS)) {
                getSystemService(TelecomManager::class.java).endCall()
            }
        } catch (_: Exception) {
        }
    }

    private fun startRing() {
        stopRing()
        try {
            val audio = getSystemService(AudioManager::class.java)
            savedAlarmVol = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                if (Build.VERSION.SDK_INT >= 28) isLooping = true
                play()
            }
            send(JSONObject().put("t", "ring_state").put("on", true))
            main.postDelayed(stopRingLater, 30_000)
        } catch (_: Exception) {
        }
    }

    private val stopRingLater = Runnable { stopRing() }

    fun stopRing() {
        main.removeCallbacks(stopRingLater)
        val wasRinging = ringtone != null
        try {
            ringtone?.stop()
        } catch (_: Exception) {
        }
        ringtone = null
        if (savedAlarmVol >= 0) {
            try {
                getSystemService(AudioManager::class.java)
                    .setStreamVolume(AudioManager.STREAM_ALARM, savedAlarmVol, 0)
            } catch (_: Exception) {
            }
            savedAlarmVol = -1
        }
        if (wasRinging) send(JSONObject().put("t", "ring_state").put("on", false))
    }

    // ---------------------------------------------------- status notification

    private fun setConnected(value: Boolean) {
        connected = value
        if (running) main.post { showStatus() }
        notifyUi()
    }

    private fun showStatus() {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.channel_status), NotificationManager.IMPORTANCE_MIN)
                    .apply { setShowBadge(false) }
            )
        }
        val pc = Prefs.load(this)?.pcName?.ifBlank { null } ?: getString(R.string.your_computer)
        val text = getString(if (connected) R.string.status_connected else R.string.status_searching, pc)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val sendClip = PendingIntent.getActivity(
            this, 10, Intent(this, ClipSendActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setShowWhen(false)
        if (connected) {
            builder.addAction(
                Notification.Action.Builder(null, getString(R.string.action_send_clip), sendClip).build()
            )
        }
        val notification = builder.build()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(1, notification)
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val PORT = 47822
        private const val CHANNEL = "status"
        private const val CHANNEL_FILES = "files"
        private val pending = ArrayList<Pair<Long, JSONObject>>()

        @Volatile var instance: LinkService? = null
        @Volatile var connected = false
        @Volatile var connectedPeerIp = ""
        @Volatile var connectedTransport = ""

        @Volatile var onChange: (() -> Unit)? = null

        private fun notifyUi() {
            onChange?.invoke()
        }

        fun notifyStateChanged() {
            instance?.sendStatus()
            notifyUi()
        }

        fun start(ctx: Context) {
            if (Prefs.loadAll(ctx).isEmpty()) return
            try {
                ctx.startForegroundService(Intent(ctx, LinkService::class.java))
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LinkService::class.java))
        }

        fun post(ctx: Context, msg: JSONObject) {
            val service = instance
            if (service != null && service.send(msg)) return
            if (Prefs.loadAll(ctx).isEmpty()) return
            synchronized(pending) {
                if (pending.size >= 50) pending.removeAt(0)
                pending.add(System.currentTimeMillis() to msg)
            }
            if (service != null) service.kick() else start(ctx.applicationContext)
        }

        fun postIfConnected(msg: JSONObject) {
            instance?.send(msg)
        }

        fun listenerComponent(ctx: Context) = ComponentName(ctx, NotifListener::class.java)
    }
}
