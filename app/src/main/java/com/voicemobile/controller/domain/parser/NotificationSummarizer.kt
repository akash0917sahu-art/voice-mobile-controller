package com.voicemobile.controller.domain.parser

import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.LanguageStyle
import java.util.Locale

data class JarvisNotificationItem(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTimeMillis: Long,
    val isSensitive: Boolean = false
)

/**
 * Pure Kotlin privacy-aware notification classifier and summarizer.
 * Automatically masks OTP, banking, PIN, and confidential alerts.
 */
object NotificationSummarizer {

    private val sensitiveKeywords = listOf(
        "otp", "one time password", "one-time password", "verification code",
        "cvv", "pin", "password", "passcode", "secret code", "security code",
        "bank", "debited", "credited", "upi pin", "netbanking", "card ending",
        "ओटीपी", "पिन", "पासवर्ड", "बैंक"
    )

    fun isSensitiveContent(title: String, text: String, isSecretVisibility: Boolean): Boolean {
        if (isSecretVisibility) return true
        val combined = "$title $text".lowercase(Locale.ROOT)
        if (sensitiveKeywords.any { combined.contains(it) }) {
            return true
        }
        return false
    }

    fun summarize(
        items: List<JarvisNotificationItem>,
        filterApp: String?,
        lang: LanguageStyle
    ): ActionResult {
        val filterNorm = filterApp?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val filtered = if (filterNorm.isEmpty()) {
            items
        } else {
            items.filter { item ->
                item.appLabel.lowercase(Locale.ROOT).contains(filterNorm) ||
                    item.packageName.lowercase(Locale.ROOT).contains(filterNorm) ||
                    (filterNorm.contains("whatsapp") && item.packageName.startsWith("com.whatsapp"))
            }
        }

        if (filtered.isEmpty()) {
            val targetLabel = if (filterNorm.isNotEmpty()) filterApp!!.trim() else ""
            val msg = when (lang) {
                LanguageStyle.HINDI -> if (targetLabel.isNotEmpty()) {
                    "$targetLabel की कोई नई सूचना अभी नहीं मिली सर।"
                } else {
                    "अभी कोई नई सूचना या नोटिफिकेशन नहीं है सर।"
                }
                LanguageStyle.HINGLISH -> if (targetLabel.isNotEmpty()) {
                    "$targetLabel की कोई नई notification अभी नहीं है सर।"
                } else {
                    "अभी कोई नया notification नहीं है सर।"
                }
                LanguageStyle.ENGLISH -> if (targetLabel.isNotEmpty()) {
                    "There are no recent notifications from $targetLabel, sir."
                } else {
                    "You have no new notifications right now, sir."
                }
            }
            return ActionResult(true, msg, msg, lang, verifiedCompletion = true)
        }

        val sensitiveCount = filtered.count { it.isSensitive }
        val safeItems = filtered.filterNot { it.isSensitive }.take(4)

        val readableParts = safeItems.map { item ->
            val sender = item.title.ifBlank { item.appLabel }
            val body = item.text.trim().take(120)
            if (body.isNotBlank()) "${item.appLabel} - $sender: $body" else "${item.appLabel} - $sender"
        }

        val spoken = buildString {
            when (lang) {
                LanguageStyle.HINDI -> {
                    append("सर, ")
                    if (safeItems.isNotEmpty()) {
                        append(readableParts.joinToString("। "))
                        append("। ")
                    }
                    if (sensitiveCount > 0) {
                        append("सुरक्षा के लिए $sensitiveCount संवेदनशील या ओटीपी सूचना छुपाई गई है।")
                    }
                }
                LanguageStyle.HINGLISH -> {
                    append("सर, ")
                    if (safeItems.isNotEmpty()) {
                        append(readableParts.joinToString(". "))
                        append(". ")
                    }
                    if (sensitiveCount > 0) {
                        append("Privacy के लिए $sensitiveCount sensitive/OTP notification hide रखी गई है।")
                    }
                }
                LanguageStyle.ENGLISH -> {
                    if (safeItems.isNotEmpty()) {
                        append("Here is your summary, sir: ")
                        append(readableParts.joinToString(". "))
                        append(". ")
                    }
                    if (sensitiveCount > 0) {
                        append("$sensitiveCount sensitive or OTP notification(s) hidden for your privacy.")
                    }
                }
            }
        }.trim()

        return ActionResult(
            success = true,
            message = spoken,
            spokenFeedback = spoken,
            detectedLanguage = lang,
            verifiedCompletion = true
        )
    }
}
