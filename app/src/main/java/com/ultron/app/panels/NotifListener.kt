package com.ultron.app.panels

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * M7: reads notifications ONLY after you allow "Notification access" in Android settings.
 * Kept in memory only (never written to storage, never sent to Cloud AI). Banking apps and OTPs are hidden.
 */
class NotifListener : NotificationListenerService() {
    override fun onListenerConnected() {
        connected.value = true
        try { activeNotifications?.forEach { add(it) } } catch (_: Exception) {}
    }

    override fun onListenerDisconnected() { connected.value = false }

    override fun onNotificationPosted(sbn: StatusBarNotification) = add(sbn)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        items.value = items.value.filterNot { it.key == sbn.key }
    }

    private fun add(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }
        val e = n.extras
        val item = PanelRules.sanitize(
            NotifItem(
                sbn.key, sbn.packageName, app,
                e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                (e.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: e.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty(),
                sbn.postTime,
            ),
        ) ?: return
        items.value = PanelRules.merge(items.value, item)
    }

    companion object {
        val items = MutableStateFlow<List<NotifItem>>(emptyList())
        val connected = MutableStateFlow(false)
    }
}
