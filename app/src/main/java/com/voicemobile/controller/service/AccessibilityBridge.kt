package com.voicemobile.controller.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Thread-safe bridge exposing the active [VoiceAccessibilityService] instance
 * and live connection state to the UI and action executor.
 */
object AccessibilityBridge {

    @Volatile
    private var serviceInstance: VoiceAccessibilityService? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

    private val _activePackage = MutableStateFlow<String?>(null)
    val activePackage: StateFlow<String?> = _activePackage.asStateFlow()

    fun attach(service: VoiceAccessibilityService) {
        serviceInstance = service
        _isConnected.value = true
    }

    fun detach(service: VoiceAccessibilityService) {
        if (serviceInstance === service) {
            serviceInstance = null
            _isConnected.value = false
            _activePackage.value = null
        }
    }

    fun updateActivePackage(packageName: String?) {
        if (!packageName.isNullOrBlank()) {
            _activePackage.value = packageName
        }
    }

    fun getService(): VoiceAccessibilityService? = serviceInstance

    fun isServiceEnabledInSystemSettings(context: Context): Boolean {
        val expectedComponent = ComponentName(context, VoiceAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        return enabledServices.split(':')
            .mapNotNull { ComponentName.unflattenFromString(it) }
            .any { it == expectedComponent }
    }
}
