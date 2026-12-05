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
        instance = this
        // Notifications already there are listed, not announced.
        try { activeNotifications?.forEach { add(it, announce = false) } } catch (_: Exception) {}
    }

    override fun onListenerDisconnected() { connected.value = false; if (instance === this) instance = null }

    override fun onNotificationPosted(sbn: StatusBarNotification) = add(sbn, announce = true)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        items.value = items.value.filterNot { it.key == sbn.key }
        synchronized(replies) { replies.remove(sbn.key) }
    }

    override fun onDestroy() { if (instance === this) instance = null; super.onDestroy() }

    private fun add(sbn: StatusBarNotification, announce: Boolean) {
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
        val isNew = items.value.none { it.key == item.key && it.text == item.text && it.title == item.title }
        items.value = PanelRules.merge(items.value, item)
        // The app's own "Reply" button (RemoteInput), kept in memory so "reply to Ravi saying …" can use it after you confirm.
        replyAction(n)?.let { a -> synchronized(replies) { replies[sbn.key] = a } }
        if (announce && isNew) com.ultron.app.notify.Announcer.onPosted(this, item)
    }

    private fun replyAction(n: Notification): Notification.Action? =
        n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true && a.actionIntent != null }

    /** Sends [text] through the notification's reply box. False if that notification has no reply box (or it's gone). */
    fun reply(key: String, text: String): Boolean {
        val a = synchronized(replies) { replies[key] } ?: return false
        val inputs = a.remoteInputs ?: return false
        val intent = android.content.Intent()
        val bundle = android.os.Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, text) } }
        android.app.RemoteInput.addResultsToIntent(inputs, intent, bundle)
        return try {
            a.actionIntent.send(this, 0, intent)
            true
        } catch (_: Exception) { false }
    }

    companion object {
        val items = MutableStateFlow<List<NotifItem>>(emptyList())
        val connected = MutableStateFlow(false)
        @Volatile var instance: NotifListener? = null
        private val replies = HashMap<String, Notification.Action>()
        fun canReply(key: String) = synchronized(replies) { replies.containsKey(key) }
    }
}
