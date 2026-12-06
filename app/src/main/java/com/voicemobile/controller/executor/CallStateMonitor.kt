package com.voicemobile.controller.executor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class DeviceCallState {
    IDLE,
    RINGING,
    OFFHOOK,
    UNAVAILABLE
}

/**
 * Observes real Android TelephonyManager call states when READ_PHONE_STATE is granted.
 * Does not fabricate "answered" events when the OS only reports dialing/offhook.
 */
class CallStateMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val telephonyManager =
        appContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager

    private val _callState = MutableStateFlow(DeviceCallState.IDLE)
    val callState: StateFlow<DeviceCallState> = _callState.asStateFlow()

    private var telephonyCallback: Any? = null
    @Suppress("DEPRECATION")
    private var legacyListener: PhoneStateListener? = null

    fun hasPhoneStatePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startMonitoring() {
        val manager = telephonyManager ?: run {
            _callState.value = DeviceCallState.UNAVAILABLE
            return
        }
        if (!hasPhoneStatePermission()) {
            _callState.value = DeviceCallState.UNAVAILABLE
            return
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (telephonyCallback != null) return
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) {
                        _callState.value = mapState(state)
                    }
                }
                manager.registerTelephonyCallback(appContext.mainExecutor, cb)
                telephonyCallback = cb
            } else {
                if (legacyListener != null) return
                @Suppress("DEPRECATION")
                val listener = object : PhoneStateListener() {
                    @Deprecated("Deprecated in Java")
                    override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                        _callState.value = mapState(state)
                    }
                }
                @Suppress("DEPRECATION")
                manager.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
                legacyListener = listener
            }
        } catch (_: SecurityException) {
            _callState.value = DeviceCallState.UNAVAILABLE
        }
    }

    fun stopMonitoring() {
        val manager = telephonyManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val cb = telephonyCallback as? TelephonyCallback ?: return
                manager.unregisterTelephonyCallback(cb)
                telephonyCallback = null
            } else {
                @Suppress("DEPRECATION")
                val listener = legacyListener ?: return
                @Suppress("DEPRECATION")
                manager.listen(listener, PhoneStateListener.LISTEN_NONE)
                legacyListener = null
            }
        } catch (_: Exception) {
        }
    }

    private fun mapState(state: Int): DeviceCallState = when (state) {
        TelephonyManager.CALL_STATE_RINGING -> DeviceCallState.RINGING
        TelephonyManager.CALL_STATE_OFFHOOK -> DeviceCallState.OFFHOOK
        else -> DeviceCallState.IDLE
    }
}
