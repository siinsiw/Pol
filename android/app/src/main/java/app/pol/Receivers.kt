package app.pol

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.telephony.TelephonyManager
import org.json.JSONObject

/** A text message arrived: pass it to the PC straight from the broadcast, before any app stores it. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (Prefs.privacyMode(ctx)) return
        val parts = try {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        } catch (_: Exception) {
            null
        }
        if (parts.isNullOrEmpty()) return
        val address = parts[0].displayOriginatingAddress ?: ""
        val body = parts.joinToString("") { it.displayMessageBody ?: "" }
        val sub = intent.getIntExtra("android.telephony.extra.SUBSCRIPTION_INDEX", intent.getIntExtra("subscription", -1))
        LinkService.post(
            ctx,
            JSONObject()
                .put("t", "sms_new")
                .put("address", address)
                .put("name", SmsStore.contactName(ctx, address) ?: "")
                .put("body", body)
                .put("date", System.currentTimeMillis())
                .put("sub", sub),
        )
    }
}

/**
 * Incoming calls. With call-log access Android sends the ringing broadcast twice,
 * once with the number and once without, in no fixed order.
 */
class CallReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (Prefs.privacyMode(ctx)) return
        val app = ctx.applicationContext
        when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                if (!number.isNullOrBlank()) {
                    handler.removeCallbacksAndMessages(null)
                    announce(app, number)
                } else if (!announced) {
                    handler.postDelayed({ if (ringing && !announced) announce(app, "") }, 600)
                }
                ringing = true
                // Safety reset in case an IDLE broadcast is ever missed
                handler.postDelayed({
                    if (ringing) ended(app, "idle")
                }, 90_000)
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> ended(app, "offhook")
            TelephonyManager.EXTRA_STATE_IDLE -> ended(app, "idle")
        }
    }

    private fun announce(ctx: Context, number: String) {
        if (announced && number.isEmpty()) return
        announced = true
        LinkService.post(
            ctx,
            JSONObject().put("t", "call").put("state", "ringing").put("number", number)
                .put("name", if (number.isEmpty()) "" else SmsStore.contactName(ctx, number) ?: ""),
        )
    }

    private fun ended(ctx: Context, state: String) {
        handler.removeCallbacksAndMessages(null)
        val wasRinging = ringing
        ringing = false
        announced = false
        if (wasRinging) LinkService.postIfConnected(JSONObject().put("t", "call").put("state", state))
    }

    companion object {
        private val handler = Handler(Looper.getMainLooper())
        private var ringing = false
        private var announced = false
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        LinkService.start(ctx)
    }
}
