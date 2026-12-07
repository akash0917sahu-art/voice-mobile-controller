package com.voicemobile.controller

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicemobile.controller.data.AppThemeMode
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.ui.DiagnosticActionType
import com.voicemobile.controller.ui.MainViewModel
import com.voicemobile.controller.ui.components.JarvisEmblem
import com.voicemobile.controller.ui.components.SciFiBackground
import com.voicemobile.controller.ui.screens.AiChatScreen
import com.voicemobile.controller.ui.screens.CommandsGuideScreen
import com.voicemobile.controller.ui.screens.DiagnosticsScreen
import com.voicemobile.controller.ui.screens.HistoryScreen
import com.voicemobile.controller.ui.screens.HomeScreen
import com.voicemobile.controller.ui.screens.MemoryScreen
import com.voicemobile.controller.ui.screens.SettingsScreen
import com.voicemobile.controller.ui.screens.HomeScreen
import com.voicemobile.controller.ui.screens.SettingsScreen
import com.voicemobile.controller.ui.theme.JarvisTheme
import com.voicemobile.controller.ui.theme.VoiceMobileControllerTheme
import com.voicemobile.controller.voice.VoiceLanguage

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val mainViewModel: MainViewModel = viewModel()
            val settings by mainViewModel.settings.collectAsState()

            VoiceMobileControllerTheme(themeMode = settings.themeMode) {
                VoiceControllerRoot(viewModel = mainViewModel)
            }
        }
    }
}

@Composable
private fun VoiceControllerRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val jarvisColors = JarvisTheme.colors

    val settings by viewModel.settings.collectAsState()
    val aliases by viewModel.aliases.collectAsState()
    val tasks by viewModel.tasks.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val connectedApps by viewModel.connectedApps.collectAsState()
    val diagnostics by viewModel.diagnostics.collectAsState()
    val debugSnapshot by viewModel.debugSnapshot.collectAsState()
    val aiDiagnostics by viewModel.aiDiagnostics.collectAsState()
    val listenerState by viewModel.listenerState.collectAsState()
    val isThinking by viewModel.isThinking.collectAsState()
    val isSpeaking by viewModel.isSpeaking.collectAsState()
    val availableTtsVoices by viewModel.availableTtsVoices.collectAsState()
    val partialTranscript by viewModel.partialTranscript.collectAsState()
    val rmsDb by viewModel.rmsDb.collectAsState()
    val listenerError by viewModel.listenerError.collectAsState()
    val lastParsedSummary by viewModel.lastParsedSummary.collectAsState()
    val conversationState by viewModel.conversationState.collectAsState()
    val detectedLanguage by viewModel.lastDetectedLanguage.collectAsState()
    val lastTrace by viewModel.lastPipelineTrace.collectAsState()
    val callState by viewModel.callState.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val technicalErrors by viewModel.technicalErrors.collectAsState()
    val aiTestStatus by viewModel.aiTestStatus.collectAsState()
    val bridgeStatusMessage by viewModel.bridgeStatusMessage.collectAsState()
    val navigateToCommandsTab by viewModel.navigateToCommandsTab.collectAsState()
    val permissionRequestNeeded by viewModel.permissionRequestNeeded.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var subScreen by rememberSaveable { mutableIntStateOf(0) } // 0=MainTabs, 1=Memory, 2=Diagnostics
    var showLanguageMenu by remember { mutableStateOf(false) }

    BackHandler(enabled = subScreen != 0) {
        subScreen = 0
    }

    LaunchedEffect(navigateToCommandsTab) {
        if (navigateToCommandsTab) {
            selectedTab = 2
            viewModel.consumeCommandsTabNavigation()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) {
            viewModel.toggleListening()
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    val commPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshPermissions()
    }

    val requestMicAndListen: () -> Unit = {
        if (!permissions.hasMicPermission) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            viewModel.toggleListening()
        }
    }

    val requestContactsAndCall: () -> Unit = {
        commPermissionsLauncher.launch(
            arrayOf(
                Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE,
                Manifest.permission.READ_PHONE_STATE
            )
        )
    }

    val handleContinuousToggle: (Boolean) -> Unit = { enabled ->
        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.hasNotificationPermission) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (enabled && !permissions.hasMicPermission) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        viewModel.setContinuousListening(enabled)
    }

    val openAccessibilitySettings: () -> Unit = {
        context.startActivity(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    val openNotificationAccessSettings: () -> Unit = {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    val openWriteSettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    val openOverlaySettings: () -> Unit = {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    val openBatterySettings: () -> Unit = {
        context.startActivity(
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    LaunchedEffect(permissionRequestNeeded) {
        when (permissionRequestNeeded) {
            "RECORD_AUDIO" -> {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                viewModel.consumePermissionRequest()
            }
            "READ_CONTACTS", "CALL_PHONE" -> {
                requestContactsAndCall()
                viewModel.consumePermissionRequest()
            }
            "ACCESSIBILITY_SETTINGS" -> {
                openAccessibilitySettings()
                viewModel.consumePermissionRequest()
            }
            "OVERLAY_SETTINGS" -> {
                openOverlaySettings()
                viewModel.consumePermissionRequest()
            }
        }
    }

    val cycleThemeMode: () -> Unit = {
        val next = when (settings.themeMode) {
            AppThemeMode.DARK_SCI_FI -> AppThemeMode.LIGHT_HOLO
            AppThemeMode.LIGHT_HOLO -> AppThemeMode.SYSTEM
            AppThemeMode.SYSTEM -> AppThemeMode.DARK_SCI_FI
        }
        viewModel.setThemeMode(next)
    }

    SciFiBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            JarvisEmblem(size = 36.dp, animated = true)
                            Column {
                                Text(
                                    text = "J.A.R.V.I.S.",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        letterSpacing = 2.2.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    ),
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                Text(
                                    text = "VOICE CONTROLLER HUD",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        letterSpacing = 1.2.sp
                                    ),
                                    color = jarvisColors.cyanGlow
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box {
                                Surface(
                                    onClick = { showLanguageMenu = true },
                                    shape = RoundedCornerShape(999.dp),
                                    color = jarvisColors.glassSurface,
                                    border = BorderStroke(1.dp, jarvisColors.glassBorder)
                                ) {
                                    Text(
                                        text = settings.language.shortLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = jarvisColors.cyanGlow,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = showLanguageMenu,
                                    onDismissRequest = { showLanguageMenu = false }
                                ) {
                                    VoiceLanguage.entries.forEach { language ->
                                        DropdownMenuItem(
                                            text = { Text(language.displayName) },
                                            onClick = {
                                                viewModel.setLanguage(language)
                                                showLanguageMenu = false
                                            }
                                        )
                                    }
                                }
                            }

                            IconButton(onClick = cycleThemeMode) {
                                val themeIcon = when (settings.themeMode) {
                                    AppThemeMode.DARK_SCI_FI -> Icons.Rounded.DarkMode
                                    AppThemeMode.LIGHT_HOLO -> Icons.Rounded.LightMode
                                    AppThemeMode.SYSTEM -> Icons.Rounded.AutoAwesome
                                }
                                Icon(
                                    imageVector = themeIcon,
                                    contentDescription = "Cycle theme",
                                    tint = jarvisColors.cyanGlow,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            IconButton(onClick = { viewModel.setTtsEnabled(!settings.ttsEnabled) }) {
                                Icon(
                                    imageVector = if (settings.ttsEnabled) {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    },
                                    contentDescription = "Toggle voice feedback",
                                    tint = if (settings.ttsEnabled) {
                                        jarvisColors.electricAccent
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = jarvisColors.glassBorder.copy(alpha = 0.35f))
                }
            },
            bottomBar = {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = jarvisColors.glassBorder.copy(alpha = 0.45f))
                    NavigationBar(
                        containerColor = jarvisColors.navBarBg,
                        tonalElevation = 0.dp
                    ) {
                        val navItemColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = jarvisColors.cyanGlow,
                            selectedTextColor = jarvisColors.cyanGlow,
                            indicatorColor = jarvisColors.electricAccent.copy(alpha = 0.22f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        NavigationBarItem(
                            selected = subScreen == 0 && selectedTab == 0,
                            onClick = { subScreen = 0; selectedTab = 0 },
                            colors = navItemColors,
                            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                            label = {
                                Text(
                                    text = "Home",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                        NavigationBarItem(
                            selected = subScreen == 0 && selectedTab == 1,
                            onClick = { subScreen = 0; selectedTab = 1 },
                            colors = navItemColors,
                            icon = { Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null) },
                            label = {
                                Text(
                                    text = "AI Chat",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                        NavigationBarItem(
                            selected = subScreen == 0 && selectedTab == 2,
                            onClick = { subScreen = 0; selectedTab = 2 },
                            colors = navItemColors,
                            icon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                            label = {
                                Text(
                                    text = "Commands",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                        NavigationBarItem(
                            selected = subScreen == 0 && selectedTab == 3,
                            onClick = { subScreen = 0; selectedTab = 3 },
                            colors = navItemColors,
                            icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                            label = {
                                Text(
                                    text = "History",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                        NavigationBarItem(
                            selected = subScreen == 0 && selectedTab == 4,
                            onClick = { subScreen = 0; selectedTab = 4 },
                            colors = navItemColors,
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            label = {
                                Text(
                                    text = "Settings",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
            }
        ) { innerPadding ->
            val routeKey = if (subScreen != 0) 100 + subScreen else selectedTab
            AnimatedContent(
                targetState = routeKey,
                transitionSpec = {
                    fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(160))
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                label = "jarvis_tab_transition"
            ) { target ->
                when (target) {
                    101 -> MemoryScreen(
                        settings = settings,
                        tasks = tasks,
                        aliases = aliases,
                        logsCount = logs.size,
                        onBack = { subScreen = 0 },
                        onSaveProfile = viewModel::setPersonalProfile,
                        onAddTask = viewModel::addTask,
                        onToggleTask = viewModel::toggleTaskCompleted,
                        onRemoveTask = viewModel::removeTask,
                        onRemoveAlias = viewModel::removeAlias,
                        onSaveHistoryToggle = viewModel::setSaveHistoryEnabled,
                        onExportMemory = {
                            val json = viewModel.exportSafeMemoryJson()
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "JARVIS Safe Memory Export")
                                putExtra(Intent.EXTRA_TEXT, json)
                            }
                            context.startActivity(
                                Intent.createChooser(shareIntent, "Export JARVIS Memory")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                        onClearAllMemory = viewModel::clearMemory
                    )

                    102 -> DiagnosticsScreen(
                        snapshot = diagnostics,
                        debugSnapshot = debugSnapshot,
                        onBack = { subScreen = 0 },
                        onRefresh = viewModel::refreshPermissions,
                        onRetryLastCommand = viewModel::retryLastCommand,
                        onExecuteFix = { actionType ->
                            when (actionType) {
                                DiagnosticActionType.REQUEST_MIC ->
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                DiagnosticActionType.REQUEST_CONTACTS_CALL ->
                                    requestContactsAndCall()
                                DiagnosticActionType.OPEN_ACCESSIBILITY ->
                                    openAccessibilitySettings()
                                DiagnosticActionType.OPEN_NOTIFICATION_ACCESS ->
                                    openNotificationAccessSettings()
                                DiagnosticActionType.OPEN_WRITE_SETTINGS ->
                                    openWriteSettings()
                                DiagnosticActionType.OPEN_BATTERY_SETTINGS ->
                                    openBatterySettings()
                                DiagnosticActionType.TEST_AI_CONNECTION ->
                                    viewModel.testAiBrainConnection()
                                DiagnosticActionType.NONE -> Unit
                            }
                        }
                    )

                    0 -> HomeScreen(
                        settings = settings,
                        permissions = permissions,
                        connectedApps = connectedApps,
                        listenerState = listenerState,
                        isThinking = isThinking,
                        isSpeaking = isSpeaking,
                        rmsDb = rmsDb,
                        partialTranscript = partialTranscript,
                        listenerError = listenerError,
                        lastStatusNote = lastParsedSummary,
                        conversationState = conversationState,
                        detectedLanguage = detectedLanguage,
                        callState = callState,
                        latestLog = logs.firstOrNull(),
                        totalLogsCount = logs.size,
                        openTasksCount = tasks.count { !it.completed },
                        diagnosticIssueCount = diagnostics.issueCount,
                        onToggleListening = requestMicAndListen,
                        onStopSpeaking = viewModel::stopSpeaking,
                        onContinuousToggle = handleContinuousToggle,
                        onWakeWordToggle = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.hasNotificationPermission) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            if (enabled && !permissions.hasMicPermission) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                            viewModel.setWakeWordEnabled(enabled)
                        },
                        onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRequestContactsAndCall = requestContactsAndCall,
                        onOpenAccessibilitySettings = openAccessibilitySettings,
                        onOpenNotificationAccessSettings = openNotificationAccessSettings,
                        onOpenWriteSettings = openWriteSettings,
                        onOpenOverlaySettings = openOverlaySettings,
                        onOpenBatterySettings = openBatterySettings,
                        onSubmitTextCommand = { viewModel.processCommand(it) },
                        onNavigateToChat = { selectedTab = 1 },
                        onNavigateToHistory = { selectedTab = 3 },
                        onNavigateToMemory = { subScreen = 1 },
                        onNavigateToDiagnostics = { subScreen = 2 }
                    )

                    1 -> AiChatScreen(
                        permissions = permissions,
                        listenerState = listenerState,
                        isThinking = isThinking,
                        isSpeaking = isSpeaking,
                        rmsDb = rmsDb,
                        partialTranscript = partialTranscript,
                        listenerError = listenerError,
                        lastStatusNote = lastParsedSummary,
                        conversationState = conversationState,
                        detectedLanguage = detectedLanguage,
                        callState = callState,
                        lastPipelineTrace = lastTrace,
                        logs = logs,
                        onToggleListening = requestMicAndListen,
                        onStopSpeaking = viewModel::stopSpeaking,
                        onClearMemory = viewModel::clearMemory,
                        onSubmitTextCommand = { viewModel.processCommand(it) },
                        onRetryLastCommand = viewModel::retryLastCommand
                    )

                    2 -> CommandsGuideScreen(
                        onTryCommand = { phrase ->
                            viewModel.processCommand(phrase)
                            selectedTab = 1
                        }
                    )

                    3 -> HistoryScreen(
                        logs = logs,
                        technicalErrors = technicalErrors,
                        onClearLogs = viewModel::clearLogs,
                        onClearTechnicalErrors = viewModel::clearTechnicalErrors,
                        onRerunCommand = { phrase ->
                            viewModel.processCommand(phrase)
                            selectedTab = 1
                        }
                    )

                    else -> SettingsScreen(
                        settings = settings,
                        aliases = aliases,
                        availableTtsVoices = availableTtsVoices,
                        aiDiagnostics = aiDiagnostics,
                        aiTestStatus = aiTestStatus,
                        bridgeStatusMessage = bridgeStatusMessage,
                        isRootBinaryPresent = viewModel.isBridgeBinaryDetected(PrivilegedBridgeMode.ROOT_SU),
                        isRishBinaryPresent = viewModel.isBridgeBinaryDetected(PrivilegedBridgeMode.SHIZUKU_RISH),
                        onThemeModeSelected = viewModel::setThemeMode,
                        onLanguageSelected = viewModel::setLanguage,
                        onTtsToggle = viewModel::setTtsEnabled,
                        onTtsRateChange = viewModel::setTtsSpeechRate,
                        onTtsPitchChange = viewModel::setTtsPitch,
                        onTtsVolumeChange = viewModel::setTtsVolume,
                        onTtsVoiceSelected = viewModel::setTtsVoiceName,
                        onContinuousToggle = handleContinuousToggle,
                        onWakeWordToggle = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !permissions.hasNotificationPermission) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            if (enabled && !permissions.hasMicPermission) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                            viewModel.setWakeWordEnabled(enabled)
                        },
                        onPrivacyMaskNotifToggle = viewModel::setPrivacyMaskSensitiveNotifications,
                        onSaveAiBrain = viewModel::setAiBrainConfig,
                        onTestAiBrain = viewModel::testAiBrainConnection,
                        onAddAlias = viewModel::addAlias,
                        onUpdateAlias = viewModel::updateAlias,
                        onRemoveAlias = viewModel::removeAlias,
                        onClearMemory = viewModel::clearMemory,
                        onOpenMemoryScreen = { subScreen = 1 },
                        onOpenDiagnosticsScreen = { subScreen = 2 },
                        onBridgeModeSelected = viewModel::setPrivilegedBridgeMode,
                        onTestBridge = viewModel::testPrivilegedBridge,
                        onOpenAccessibilitySettings = openAccessibilitySettings,
                        onOpenNotificationAccessSettings = openNotificationAccessSettings,
                        onOpenBatterySettings = openBatterySettings
                    )
                }
            }
        }
    }
}
