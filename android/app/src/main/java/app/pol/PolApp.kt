package app.pol

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Keeps the reason of the last crash, so the main screen can show it and it can be reported. */
class PolApp : Application() {

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }
                val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                crashFile(this).writeText(
                    "Pol ${BuildInfo.version(this)} · Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) · " +
                        "${Build.MANUFACTURER} ${Build.MODEL}\n$time · thread ${thread.name}\n\n$trace"
                )
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    companion object {
        private fun crashFile(ctx: Context) = File(ctx.filesDir, "last-crash.txt")

        fun lastCrash(ctx: Context): String? = try {
            crashFile(ctx).takeIf { it.exists() }?.readText()?.take(20000)
        } catch (_: Exception) {
            null
        }

        fun forgetCrash(ctx: Context) {
            try {
                crashFile(ctx).delete()
            } catch (_: Exception) {
            }
        }
    }
}

object BuildInfo {
    fun version(ctx: Context): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }
}
