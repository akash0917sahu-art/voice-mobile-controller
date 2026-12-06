package com.voicemobile.controller

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.voicemobile.controller.data.PrivilegedBridgeMode
import com.voicemobile.controller.ui.MainViewModel
import com.voicemobile.controller.ui.screens.CommandsGuideScreen
import com.voicemobile.controller.ui.screens.ControlScreen
import com.voicemobile.controller.ui.screens.SettingsScreen
import com.voicemobile.controller.ui.theme.VoiceMobileControllerTheme
import com.voicemobile.controller.voice.VoiceLanguage

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            VoiceMobileControllerTheme {
                val mainViewModel: MainViewModel = viewModel()
                VoiceControllerRoot(viewModel = mainViewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceControllerRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsState()
    val aliases by viewModel.aliases.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val listenerState by viewModel.listenerState.collectAsState()
    val partialTranscript by viewModel.partialTranscript.collectAsState()
    val rmsDb by viewModel.rmsDb.collectAsState()
    val listenerError by viewModel.listenerError.collectAsState()
    val conversationState by viewModel.conversationState.collectAsState()
    val detectedLanguage by viewModel.lastDetectedLanguage.collectAsState()
    val lastTrace by viewModel.lastPipelineTrace.collectAsState()
    val callState by viewModel.callState.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val lastParsedSummary by viewModel.lastParsedSummary.collectAsState()
    val aiTestStatus by viewModel.aiTestStatus.collectAsState()
    val bridgeStatusMessage by viewModel.bridgeStatusMessage.collectAsState()
    val navigateToCommandsTab by viewModel.navigateToCommandsTab.collectAsState()
    val permissionRequestNeeded by viewModel.permissionRequestNeeded.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showLanguageMenu by remember { mutableStateOf(false) }

    LaunchedEffect(navigateToCommandsTab) {
        if (navigateToCommandsTab) {
            selectedTab = 1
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

    LaunchedEffect(permissionRequestNeeded) {
        if (permissionRequestNeeded == "READ_CONTACTS") {
            requestContactsAndCall()
            viewModel.consumePermissionRequest()
        }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("JARVIS Controller") },
                actions = {
                    FilterChip(
                        selected = true,
                        onClick = { showLanguageMenu = true },
                        label = { Text(settings.language.shortLabel) }
                    )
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

                    IconButton(onClick = { viewModel.setTtsEnabled(!settings.ttsEnabled) }) {
                        Icon(
                            imageVector = if (settings.ttsEnabled) {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            },
                            contentDescription = "Toggle voice feedback"
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
                    label = { Text("Control") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                    label = { Text("Commands") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                    label = { Text("Settings") }
                )
            }
        }
    ) { innerPadding ->
        when (selectedTab) {
            0 -> ControlScreen(
                permissions = permissions,
                listenerState = listenerState,
                continuousEnabled = settings.continuousListenEnabled,
                rmsDb = rmsDb,
                partialTranscript = partialTranscript,
                lastParsedSummary = lastParsedSummary,
                listenerError = listenerError,
                conversationState = conversationState,
                detectedLanguage = detectedLanguage,
                lastTrace = lastTrace,
                callState = callState,
                logs = logs,
                onMicClick = requestMicAndListen,
                onContinuousToggle = handleContinuousToggle,
                onRequestMic = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onRequestContactsAndCall = requestContactsAndCall,
                onOpenAccessibilitySettings = openAccessibilitySettings,
                onOpenOverlaySettings = openOverlaySettings,
                onOpenBatterySettings = openBatterySettings,
                onSubmitTextCommand = viewModel::processCommand,
                onClearLogs = viewModel::clearLogs,
                modifier = Modifier.padding(innerPadding)
            )

            1 -> CommandsGuideScreen(
                onTryCommand = { phrase ->
                    viewModel.processCommand(phrase)
                    selectedTab = 0
                },
                modifier = Modifier.padding(innerPadding)
            )

            else -> SettingsScreen(
                settings = settings,
                aliases = aliases,
                aiTestStatus = aiTestStatus,
                bridgeStatusMessage = bridgeStatusMessage,
                isRootBinaryPresent = viewModel.isBridgeBinaryDetected(PrivilegedBridgeMode.ROOT_SU),
                isRishBinaryPresent = viewModel.isBridgeBinaryDetected(PrivilegedBridgeMode.SHIZUKU_RISH),
                onLanguageSelected = viewModel::setLanguage,
                onTtsToggle = viewModel::setTtsEnabled,
                onTtsRateChange = viewModel::setTtsSpeechRate,
                onTtsVolumeChange = viewModel::setTtsVolume,
                onContinuousToggle = handleContinuousToggle,
                onSaveAiBrain = viewModel::setAiBrainConfig,
                onTestAiBrain = viewModel::testAiBrainConnection,
                onAddAlias = viewModel::addAlias,
                onRemoveAlias = viewModel::removeAlias,
                onBridgeModeSelected = viewModel::setPrivilegedBridgeMode,
                onTestBridge = viewModel::testPrivilegedBridge,
                onOpenAccessibilitySettings = openAccessibilitySettings,
                onOpenBatterySettings = openBatterySettings,
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}
