package com.voicemobile.controller.executor

import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.NavigationTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Optional, disabled-by-default command bridge for Root (su) or Shizuku (rish).
 * Nothing in this class is ever invoked unless the user explicitly enables it in Settings.
 */
class PrivilegedCommandBridge {

    fun isBinaryLikelyPresent(mode: PrivilegedBridgeMode): Boolean {
        return when (mode) {
            PrivilegedBridgeMode.DISABLED -> false
            PrivilegedBridgeMode.ROOT_SU -> listOf(
                "/system/bin/su",
                "/system/xbin/su",
                "/sbin/su",
                "/su/bin/su"
            ).any { File(it).exists() }
            PrivilegedBridgeMode.SHIZUKU_RISH -> listOf(
                "/data/local/tmp/rish",
                "/system/bin/rish"
            ).any { File(it).exists() }
        }
    }

    suspend fun testBridge(mode: PrivilegedBridgeMode): ActionResult {
        if (mode == PrivilegedBridgeMode.DISABLED) {
            return ActionResult(false, "Privileged bridge is disabled.")
        }
        return runAllowlistedShell(mode, "id")
    }

    suspend fun tryNavigationFallback(
        mode: PrivilegedBridgeMode,
        target: NavigationTarget
    ): ActionResult? {
        if (mode == PrivilegedBridgeMode.DISABLED) return null

        val shellCmd = when (target) {
            NavigationTarget.BACK -> "input keyevent 4"
            NavigationTarget.HOME -> "input keyevent 3"
            NavigationTarget.RECENTS -> "input keyevent 187"
            NavigationTarget.NOTIFICATIONS -> "cmd statusbar expand-notifications"
            NavigationTarget.QUICK_SETTINGS -> "cmd statusbar expand-settings"
            NavigationTarget.LOCK_SCREEN -> "input keyevent 26"
            NavigationTarget.SCREENSHOT -> "input keyevent 120"
        }
        return runAllowlistedShell(mode, shellCmd)
    }

    private suspend fun runAllowlistedShell(
        mode: PrivilegedBridgeMode,
        command: String
    ): ActionResult = withContext(Dispatchers.IO) {
        val executable = when (mode) {
            PrivilegedBridgeMode.DISABLED -> return@withContext ActionResult(false, "Bridge disabled")
            PrivilegedBridgeMode.ROOT_SU -> "su"
            PrivilegedBridgeMode.SHIZUKU_RISH -> "rish"
        }

        try {
            val process = ProcessBuilder(executable, "-c", command)
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().use { it.readText().trim() }
            val exitCode = process.waitFor()
            if (exitCode == 0) {
                ActionResult(
                    success = true,
                    message = if (output.isNotEmpty()) "[$executable] $output" else "Executed via $executable",
                    spokenFeedback = "Executed via $executable"
                )
            } else {
                ActionResult(
                    success = false,
                    message = "[$executable] exited with $exitCode: ${output.ifEmpty { "permission denied or unavailable" }}"
                )
            }
        } catch (e: Exception) {
            ActionResult(
                success = false,
                message = "[$executable] failed: ${e.message ?: "command not available"}"
            )
        }
    }
}
