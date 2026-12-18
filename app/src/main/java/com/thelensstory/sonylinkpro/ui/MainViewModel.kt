package com.thelensstory.sonylinkpro.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import com.thelensstory.sonylinkpro.ai.AiReframeRecorder
import com.thelensstory.sonylinkpro.ai.AiVideoExporter
import com.thelensstory.sonylinkpro.ai.AiSubjectTracker
import com.thelensstory.sonylinkpro.ai.AiTrackingState
import com.thelensstory.sonylinkpro.ai.TrackingAspectMode
import com.thelensstory.sonylinkpro.model.*
import com.thelensstory.sonylinkpro.ptpip.PtpIpClient
import com.thelensstory.sonylinkpro.service.TransferKeepAliveService
import com.thelensstory.sonylinkpro.storage.MediaSaver
import com.thelensstory.sonylinkpro.voice.HeySonyVoiceEngine
import com.thelensstory.sonylinkpro.voice.VoiceCommand
import com.thelensstory.sonylinkpro.wifi.SonyWifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val ptpClient = PtpIpClient()
    private val wifiManager = SonyWifiManager(application)
    private val mediaSaver = MediaSaver(application)

    val voiceEngine = HeySonyVoiceEngine(application) { cmd -> handleVoiceCommand(cmd) }

    private val aiReframeRecorder = AiReframeRecorder(application)
    private val aiVideoExporter = AiVideoExporter(application)
    private val _aiExportProgress = MutableStateFlow(AiExportProgress())
    val aiExportProgress: StateFlow<AiExportProgress> = _aiExportProgress
    var onVoiceOpenFileTransfer: (() -> Unit)? = null
    val aiTracker = AiSubjectTracker(
        onLensZoomCommand = { speed -> setZoomSpeed(speed) },
        onAutoFocusAssist = {
            if (!_cameraSettings.value.isCapturing) {
                viewModelScope.launch {
                    ptpClient.triggerControlButton(PtpIpClient.CTRL_AF_ON, holdMs = 120L)
                }
            }
        }
    )
    val aiTrackingState: StateFlow<AiTrackingState> = aiTracker.state

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState

    private val _liveViewFrame = MutableStateFlow<Bitmap?>(null)
    val liveViewFrame: StateFlow<Bitmap?> = _liveViewFrame

    private val _cameraSettings = MutableStateFlow(CameraSettings())
    val cameraSettings: StateFlow<CameraSettings> = _cameraSettings

    private val _files = MutableStateFlow<List<CameraFile>>(emptyList())
    val files: StateFlow<List<CameraFile>> = _files

    private val _selectedHandles = MutableStateFlow<Set<Int>>(emptySet())
    val selectedHandles: StateFlow<Set<Int>> = _selectedHandles

    private val _transferProgress = MutableStateFlow(TransferProgress())
    val transferProgress: StateFlow<TransferProgress> = _transferProgress

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning

    private var liveViewJob: Job? = null
    private var scanJob: Job? = null
    private var downloadJob: Job? = null
    // Dedicated background scope so Android Activity pause/recreate never cancels active downloads
    private val bgTransferScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val thumbRequested = HashSet<Int>()
    private val thumbCache = java.util.concurrent.ConcurrentHashMap<Int, Bitmap>()

    fun connectDirectPtp(ip: String = "192.168.122.1", mode: CameraMode = CameraMode.REMOTE_SHOOT) {
        viewModelScope.launch {
            liveViewJob?.cancel()
            ptpClient.cameraNetwork = wifiManager.activeCameraNetwork ?: wifiManager.findActiveWifiNetwork()
            _connectionState.value = ConnectionState.ConnectingPtp(ip)
            val res = ptpClient.connect(ip, mode)
            res.fold(
                onSuccess = { name ->
                    _connectionState.value = ConnectionState.Connected(name, ip, mode)
                    TransferKeepAliveService.startOrUpdate(
                        getApplication(),
                        "SonyLink Pro Connected",
                        "Camera Wi-Fi active in background ($ip)"
                    )
                    if (mode == CameraMode.REMOTE_SHOOT) {
                        refreshCameraStatus()
                        startLiveView()
                    } else {
                        loadFilesInternal()
                    }
                },
                onFailure = { e ->
                    _connectionState.value = ConnectionState.Error(
                        "Connection failed: ${e.message ?: "Check camera Wi-Fi"}"
                    )
                }
            )
        }
    }

    fun connectWithWifi(ssid: String, password: String, ip: String, mode: CameraMode) {
        _connectionState.value = ConnectionState.ConnectingWifi(ssid.ifEmpty { "Sony Camera Wi-Fi" })
        wifiManager.connectToCameraWifi(
            ssid = ssid,
            password = password,
            onConnected = { net ->
                ptpClient.cameraNetwork = net ?: wifiManager.findActiveWifiNetwork()
                connectDirectPtp(ip, mode)
            },
            onFailed = { err -> _connectionState.value = ConnectionState.Error(err) }
        )
    }

    /**
     * Auto-switches the connected Sony ZV-E10 into Wireless Data Transfer mode (0x9210 + 0x9212)
     * and loads all SD card photos, RAWs, and videos — just like Sony's official app!
     */
    fun autoSwitchToFileTransferAndScan() {
        ptpClient.cancelScanRequested = true
        scanJob?.cancel()
        stopAiTrackingAndRecorder()
        scanJob = viewModelScope.launch {
            liveViewJob?.cancel()
            _statusBanner.value = "Switching camera to Wireless File Transfer mode..."
            val sw = ptpClient.switchFunctionMode(CameraMode.FILE_TRANSFER)
            if (sw.isFailure) {
                val recon = ptpClient.connect(ptpClient.connectedIp, CameraMode.FILE_TRANSFER)
                if (recon.isFailure) {
                    _statusBanner.value = "Switch error: ${recon.exceptionOrNull()?.message}"
                    return@launch
                }
            }
            _connectionState.value = ConnectionState.Connected(
                "Sony Camera (${ptpClient.connectedIp})",
                ptpClient.connectedIp,
                CameraMode.FILE_TRANSFER
            )
            loadFilesInternal()
        }
    }

    /**
     * Auto-switches back from File Transfer mode to Live Control & AI mode when user returns to Live tab!
     */
    fun autoSwitchToLiveControl() {
        if (!ptpClient.isConnected || ptpClient.activeMode == CameraMode.REMOTE_SHOOT) return
        viewModelScope.launch {
            val sw = ptpClient.switchFunctionMode(CameraMode.REMOTE_SHOOT)
            if (sw.isFailure) {
                ptpClient.connect(ptpClient.connectedIp, CameraMode.REMOTE_SHOOT)
            }
            if (ptpClient.isConnected) {
                _connectionState.value = ConnectionState.Connected(
                    "Sony Camera (${ptpClient.connectedIp})",
                    ptpClient.connectedIp,
                    CameraMode.REMOTE_SHOOT
                )
                refreshCameraStatus()
                startLiveView()
            }
        }
    }

    fun disconnect() {
        stopAiTrackingAndRecorder()
        liveViewJob?.cancel()
        viewModelScope.launch {
            TransferKeepAliveService.stop(getApplication())
            ptpClient.disconnect()
            ptpClient.cameraNetwork = null
        wifiManager.releaseNetwork()
            _connectionState.value = ConnectionState.Disconnected
            _liveViewFrame.value = null
        }
    }

    fun startLiveView() {
        liveViewJob?.cancel()
        liveViewJob = viewModelScope.launch {
            var tick = 0
            while (isActive && ptpClient.isConnected && ptpClient.activeMode == CameraMode.REMOTE_SHOOT) {
                if (!_cameraSettings.value.isCapturing) {
                    val lv = ptpClient.fetchLiveViewFrame()
                    if (lv.bitmap != null) {
                        _liveViewFrame.value = lv.bitmap
                        val trackState = aiTracker.state.value
                        if (trackState.enabled) {
                            aiTracker.processLiveFrame(lv.bitmap)
                            if (aiReframeRecorder.isRecording) {
                                aiReframeRecorder.encodeFrame(lv.bitmap, trackState.cropRectNorm)
                                val sec = aiReframeRecorder.elapsedSeconds()
                                if (sec != trackState.aiRecSeconds) {
                                    aiTracker.updateRecordingStatus(true, sec)
                                }
                            }
                        }
                    }
                    _cameraSettings.value = _cameraSettings.value.copy(liveViewDebug = lv.statusInfo)

                    if (tick % 45 == 0) {
                        val st = ptpClient.readCameraStatus()
                        if (st != null) applyCameraStatus(st)
                    }
                    tick++
                }
                delay(8)
            }
        }
    }

    private fun applyCameraStatus(st: com.thelensstory.sonylinkpro.ptpip.ParsedCameraStatus) {
        val cur = _cameraSettings.value
        _cameraSettings.value = cur.copy(
            shootingMode = st.shootingMode ?: cur.shootingMode,
            iso = st.iso ?: cur.iso,
            shutterSpeed = st.shutterSpeed ?: cur.shutterSpeed,
            aperture = st.aperture ?: cur.aperture,
            whiteBalance = st.whiteBalance ?: cur.whiteBalance,
            exposureComp = st.exposureComp ?: cur.exposureComp,
            batteryPercent = st.batteryPercent ?: cur.batteryPercent,
            fileFormat = st.fileFormat ?: cur.fileFormat,
            imageSize = st.imageSize ?: cur.imageSize,
            aspectRatio = st.aspectRatio ?: cur.aspectRatio,
            focusMode = st.focusMode ?: cur.focusMode,
            driveMode = st.driveMode ?: cur.driveMode,
            meteringMode = st.meteringMode ?: cur.meteringMode,
            droMode = st.droMode ?: cur.droMode,
            colorTemp = st.colorTemp ?: cur.colorTemp,
            flashMode = st.flashMode ?: cur.flashMode,
            flashComp = st.flashComp ?: cur.flashComp,
            pictureEffect = st.pictureEffect ?: cur.pictureEffect,
            isRecording = st.isRecording ?: cur.isRecording
        )
    }

    fun refreshCameraStatus() {
        viewModelScope.launch {
            val st = ptpClient.readCameraStatus()
            if (st != null) applyCameraStatus(st)
        }
    }

    fun toggleGrid() {
        _cameraSettings.value = _cameraSettings.value.copy(showGrid = !_cameraSettings.value.showGrid)
    }

    private var directSetJob: Job? = null

    fun getPropertyOptions(propCode: Int): List<Pair<Long, String>> = ptpClient.getPropertyOptions(propCode)

    fun setDirectProperty(propCode: Int, targetVal: Long, displayText: String) {
        // Instant 0ms optimistic UI update so slider feels buttery smooth!
        val cur = _cameraSettings.value
        _cameraSettings.value = when (propCode) {
            PtpIpClient.PROP_SHUTTER_SPEED -> cur.copy(shutterSpeed = displayText)
            PtpIpClient.PROP_APERTURE -> cur.copy(aperture = displayText)
            PtpIpClient.PROP_ISO -> cur.copy(iso = displayText)
            PtpIpClient.PROP_EXPOSURE_COMP -> cur.copy(exposureComp = displayText)
            PtpIpClient.PROP_WHITE_BALANCE -> cur.copy(whiteBalance = displayText)
            PtpIpClient.PROP_FOCUS_MODE -> cur.copy(focusMode = displayText)
            PtpIpClient.PROP_DRIVE_MODE -> cur.copy(driveMode = displayText)
            PtpIpClient.PROP_METERING_MODE -> cur.copy(meteringMode = displayText)
            PtpIpClient.PROP_DRO -> cur.copy(droMode = displayText)
            PtpIpClient.PROP_FLASH_MODE -> cur.copy(flashMode = displayText)
            PtpIpClient.PROP_FLASH_COMP -> cur.copy(flashComp = displayText)
            PtpIpClient.PROP_COLOR_TEMP -> cur.copy(colorTemp = displayText)
            PtpIpClient.PROP_FILE_FORMAT -> cur.copy(fileFormat = displayText)
            PtpIpClient.PROP_IMAGE_SIZE -> cur.copy(imageSize = displayText)
            PtpIpClient.PROP_ASPECT_RATIO -> cur.copy(aspectRatio = displayText)
            PtpIpClient.PROP_PICTURE_EFFECT -> cur.copy(pictureEffect = displayText)
            PtpIpClient.PROP_EXPOSURE_MODE -> cur.copy(shootingMode = displayText)
            else -> cur
        }
        directSetJob?.cancel()
        directSetJob = viewModelScope.launch {
            delay(45)
            ptpClient.setCameraSettingDirect(propCode, targetVal)
            delay(120)
            refreshCameraStatus()
        }
    }

    fun stepProSetting(label: String, propCode: Int, delta: Int) {
        viewModelScope.launch {
            val res = ptpClient.stepCameraSetting(propCode, delta)
            if (res.isFailure) _statusBanner.value = "$label: ${res.exceptionOrNull()?.message}"
            delay(180)
            refreshCameraStatus()
        }
    }

    fun triggerProAction(label: String, ctrlCode: Int) {
        viewModelScope.launch {
            val res = ptpClient.triggerControlButton(ctrlCode)
            _statusBanner.value = if (res.isSuccess) "$label triggered" else "$label failed"
            delay(180)
            refreshCameraStatus()
        }
    }

    fun setZoomSpeed(speed: Int) {
        viewModelScope.launch {
            ptpClient.setZoomOperation(speed)
        }
    }

    fun pulseZoom(speed: Int, durationMs: Long) {
        viewModelScope.launch {
            ptpClient.pulseZoom(speed, durationMs)
        }
    }

    fun clickPhoto() {
        if (_cameraSettings.value.isCapturing) return
        viewModelScope.launch {
            _cameraSettings.value = _cameraSettings.value.copy(isCapturing = true)
            _statusBanner.value = "Focusing & capturing..."
            val res = ptpClient.capturePhotoAndDrain()
            res.fold(
                onSuccess = { shot ->
                    if (shot != null) {
                        if (_cameraSettings.value.autoSaveShots) {
                            mediaSaver.saveCameraFile(shot.fileName, shot.category, shot.bytes)
                            _statusBanner.value = "Photo saved: ${shot.fileName}"
                        } else {
                            _statusBanner.value = "Photo captured!"
                        }
                    } else {
                        _statusBanner.value = "Shutter triggered"
                    }
                },
                onFailure = { e ->
                    _statusBanner.value = "Capture error: ${e.message}"
                }
            )
            _cameraSettings.value = _cameraSettings.value.copy(isCapturing = false)
        }
    }

    fun toggleAutoSaveShots() {
        _cameraSettings.value = _cameraSettings.value.copy(
            autoSaveShots = !_cameraSettings.value.autoSaveShots
        )
    }

    fun toggleVideoRecording() {
        viewModelScope.launch {
            val next = !_cameraSettings.value.isRecording
            val res = ptpClient.toggleVideoRecording()
            if (res.isSuccess) {
                _cameraSettings.value = _cameraSettings.value.copy(isRecording = next)
                _statusBanner.value = if (next) "Video Recording Started" else "Video Recording Stopped"
            } else {
                _statusBanner.value = "Video trigger failed"
            }
        }
    }

    fun changeShootingMode(label: String, modeCode: Int) {
        viewModelScope.launch {
            val res = ptpClient.setShootingMode(modeCode)
            res.fold(
                onSuccess = {
                    _cameraSettings.value = _cameraSettings.value.copy(shootingMode = label)
                    _statusBanner.value = "Mode: $label"
                    delay(350)
                    refreshCameraStatus()
                },
                onFailure = { e ->
                    _statusBanner.value = e.message ?: "Mode change failed"
                }
            )
        }
    }

    fun stepIso(delta: Int) {
        viewModelScope.launch {
            val res = ptpClient.stepCameraSetting(PtpIpClient.PROP_ISO, delta)
            if (res.isFailure) _statusBanner.value = "ISO: ${res.exceptionOrNull()?.message}"
            delay(150)
            refreshCameraStatus()
        }
    }

    fun stepShutter(delta: Int) {
        viewModelScope.launch {
            val res = ptpClient.stepCameraSetting(PtpIpClient.PROP_SHUTTER_SPEED, delta)
            if (res.isFailure) _statusBanner.value = "Shutter: ${res.exceptionOrNull()?.message}"
            delay(150)
            refreshCameraStatus()
        }
    }

    fun stepAperture(delta: Int) {
        viewModelScope.launch {
            val res = ptpClient.stepCameraSetting(PtpIpClient.PROP_APERTURE, delta)
            if (res.isFailure) _statusBanner.value = "Aperture: ${res.exceptionOrNull()?.message}"
            delay(150)
            refreshCameraStatus()
        }
    }

    fun setWhiteBalance(label: String, code: Int) {
        viewModelScope.launch {
            ptpClient.setWhiteBalance(code)
            _cameraSettings.value = _cameraSettings.value.copy(whiteBalance = label)
            delay(150)
            refreshCameraStatus()
        }
    }

    fun loadFiles() {
        if (ptpClient.activeMode != CameraMode.FILE_TRANSFER) {
            autoSwitchToFileTransferAndScan()
        } else {
            ptpClient.cancelScanRequested = true
            scanJob?.cancel()
            scanJob = viewModelScope.launch { loadFilesInternal() }
        }
    }

    private suspend fun loadFilesInternal() {
        liveViewJob?.cancel()
        thumbRequested.clear()
        thumbCache.clear()
        _files.value = emptyList()
        _isScanning.value = true
        _statusBanner.value = "Live loading SD card photos & videos..."
        try {
            val res = ptpClient.listCameraFiles(
                maxFiles = Int.MAX_VALUE,
                onScanProgress = { foundCount ->
                    _statusBanner.value = "Live loading... $foundCount files found"
                },
                onBatchLoaded = { batch ->
                    val merged = batch.map { f ->
                        val cached = thumbCache[f.objectHandle]
                        if (cached != null) f.copy(thumbnail = cached) else f
                    }
                    _files.value = merged
                }
            )
            res.fold(
                onSuccess = { list ->
                    val merged = list.map { f ->
                        val cached = thumbCache[f.objectHandle]
                        if (cached != null) f.copy(thumbnail = cached) else f
                    }
                    _files.value = merged
                    if (!ptpClient.cancelScanRequested) {
                        _statusBanner.value = "${merged.size} files loaded from SD card!"
                    }
                },
                onFailure = { e ->
                    if (!ptpClient.cancelScanRequested) {
                        _statusBanner.value = e.message ?: "SD card scan failed"
                    }
                }
            )
        } finally {
            _isScanning.value = false
        }
    }

    fun cancelFileOperations() {
        ptpClient.cancelScanRequested = true
        scanJob?.cancel()
        downloadJob?.cancel()
        _isScanning.value = false
        _transferProgress.value = TransferProgress(isTransferring = false)
        _statusBanner.value = "File transfer / scan cancelled."
    }

    fun cancelFileOperationsAndSwitchToLive() {
        ptpClient.cancelScanRequested = true
        scanJob?.cancel()
        downloadJob?.cancel()
        _isScanning.value = false
        _transferProgress.value = TransferProgress(isTransferring = false)
        viewModelScope.launch {
            delay(180)
            autoSwitchToLiveControl()
        }
    }

    fun requestThumbnail(handle: Int) {
        if (_transferProgress.value.isTransferring) return
        if (thumbCache.containsKey(handle)) return
        if (!thumbRequested.add(handle)) return
        viewModelScope.launch {
            val bmp = ptpClient.fetchThumbnail(handle)
            if (bmp != null) {
                thumbCache[handle] = bmp
                _files.value = _files.value.map {
                    if (it.objectHandle == handle) it.copy(thumbnail = bmp) else it
                }
            } else {
                thumbRequested.remove(handle)
            }
        }
    }

    fun toggleSelectFile(handle: Int) {
        val current = _selectedHandles.value.toMutableSet()
        if (current.contains(handle)) current.remove(handle) else current.add(handle)
        _selectedHandles.value = current
    }

    fun setFileSelected(handle: Int, selected: Boolean) {
        val current = _selectedHandles.value
        val already = current.contains(handle)
        if (selected && !already) {
            _selectedHandles.value = current + handle
        } else if (!selected && already) {
            _selectedHandles.value = current - handle
        }
    }

    fun selectAllInCategory(category: FileCategory) {
        val targets = _files.value
            .filter { category == FileCategory.ALL || it.category == category }
            .map { it.objectHandle }
            .toSet()
        _selectedHandles.value = targets
    }

    fun clearSelection() {
        _selectedHandles.value = emptySet()
    }

    fun downloadSelectedFiles() {
        val selected = _files.value.filter { _selectedHandles.value.contains(it.objectHandle) }
        if (selected.isEmpty()) return

        // Stop any running SD scan first so Sony never returns 0x200F Access_Denied
        ptpClient.cancelScanRequested = true
        scanJob?.cancel()
        _isScanning.value = false

        downloadJob?.cancel()
        downloadJob = bgTransferScope.launch {
            var savedCount = 0
            var failedCount = 0
            var lastError: String? = null
            try {
                _transferProgress.value = TransferProgress(isTransferring = true, totalCount = selected.size)
                for ((idx, file) in selected.withIndex()) {
                    _transferProgress.value = _transferProgress.value.copy(
                        currentFileName = file.fileName,
                        completedCount = savedCount + failedCount,
                        currentFileProgress = 0f
                    )
                    var lastNotifMs = 0L
                    TransferKeepAliveService.startOrUpdate(
                        getApplication(),
                        "Downloading (${idx + 1}/${selected.size})",
                        file.fileName,
                        0
                    )
                    var saveRes = mediaSaver.saveCameraFileStream(file.fileName, file.category) { outStream ->
                        ptpClient.downloadFileToStream(file.objectHandle, outStream) { prog ->
                            _transferProgress.value = _transferProgress.value.copy(currentFileProgress = prog)
                            val now = System.currentTimeMillis()
                            if (now - lastNotifMs >= 450L || prog >= 0.99f) {
                                lastNotifMs = now
                                val pct = (prog * 100f).toInt().coerceIn(0, 100)
                                TransferKeepAliveService.startOrUpdate(
                                    getApplication(),
                                    "Downloading (${idx + 1}/${selected.size}) — $pct%",
                                    file.fileName,
                                    pct
                                )
                            }
                        }
                    }
                    // Auto-reconnect & retry ONCE on Broken pipe / EOFException / Socket drop!
                    if (saveRes.isFailure) {
                        val errText = saveRes.exceptionOrNull()?.message ?: ""
                        val isSocketDrop = errText.contains("Broken pipe", ignoreCase = true) ||
                            errText.contains("EOF", ignoreCase = true) ||
                            errText.contains("Socket", ignoreCase = true) ||
                            errText.contains("reset", ignoreCase = true) ||
                            errText.contains("closed", ignoreCase = true) ||
                            errText.contains("disconnected", ignoreCase = true) ||
                            errText.contains("timed out", ignoreCase = true) ||
                            errText.contains("0x200f", ignoreCase = true)
                        if (isSocketDrop) {
                            TransferKeepAliveService.startOrUpdate(
                                getApplication(),
                                "Reconnecting camera Wi-Fi...",
                                file.fileName,
                                0
                            )
                            val recon = ptpClient.connect(ptpClient.connectedIp, CameraMode.FILE_TRANSFER)
                            if (recon.isSuccess) {
                                delay(250)
                                saveRes = mediaSaver.saveCameraFileStream(file.fileName, file.category) { outStream ->
                                    ptpClient.downloadFileToStream(file.objectHandle, outStream) { prog ->
                                        _transferProgress.value = _transferProgress.value.copy(currentFileProgress = prog)
                                        val now = System.currentTimeMillis()
                                        if (now - lastNotifMs >= 450L || prog >= 0.99f) {
                                            lastNotifMs = now
                                            val pct = (prog * 100f).toInt().coerceIn(0, 100)
                                            TransferKeepAliveService.startOrUpdate(
                                                getApplication(),
                                                "Downloading (${idx + 1}/${selected.size}) — $pct%",
                                                file.fileName,
                                                pct
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    saveRes.fold(
                        onSuccess = {
                            savedCount++
                            _files.value = _files.value.map {
                                if (it.objectHandle == file.objectHandle) it.copy(isDownloaded = true) else it
                            }
                        },
                        onFailure = { e ->
                            failedCount++
                            lastError = "${file.fileName}: ${e.message ?: "Transfer failed"}"
                        }
                    )
                }
                _statusBanner.value = when {
                    failedCount == 0 -> "Saved $savedCount files to your phone!"
                    savedCount > 0 -> "Saved $savedCount files, $failedCount failed ($lastError)"
                    else -> "Transfer failed: $lastError"
                }
            } catch (t: Throwable) {
                _statusBanner.value = "Transfer error: ${t.message ?: t.javaClass.simpleName}"
            } finally {
                _transferProgress.value = TransferProgress(isTransferring = false)
                _selectedHandles.value = emptySet()
                if (ptpClient.isConnected) {
                    TransferKeepAliveService.startOrUpdate(
                        getApplication(),
                        "SonyLink Pro Connected",
                        "Transfer complete ($savedCount saved). Camera Wi-Fi active."
                    )
                }
            }
        }
    }

    private fun handleVoiceCommand(cmd: VoiceCommand) {
        when (cmd) {
            VoiceCommand.ClickPhoto -> clickPhoto()
            VoiceCommand.StartVideo -> if (!_cameraSettings.value.isRecording) toggleVideoRecording()
            VoiceCommand.StopVideo -> if (_cameraSettings.value.isRecording) toggleVideoRecording()
            VoiceCommand.ZoomIn -> pulseZoom(6, 650L)
            VoiceCommand.ZoomOut -> pulseZoom(-6, 650L)
            VoiceCommand.SetMovieMode -> changeShootingMode("Movie", PtpIpClient.MODE_MOVIE_M)
            VoiceCommand.SetSqMode -> changeShootingMode("S&Q", PtpIpClient.MODE_SQ)
            VoiceCommand.SetPhotoMode -> changeShootingMode("M", PtpIpClient.MODE_M)
            VoiceCommand.OpenFileTransfer -> {
                viewModelScope.launch(Dispatchers.Main) {
                    onVoiceOpenFileTransfer?.invoke()
                }
            }
        }
    }

    fun exportAiReframedVideo(uri: Uri, aspectMode: TrackingAspectMode = aiTracker.state.value.aspectMode) {
        if (_aiExportProgress.value.isExporting) return
        viewModelScope.launch {
            _aiExportProgress.value = AiExportProgress(true, "Starting HD AI Reframe...", 0.02f)
            val res = aiVideoExporter.exportReframedVideo(uri, aspectMode) { stage, pct ->
                _aiExportProgress.value = AiExportProgress(true, stage, pct)
            }
            _aiExportProgress.value = AiExportProgress(false, "", 0f)
            res.fold(
                onSuccess = { name -> _statusBanner.value = "HD AI Video saved (Original Audio!): $name" },
                onFailure = { e -> _statusBanner.value = "AI Export error: ${e.message}" }
            )
        }
    }


    fun toggleAiTracking() {
        val next = !aiTracker.state.value.enabled
        if (!next) {
            stopAiTrackingAndRecorder()
            _statusBanner.value = "AI Subject Tracking OFF"
        } else {
            aiTracker.setEnabled(true)
            val modeName = aiTracker.state.value.aspectMode.shortLabel
            _statusBanner.value = "AI Tracking ON ($modeName)"
        }
    }

    fun setAiAspectMode(mode: TrackingAspectMode) {
        if (aiReframeRecorder.isRecording) {
            _statusBanner.value = "Stop AI REC before switching Shorts / Long aspect"
            return
        }
        aiTracker.setAspectMode(mode)
        _statusBanner.value = "AI Frame: ${mode.shortLabel}"
    }

    fun toggleAiPreviewStyle() {
        aiTracker.togglePreviewStyle()
    }

    fun toggleAiLensZoom() {
        aiTracker.toggleLensAutoZoom()
        val on = aiTracker.state.value.lensAutoZoomEnabled
        _statusBanner.value = if (on) "Lens Auto-Zoom ON (Sony Power Zoom)" else "Lens Auto-Zoom OFF (Digital Crop Only)"
    }

    fun toggleAiFocusAssist() {
        aiTracker.toggleAutoFocusAssist()
    }

    fun toggleAiRecording() {
        viewModelScope.launch(Dispatchers.IO) {
            if (aiReframeRecorder.isRecording) {
                val res = aiReframeRecorder.stopAndSaveToGallery()
                aiTracker.updateRecordingStatus(false, 0)
                res.fold(
                    onSuccess = { name -> _statusBanner.value = "Saved AI video to Gallery: $name" },
                    onFailure = { e -> _statusBanner.value = "AI REC error: ${e.message}" }
                )
            } else {
                if (!aiTracker.state.value.enabled) {
                    aiTracker.setEnabled(true)
                }
                val mode = aiTracker.state.value.aspectMode
                val res = aiReframeRecorder.start(mode)
                res.fold(
                    onSuccess = {
                        aiTracker.updateRecordingStatus(true, 0)
                        _statusBanner.value = "AI REC started (${mode.shortLabel}) — saving to Gallery"
                    },
                    onFailure = { e ->
                        aiTracker.updateRecordingStatus(false, 0)
                        _statusBanner.value = "Could not start AI REC: ${e.message}"
                    }
                )
            }
        }
    }

    fun stopAiTrackingAndRecorder() {
        if (aiReframeRecorder.isRecording) {
            viewModelScope.launch(Dispatchers.IO) {
                val res = aiReframeRecorder.stopAndSaveToGallery()
                aiTracker.updateRecordingStatus(false, 0)
                res.onSuccess { name -> _statusBanner.value = "Saved AI video: $name" }
            }
        }
        if (aiTracker.state.value.enabled) {
            aiTracker.setEnabled(false)
        } else {
            aiTracker.stopLensZoomImmediately()
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    override fun onCleared() {
        super.onCleared()
        TransferKeepAliveService.stop(getApplication())
        stopAiTrackingAndRecorder()
        aiTracker.release()
        aiVideoExporter.release()
        voiceEngine.stopListening()
        ptpClient.cameraNetwork = null
        wifiManager.releaseNetwork()
    }
}
