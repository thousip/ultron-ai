package com.ultron.app.panels

import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import java.text.DateFormat
import java.util.Date

/** Reads real data for the panels with normal Android APIs. Special access is granted by YOU in Android settings. */
class PanelSource(private val ctx: Context) {

    fun notificationAccess(): Boolean = NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName)

    fun usageAccess(): Boolean {
        val ops = ctx.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** (label, package) of apps you used in the last 24 h, newest first. */
    fun recentApps(): List<Pair<String, String>> {
        if (!usageAccess()) return emptyList()
        val now = System.currentTimeMillis()
        val usm = ctx.getSystemService(UsageStatsManager::class.java)
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24 * 3600_000L, now) ?: return emptyList()
        val pm = ctx.packageManager
        val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        val pkgs = PanelRules.recentApps(
            stats.map { Triple(it.packageName, it.lastTimeUsed, it.totalTimeInForeground) },
            setOfNotNull(ctx.packageName, home, "android"),
        )
        return pkgs.mapNotNull { p ->
            if (pm.getLaunchIntentForPackage(p) == null) null
            else try { pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString() to p } catch (_: Exception) { null }
        }
    }

    /** The phone's real next alarm (from any Clock app), or null. */
    fun nextAlarm(): String? = ctx.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime?.let {
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))
    }

    fun openNotificationAccess() = open(
        if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(ctx, NotifListener::class.java).flattenToString())
        else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
    )

    fun openAccessibility() = open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))

    fun openUsageAccess() = open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), Intent(Settings.ACTION_SETTINGS))

    /** App info page: where Android 13+ shows "Allow restricted settings" for apps installed from an APK. */
    fun openAppInfo() = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName)), Intent(Settings.ACTION_SETTINGS))

    fun openNotification(pkg: String): Boolean = ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { open(it) } ?: false

    private fun open(vararg intents: Intent): Boolean {
        for (i in intents) {
            try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Exception) {}
        }
        return false
    }
}
