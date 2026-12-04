package com.ultron.app.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import java.io.File

/**
 * M10 optional launcher mode. The HOME entry (activity-alias ".HomeAlias") is DISABLED by default.
 * Turning it on only makes ULTRON *available* as a Home app; YOU choose it in Android's Default-apps screen.
 * To go back: turn launcher mode off in ULTRON, or Android Settings → Apps → Default apps → Home app.
 */
class LauncherMode(private val ctx: Context) {
    private val alias = ComponentName(ctx, "com.ultron.app.HomeAlias")

    fun available(): Boolean = ctx.packageManager.getComponentEnabledSetting(alias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun setAvailable(on: Boolean) {
        ctx.packageManager.setComponentEnabledSetting(
            alias,
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
    }

    /** True if Android currently uses ULTRON as the Home app. */
    fun isDefaultHome(): Boolean =
        ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == ctx.packageName

    fun openHomeSettings(): Boolean = open(Intent(Settings.ACTION_HOME_SETTINGS), Intent(Settings.ACTION_SETTINGS))

    fun batteryUnrestricted(): Boolean = ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)

    /** Android's battery-optimization list (no special permission needed). ColorOS also has per-app battery settings in App info. */
    fun openBatterySettings(): Boolean = open(
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)),
    )

    fun openApp(pkg: String): Boolean = ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { open(it) } ?: false

    private fun open(vararg intents: Intent): Boolean {
        for (i in intents) try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Exception) {}
        return false
    }
}

/** Local crash log (this phone only) so problems can be reported. Holds only the last crash. */
object CrashLog {
    private fun file(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(app, previous))
    }

    private class Handler(val ctx: Context, val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            try {
                val text = "${java.util.Date()}\n${e.javaClass.name}: ${e.message?.take(200)}\n" +
                    e.stackTrace.take(25).joinToString("\n") { "  at $it" }
                file(ctx).writeText(text.take(4000))
            } catch (_: Throwable) {}
            previous?.uncaughtException(t, e)
        }
    }

    fun read(ctx: Context): String? = file(ctx).takeIf { it.exists() }?.readText()
    fun clear(ctx: Context) { file(ctx).delete() }
}
