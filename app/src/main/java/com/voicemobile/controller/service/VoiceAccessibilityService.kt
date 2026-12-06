package com.voicemobile.controller.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.voicemobile.controller.domain.model.ActionResult
import com.voicemobile.controller.domain.model.LanguageStyle
import com.voicemobile.controller.domain.model.NavigationTarget
import com.voicemobile.controller.domain.model.ScrollDirection
import java.util.Locale

class VoiceAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        AccessibilityBridge.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            AccessibilityBridge.updateActivePackage(event.packageName?.toString())
        }
    }

    override fun onInterrupt() {
        // No-op; service remains ready for voice commands.
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        AccessibilityBridge.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        AccessibilityBridge.detach(this)
        super.onDestroy()
    }

    fun performNavigation(target: NavigationTarget): ActionResult {
        val actionId = when (target) {
            NavigationTarget.BACK -> GLOBAL_ACTION_BACK
            NavigationTarget.HOME -> GLOBAL_ACTION_HOME
            NavigationTarget.RECENTS -> GLOBAL_ACTION_RECENTS
            NavigationTarget.NOTIFICATIONS -> GLOBAL_ACTION_NOTIFICATIONS
            NavigationTarget.QUICK_SETTINGS -> GLOBAL_ACTION_QUICK_SETTINGS
            NavigationTarget.LOCK_SCREEN -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_LOCK_SCREEN
                } else {
                    return ActionResult(
                        success = false,
                        message = "Lock screen requires Android 9 (API 28) or higher."
                    )
                }
            }
            NavigationTarget.SCREENSHOT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    GLOBAL_ACTION_TAKE_SCREENSHOT
                } else {
                    return ActionResult(
                        success = false,
                        message = "Screenshot action requires Android 9 (API 28) or higher."
                    )
                }
            }
        }

        val ok = performGlobalAction(actionId)
        val label = target.name.lowercase(Locale.ROOT).replace('_', ' ')
        return if (ok) {
            ActionResult(true, "Performed $label", "Done, $label")
        } else {
            ActionResult(false, "Failed to perform $label")
        }
    }

    fun tapElementByText(query: String): ActionResult {
        val normalizedQuery = query.trim().lowercase(Locale.ROOT)
        if (normalizedQuery.isEmpty()) {
            return ActionResult(false, "No target text provided to tap.")
        }

        val roots = collectRootNodes()
        if (roots.isEmpty()) {
            return ActionResult(false, "Unable to inspect active screen window.")
        }

        var bestMatch: ScoredNode? = null
        for (root in roots) {
            root.refresh()
            findBestMatchingNode(root, normalizedQuery)?.let { candidate ->
                if (bestMatch == null || candidate.score > bestMatch!!.score) {
                    bestMatch = candidate
                }
            }
        }

        val target = bestMatch?.node
            ?: return ActionResult(
                success = false,
                message = "Could not find UI element matching \"$query\" on screen.",
                spokenFeedback = "Could not find $query on screen"
            )

        val clickableNode = findClickableAncestor(target)
        if (clickableNode != null && clickableNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return ActionResult(
                success = true,
                message = "Tapped \"${bestMatch!!.matchedLabel}\"",
                spokenFeedback = "Tapped $query"
            )
        }

        val bounds = Rect()
        target.getBoundsInScreen(bounds)
        if (!bounds.isEmpty) {
            val dispatched = dispatchTap(bounds.exactCenterX(), bounds.exactCenterY())
            return if (dispatched) {
                ActionResult(
                    success = true,
                    message = "Tapped coordinates for \"${bestMatch!!.matchedLabel}\"",
                    spokenFeedback = "Tapped $query"
                )
            } else {
                ActionResult(false, "Tap gesture failed for \"$query\"")
            }
        }

        return ActionResult(false, "Element \"$query\" is not clickable.")
    }

    fun scroll(direction: ScrollDirection): ActionResult {
        val roots = collectRootNodes()
        if (direction == ScrollDirection.DOWN || direction == ScrollDirection.UP) {
            val scrollable = roots.asSequence()
                .mapNotNull { findLargestScrollableNode(it) }
                .maxByOrNull { areaOf(it) }

            if (scrollable != null) {
                val action = if (direction == ScrollDirection.DOWN) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                } else {
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
                }
                if (scrollable.performAction(action)) {
                    val dirLabel = direction.name.lowercase(Locale.ROOT)
                    return ActionResult(true, "Scrolled $dirLabel", "Scrolling $dirLabel")
                }
            }
        }

        val swiped = dispatchScrollGesture(direction)
        val dirLabel = direction.name.lowercase(Locale.ROOT)
        return if (swiped) {
            ActionResult(true, "Swiped to scroll $dirLabel", "Scrolling $dirLabel")
        } else {
            ActionResult(false, "Unable to scroll $dirLabel on this screen")
        }
    }

    fun typeText(text: String): ActionResult {
        if (text.isEmpty()) {
            return ActionResult(false, "No text provided to type.")
        }

        val roots = collectRootNodes()
        var targetNode: AccessibilityNodeInfo? = null

        for (root in roots) {
            val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable) {
                targetNode = focused
                break
            }
        }

        if (targetNode == null) {
            for (root in roots) {
                targetNode = findFirstEditableNode(root)
                if (targetNode != null) break
            }
        }

        if (targetNode == null) {
            return ActionResult(
                success = false,
                message = "No editable text field found on screen.",
                spokenFeedback = "No text box found on screen"
            )
        }

        if (!targetNode.isFocused) {
            targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }

        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val success = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (success) {
            ActionResult(true, "Typed \"$text\"", "Typed $text")
        } else {
            ActionResult(false, "Failed to enter text into focused field.")
        }
    }

    fun dispatchTap(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x.coerceAtLeast(1f), y.coerceAtLeast(1f)) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun getCurrentForegroundPackage(): String? {
        return rootInActiveWindow?.packageName?.toString()
            ?: AccessibilityBridge.activePackage.value
    }

    fun isWhatsAppInForeground(): Boolean {
        val pkg = getCurrentForegroundPackage() ?: return false
        return pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"
    }

    fun prepareWhatsAppDraft(text: String): Boolean {
        if (!isWhatsAppInForeground()) return false
        val composer = findWhatsAppComposerNode() ?: return false
        composer.refresh()
        if (!composer.isFocused) {
            composer.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            composer.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return composer.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    fun clickWhatsAppSend(): Boolean {
        if (!isWhatsAppInForeground()) return false
        val roots = collectRootNodes()
        for (root in roots) {
            root.refresh()
            val sendBtn = findWhatsAppSendButton(root)
            if (sendBtn != null) {
                if (sendBtn.isClickable && sendBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                val bounds = Rect()
                sendBtn.getBoundsInScreen(bounds)
                if (!bounds.isEmpty && dispatchTap(bounds.exactCenterX(), bounds.exactCenterY())) {
                    return true
                }
            }
        }
        return false
    }

    fun isWhatsAppDraftStillPresent(expectedDraft: String): Boolean {
        val composer = findWhatsAppComposerNode() ?: return false
        composer.refresh()
        val currentText = composer.text?.toString()?.trim().orEmpty()
        return currentText.equals(expectedDraft.trim(), ignoreCase = true)
    }

    fun hasEditableInput(): Boolean {
        for (root in collectRootNodes()) {
            if (findFirstEditableNode(root) != null) return true
        }
        return false
    }

    fun tapSearchTrigger(): Boolean {
        return tapElementByText("search").success || tapElementByText("खोजें").success
    }

    /**
     * Privacy-safe on-demand screen inspector: collects visible non-password text,
     * clickable button labels, and input count only when explicitly invoked by the user.
     */
    fun readScreenSummary(lang: LanguageStyle): ActionResult {
        val roots = collectRootNodes()
        if (roots.isEmpty()) {
            val msg = when (lang) {
                LanguageStyle.HINDI, LanguageStyle.HINGLISH -> "अभी स्क्रीन की सामग्री पढ़ी नहीं जा सकी सर।"
                LanguageStyle.ENGLISH -> "Unable to read the current screen content right now, sir."
            }
            return ActionResult(false, msg, msg, lang, verifiedCompletion = false)
        }

        val currentPkg = getCurrentForegroundPackage()
        val appName = currentPkg?.let { pkg ->
            try {
                val info = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(info).toString()
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }
        } ?: "Unknown app"

        val visibleTexts = linkedSetOf<String>()
        val buttonLabels = linkedSetOf<String>()
        var inputCount = 0

        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 16 || !node.isVisibleToUser || node.isPassword) return
            if (node.isEditable) inputCount++

            val label = (node.text?.toString() ?: node.contentDescription?.toString())
                ?.trim()
                ?.takeIf { it.length in 2..64 }
            if (label != null) {
                if (node.isClickable || findClickableAncestor(node) != null) {
                    if (buttonLabels.size < 6) buttonLabels.add(label)
                } else {
                    if (visibleTexts.size < 6) visibleTexts.add(label)
                }
            }
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                walk(child, depth + 1)
            }
        }

        roots.forEach {
            it.refresh()
            walk(it, 0)
        }

        val textStr = visibleTexts.take(4).joinToString(", ")
        val btnStr = buttonLabels.take(4).joinToString(", ")

        val msg = when (lang) {
            LanguageStyle.HINDI -> buildString {
                append("सर, अभी $appName खुला है। ")
                if (btnStr.isNotEmpty()) append("बटन: $btnStr। ")
                if (textStr.isNotEmpty()) append("टेक्स्ट: $textStr। ")
                if (inputCount > 0) append("$inputCount टाइप करने का बॉक्स उपलब्ध है।")
            }.trim()
            LanguageStyle.HINGLISH -> buildString {
                append("सर, अभी $appName खुला है। ")
                if (btnStr.isNotEmpty()) append("Buttons: $btnStr. ")
                if (textStr.isNotEmpty()) append("Text: $textStr. ")
                if (inputCount > 0) append("$inputCount editable box भी है।")
            }.trim()
            LanguageStyle.ENGLISH -> buildString {
                append("Currently open app: $appName. ")
                if (btnStr.isNotEmpty()) append("Visible buttons: $btnStr. ")
                if (textStr.isNotEmpty()) append("Text: $textStr. ")
                if (inputCount > 0) append("$inputCount text input field(s) present.")
            }.trim()
        }

        return ActionResult(
            success = true,
            message = msg,
            spokenFeedback = msg,
            detectedLanguage = lang,
            verifiedCompletion = true
        )
    }

    fun enterSearchQuery(query: String): ActionResult {
        if (query.isBlank()) {
            return ActionResult(false, "Search query is empty.")
        }
        var inputNode: AccessibilityNodeInfo? = null
        for (root in collectRootNodes()) {
            inputNode = findFirstEditableNode(root)
            if (inputNode != null) break
        }
        if (inputNode == null) {
            return ActionResult(
                success = false,
                message = "No active search input box found.",
                verifiedCompletion = false
            )
        }
        inputNode.refresh()
        if (!inputNode.isFocused) {
            inputNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            inputNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        }
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query)
        }
        val typed = inputNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!typed) {
            return ActionResult(false, "Failed to enter search text \"$query\".", verifiedCompletion = false)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            inputNode.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return ActionResult(
            success = true,
            message = "Entered \"$query\" into active search box",
            spokenFeedback = "Searching for $query",
            verifiedCompletion = true
        )
    }

    fun searchInActiveApp(query: String): ActionResult {
        if (!hasEditableInput()) {
            tapSearchTrigger()
        }
        return enterSearchQuery(query)
    }

    private fun findWhatsAppComposerNode(): AccessibilityNodeInfo? {
        val roots = collectRootNodes()
        for (root in roots) {
            findNodeByViewIdSuffix(root, ":id/entry")?.let {
                if (it.isVisibleToUser && it.isEditable) return it
            }
        }
        for (root in roots) {
            findFirstEditableNode(root)?.let { return it }
        }
        return null
    }

    private fun findWhatsAppSendButton(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isEnabled) {
            val viewId = node.viewIdResourceName.orEmpty()
            val desc = node.contentDescription?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (viewId.endsWith(":id/send") || desc == "send" || desc == "भेजें") {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findWhatsAppSendButton(child)?.let { return it }
        }
        return null
    }

    private fun findNodeByViewIdSuffix(
        node: AccessibilityNodeInfo,
        suffix: String
    ): AccessibilityNodeInfo? {
        if (node.viewIdResourceName?.endsWith(suffix) == true) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findNodeByViewIdSuffix(child, suffix)?.let { return it }
        }
        return null
    }

    private fun dispatchScrollGesture(direction: ScrollDirection): Boolean {
        val metrics = resources.displayMetrics
        val width = metrics.widthPixels.toFloat().coerceAtLeast(100f)
        val height = metrics.heightPixels.toFloat().coerceAtLeast(100f)
        val centerX = width * 0.5f
        val centerY = height * 0.5f

        // Note: scrolling DOWN moves finger UP; scrolling RIGHT moves finger LEFT.
        val path = Path().apply {
            when (direction) {
                ScrollDirection.DOWN -> {
                    moveTo(centerX, height * 0.75f)
                    lineTo(centerX, height * 0.25f)
                }
                ScrollDirection.UP -> {
                    moveTo(centerX, height * 0.25f)
                    lineTo(centerX, height * 0.75f)
                }
                ScrollDirection.RIGHT -> {
                    moveTo(width * 0.82f, centerY)
                    lineTo(width * 0.18f, centerY)
                }
                ScrollDirection.LEFT -> {
                    moveTo(width * 0.18f, centerY)
                    lineTo(width * 0.82f, centerY)
                }
            }
        }

        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    private fun collectRootNodes(): List<AccessibilityNodeInfo> {
        val roots = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { roots.add(it) }
        windows?.forEach { window ->
            val root = window.root
            if (root != null && roots.none { it == root }) {
                roots.add(root)
            }
        }
        return roots
    }

    private data class ScoredNode(
        val node: AccessibilityNodeInfo,
        val score: Int,
        val matchedLabel: String
    )

    private fun findBestMatchingNode(
        node: AccessibilityNodeInfo,
        query: String
    ): ScoredNode? {
        var best: ScoredNode? = null

        if (node.isVisibleToUser) {
            val labels = listOfNotNull(
                node.text?.toString(),
                node.contentDescription?.toString(),
                node.hintText?.toString()
            )
            for (rawLabel in labels) {
                val trimmed = rawLabel.trim()
                if (trimmed.isEmpty()) continue
                val lower = trimmed.lowercase(Locale.ROOT)
                val score = when {
                    lower == query -> 100
                    lower.startsWith(query) -> 80
                    lower.split(' ', '_', '-').any { it == query } -> 70
                    lower.contains(query) -> 55
                    query.contains(lower) && lower.length >= 3 -> 40
                    else -> 0
                }
                if (score > 0) {
                    val bonus = if (node.isClickable || findClickableAncestor(node) != null) 10 else 0
                    val total = score + bonus
                    if (best == null || total > best.score) {
                        best = ScoredNode(node, total, trimmed)
                    }
                }
            }
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val childMatch = findBestMatchingNode(child, query)
            if (childMatch != null && (best == null || childMatch.score > best.score)) {
                best = childMatch
            }
        }
        return best
    }

    private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.isEnabled) {
                return current
            }
            current = current.parent
            depth++
        }
        return null
    }

    private fun findLargestScrollableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0

        if (node.isVisibleToUser && node.isScrollable) {
            best = node
            bestArea = areaOf(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val candidate = findLargestScrollableNode(child)
            if (candidate != null) {
                val area = areaOf(candidate)
                if (best == null || area > bestArea) {
                    best = candidate
                    bestArea = area
                }
            }
        }
        return best
    }

    private fun findFirstEditableNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isVisibleToUser && node.isEditable && node.isEnabled) {
            return node
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findFirstEditableNode(child)?.let { return it }
        }
        return null
    }

    private fun areaOf(node: AccessibilityNodeInfo): Int {
        val rect = Rect()
        node.getBoundsInScreen(rect)
        return (rect.width().coerceAtLeast(0)) * (rect.height().coerceAtLeast(0))
    }
}
