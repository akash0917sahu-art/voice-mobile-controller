package com.voicemobile.controller.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import com.voicemobile.controller.domain.parser.JarvisNotificationItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * In-memory privacy-safe bridge holding recent active notifications while
 * Notification Access is granted by the user. Never persists private bodies to disk.
 */
object NotificationBridge {

    private const val MAX_ITEMS = 25

    @Volatile
    private var serviceInstance: JarvisNotificationListenerService? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _recentNotifications = MutableStateFlow<List<JarvisNotificationItem>>(emptyList())
    val recentNotifications: StateFlow<List<JarvisNotificationItem>> = _recentNotifications.asStateFlow()

    fun attach(service: JarvisNotificationListenerService) {
        serviceInstance = service
        _isConnected.value = true
    }

    fun detach(service: JarvisNotificationListenerService) {
        if (serviceInstance === service) {
            serviceInstance = null
            _isConnected.value = false
        }
    }

    fun updateAll(items: List<JarvisNotificationItem>) {
        _recentNotifications.value = items
            .sortedByDescending { it.postTimeMillis }
            .take(MAX_ITEMS)
    }

    fun addOrUpdate(item: JarvisNotificationItem) {
        val current = _recentNotifications.value
            .filterNot { it.key == item.key }
        _recentNotifications.value = (listOf(item) + current)
            .sortedByDescending { it.postTimeMillis }
            .take(MAX_ITEMS)
    }

    fun removeByKey(key: String) {
        _recentNotifications.value = _recentNotifications.value.filterNot { it.key == key }
    }

    fun clearAllInMemory() {
        _recentNotifications.value = emptyList()
    }

    fun isEnabledInSystemSettings(context: Context): Boolean {
        val expected = ComponentName(context, JarvisNotificationListenerService::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return enabled.split(':')
            .mapNotNull { ComponentName.unflattenFromString(it) }
            .any { it == expected }
    }
}
