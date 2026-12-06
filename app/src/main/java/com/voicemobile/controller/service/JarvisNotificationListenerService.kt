package com.voicemobile.controller.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.voicemobile.controller.domain.parser.JarvisNotificationItem
import com.voicemobile.controller.domain.parser.NotificationSummarizer

/**
 * Privacy-respecting Android NotificationListenerService for JARVIS.
 * Reads notification summaries only when explicitly permitted in System Settings,
 * masks sensitive/OTP messages, and ignores JARVIS's own ongoing listening notification.
 */
class JarvisNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationBridge.attach(this)
        refreshSnapshot()
    }

    override fun onListenerDisconnected() {
        NotificationBridge.detach(this)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        toItemOrNull(sbn)?.let { NotificationBridge.addOrUpdate(it) }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        NotificationBridge.removeByKey(sbn.key)
    }

    private fun refreshSnapshot() {
        try {
            val active = activeNotifications ?: return
            val items = active.mapNotNull { toItemOrNull(it) }
            NotificationBridge.updateAll(items)
        } catch (_: Exception) {
        }
    }

    private fun toItemOrNull(sbn: StatusBarNotification): JarvisNotificationItem? {
        if (sbn.packageName == packageName) return null
        val notification = sbn.notification ?: return null
        // Ignore ongoing foreground service status notifications (music players, downloaders, etc.)
        if ((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0) return null

        val extras = notification.extras
        val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString()?.trim().orEmpty()

        if (title.isEmpty() && text.isEmpty()) return null

        val isSecretVisibility = notification.visibility == Notification.VISIBILITY_SECRET
        val isSensitive = NotificationSummarizer.isSensitiveContent(title, text, isSecretVisibility)
        val appLabel = resolveAppLabel(sbn.packageName)

        return JarvisNotificationItem(
            key = sbn.key,
            packageName = sbn.packageName,
            appLabel = appLabel,
            title = if (isSensitive) "Protected" else title,
            text = if (isSensitive) "" else text,
            postTimeMillis = sbn.postTime,
            isSensitive = isSensitive
        )
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: Exception) {
            pkg.substringAfterLast('.')
        }
    }
}
