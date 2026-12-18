package com.thelensstory.sonylinkpro

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thelensstory.sonylinkpro.model.ConnectionState
import com.thelensstory.sonylinkpro.ui.MainViewModel
import com.thelensstory.sonylinkpro.ui.screens.ConnectScreen
import com.thelensstory.sonylinkpro.ui.screens.FileManagerScreen
import com.thelensstory.sonylinkpro.ui.screens.LiveControlScreen
import com.thelensstory.sonylinkpro.ui.screens.SiriWakeOverlay
import com.thelensstory.sonylinkpro.ui.theme.SonyLinkProTheme

class MainActivity : ComponentActivity() {

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep screen awake while SonyLink Pro is open so transfers & Live View never drop
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val perms = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.RECORD_AUDIO
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.NEARBY_WIFI_DEVICES)
            perms.add(Manifest.permission.READ_MEDIA_IMAGES)
            perms.add(Manifest.permission.READ_MEDIA_VIDEO)
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
            perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(perms.toTypedArray())

        // Request Android Unrestricted Background / Ignore Battery Optimization (crucial for Vivo/Funtouch OS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                if (!pm.isIgnoringBatteryOptimizations(packageName)) {
                    val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                }
            }
        }

        setContent {
            SonyLinkProTheme {
                SonyLinkApp(onExitApp = { finish() })
            }
        }
    }
}

@Composable
fun SonyLinkApp(vm: MainViewModel = viewModel(), onExitApp: () -> Unit = {}) {
    var selectedTab by remember { mutableIntStateOf(0) }

    val connectionState by vm.connectionState.collectAsState()
    val liveFrame by vm.liveViewFrame.collectAsState()
    val aiTrackingState by vm.aiTrackingState.collectAsState()
    val aiExportProgress by vm.aiExportProgress.collectAsState()
    var pendingExportMode by remember { mutableStateOf(com.thelensstory.sonylinkpro.ai.TrackingAspectMode.SHORTS_9_16) }
    val aiVideoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            vm.exportAiReframedVideo(uri, pendingExportMode)
        }
    }
    LaunchedEffect(Unit) {
        vm.onVoiceOpenFileTransfer = {
            selectedTab = 2
            if (connectionState is ConnectionState.Connected) {
                vm.autoSwitchToFileTransferAndScan()
            }
        }
    }
    val settings by vm.cameraSettings.collectAsState()
    val files by vm.files.collectAsState()
    val selectedHandles by vm.selectedHandles.collectAsState()
    val transferProgress by vm.transferProgress.collectAsState()
    val isScanning by vm.isScanning.collectAsState()
    val statusBanner by vm.statusBanner.collectAsState()
    var pendingTabSwitch by remember { mutableStateOf<Int?>(null) }
    var showExitDialog by remember { mutableStateOf(false) }

    BackHandler {
        showExitDialog = true
    }
    val isVoiceListening by vm.voiceEngine.isListening.collectAsState()
    val lastHeard by vm.voiceEngine.lastHeard.collectAsState()
    val isWakeActive by vm.voiceEngine.isWakeActive.collectAsState()
    val assistantPrompt by vm.voiceEngine.assistantPrompt.collectAsState()
    val voiceAmplitude by vm.voiceEngine.voiceAmplitude.collectAsState()

    // Auto-OFF Hey Sony Mic when user switches to Connect or File Transfer tab
    LaunchedEffect(selectedTab) {
        if (selectedTab != 1) {
            if (vm.voiceEngine.isListening.value) vm.voiceEngine.stopListening()
            vm.aiTracker.stopLensZoomImmediately()
        }
    }

    // Auto-OFF Hey Sony Mic immediately when app goes to background or exits
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (vm.voiceEngine.isListening.value) {
                    vm.voiceEngine.stopListening()
                }
                vm.aiTracker.stopLensZoomImmediately()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        statusBanner?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearBanner()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = {
                        if (selectedTab == 2 && (isScanning || transferProgress.isTransferring)) {
                            pendingTabSwitch = 0
                        } else {
                            selectedTab = 0
                        }
                    },
                    icon = { Icon(Icons.Default.Wifi, contentDescription = "Connect") },
                    label = { Text("Connect") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = {
                        if (selectedTab == 2 && (isScanning || transferProgress.isTransferring)) {
                            pendingTabSwitch = 1
                        } else {
                            selectedTab = 1
                            if (connectionState is ConnectionState.Connected) {
                                vm.autoSwitchToLiveControl()
                            }
                        }
                    },
                    icon = { Icon(Icons.Default.Videocam, contentDescription = "Live & AI") },
                    label = { Text("Live & AI") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = {
                        selectedTab = 2
                        if (connectionState is ConnectionState.Connected) {
                            vm.autoSwitchToFileTransferAndScan()
                        }
                    },
                    icon = { Icon(Icons.Default.Folder, contentDescription = "Files") },
                    label = { Text("Files") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            when (selectedTab) {
                0 -> ConnectScreen(
                    connectionState = connectionState,
                    onDirectPtp = { ip, mode -> vm.connectDirectPtp(ip, mode) },
                    onConnectWifi = { s, p, ip, mode -> vm.connectWithWifi(s, p, ip, mode) },
                    onDisconnect = { vm.disconnect() }
                )
                1 -> LiveControlScreen(
                    liveFrame = liveFrame,
                    settings = settings,
                    isVoiceListening = isVoiceListening,
                    lastHeard = lastHeard,
                    onClickPhoto = { vm.clickPhoto() },
                    onToggleVideo = { vm.toggleVideoRecording() },
                    onStepIso = { vm.stepIso(it) },
                    onStepShutter = { vm.stepShutter(it) },
                    onStepAperture = { vm.stepAperture(it) },
                    onSetMode = { lbl, code -> vm.changeShootingMode(lbl, code) },
                    onSetWb = { lbl, code -> vm.setWhiteBalance(lbl, code) },
                    onToggleAutoSave = { vm.toggleAutoSaveShots() },
                    onToggleGrid = { vm.toggleGrid() },
                    onStepProSetting = { lbl, prop, delta -> vm.stepProSetting(lbl, prop, delta) },
                    onGetPropOptions = { prop -> vm.getPropertyOptions(prop) },
                    onSetDirectProp = { prop, v, txt -> vm.setDirectProperty(prop, v, txt) },
                    onTriggerProAction = { lbl, ctrl -> vm.triggerProAction(lbl, ctrl) },
                    onZoomSpeed = { spd -> vm.setZoomSpeed(spd) },
                    onPulseZoom = { spd, ms -> vm.pulseZoom(spd, ms) },
                    onToggleVoice = {
                        if (isVoiceListening) vm.voiceEngine.stopListening()
                        else vm.voiceEngine.startListening(continuous = true)
                    },
                    aiTrackingState = aiTrackingState,
                    onToggleAiTracking = { vm.toggleAiTracking() },
                    onSetAiAspectMode = { vm.setAiAspectMode(it) },
                    onToggleAiPreviewStyle = { vm.toggleAiPreviewStyle() },
                    onToggleAiLensZoom = { vm.toggleAiLensZoom() },
                    onToggleAiFocusAssist = { vm.toggleAiFocusAssist() },
                    onToggleAiRecording = { vm.toggleAiRecording() },
                    aiExportProgress = aiExportProgress,
                    onPickVideoForAiExport = { mode ->
                        pendingExportMode = mode
                        aiVideoPicker.launch("video/*")
                    }
                )
                2 -> FileManagerScreen(
                    files = files,
                    selectedHandles = selectedHandles,
                    transferProgress = transferProgress,
                    onRefresh = { vm.loadFiles() },
                    onAutoImportClick = { vm.autoSwitchToFileTransferAndScan() },
                    onToggleSelect = { vm.toggleSelectFile(it) },
                    onSetSelected = { h, sel -> vm.setFileSelected(h, sel) },
                    onSelectAll = { vm.selectAllInCategory(it) },
                    onClearSelection = { vm.clearSelection() },
                    onDownloadSelected = { vm.downloadSelectedFiles() },
                    onRequestThumb = { vm.requestThumbnail(it) },
                    aiExportProgress = aiExportProgress,
                    onPickVideoForAiExport = { mode ->
                        pendingExportMode = mode
                        aiVideoPicker.launch("video/*")
                    }
                )
            }
        }
    }

    SiriWakeOverlay(
        visible = isWakeActive,
        promptText = assistantPrompt,
        heardText = lastHeard,
        amplitude = voiceAmplitude,
        onDismiss = { vm.voiceEngine.dismissWakeOverlay() }
    )
    }

    val targetTab = pendingTabSwitch
    if (targetTab != null) {
        AlertDialog(
            onDismissRequest = { pendingTabSwitch = null },
            title = { Text("Cancel File Transfer / Scan?") },
            text = {
                Text(
                    "SD card scan or file download is currently in progress. Cancel it and switch modes safely without freezing Wi-Fi?"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingTabSwitch = null
                    selectedTab = targetTab
                    if (targetTab == 1 && connectionState is ConnectionState.Connected) {
                        vm.cancelFileOperationsAndSwitchToLive()
                    } else {
                        vm.cancelFileOperations()
                    }
                }) {
                    Text("Yes, Cancel & Switch")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingTabSwitch = null }) {
                    Text("No, Keep Running")
                }
            }
        )
    }

    if (showExitDialog) {
        AlertDialog(
            onDismissRequest = { showExitDialog = false },
            title = { Text("Exit SonyLink Pro?") },
            text = {
                Text(
                    "Are you sure you want to exit SonyLink Pro? Your active camera Wi-Fi session will disconnect."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showExitDialog = false
                    vm.disconnect()
                    onExitApp()
                }) {
                    Text("Yes, Exit")
                }
            },
            dismissButton = {
                TextButton(onClick = { showExitDialog = false }) {
                    Text("No, Stay")
                }
            }
        )
    }
}
