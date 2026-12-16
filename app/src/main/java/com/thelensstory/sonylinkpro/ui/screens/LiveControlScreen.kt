package com.thelensstory.sonylinkpro.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thelensstory.sonylinkpro.model.CameraSettings
import com.thelensstory.sonylinkpro.ptpip.PtpIpClient
import com.thelensstory.sonylinkpro.ui.MechanicalTickSound
import com.thelensstory.sonylinkpro.ui.theme.CardDark
import com.thelensstory.sonylinkpro.ui.theme.RecRed
import com.thelensstory.sonylinkpro.ui.theme.SonyOrange
import kotlin.math.abs
import kotlin.math.roundToInt

private data class FnTileItem(
    val id: Int,
    val shortTitle: String,
    val value: String,
    val fullTitle: String,
    val description: String,
    val isAction: Boolean = false
)

private data class CustomActionOption(
    val id: String,
    val label: String,
    val detail: String,
    val ctrlCode: Int
)

private data class MenuSlideOption(
    val id: Int,
    val title: String,
    val desc: String,
    val value: String,
    val propCode: Int
)

private val SonyMenuRed = Color(0xFFB71C1C)
private val SonyMenuPurple = Color(0xFF6A1B9A)
private val SonyHudBg = Color(0xBB000000)
private val SonyYellow = Color(0xFFFFD54F)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveControlScreen(
    liveFrame: Bitmap?,
    settings: CameraSettings,
    isVoiceListening: Boolean,
    lastHeard: String,
    onClickPhoto: () -> Unit,
    onToggleVideo: () -> Unit,
    onStepIso: (Int) -> Unit,
    onStepShutter: (Int) -> Unit,
    onStepAperture: (Int) -> Unit,
    onSetMode: (String, Int) -> Unit,
    onSetWb: (String, Int) -> Unit,
    onToggleAutoSave: () -> Unit,
    onToggleGrid: () -> Unit,
    onStepProSetting: (String, Int, Int) -> Unit,
    onTriggerProAction: (String, Int) -> Unit,
    onZoomSpeed: (Int) -> Unit,
    onPulseZoom: (Int, Long) -> Unit,
    onToggleVoice: () -> Unit
) {
    // 0 = Full HUD + Grid, 1 = Full HUD (No Grid), 2 = Clean View
    var dispMode by remember { mutableIntStateOf(if (settings.showGrid) 0 else 1) }
    // null = hidden, 0 = Shutter (Tv), 1 = Aperture (Av), 2 = EV Comp, 3 = ISO, 4 = Zoom (W-T)
    var activeSliderPanel by remember { mutableStateOf<Int?>(null) }
    var currentZoomPreset by remember { mutableIntStateOf(1) } // 1 = 1x, 2 = 2x, 3 = 3x, 4 = 4x

    var showFnOverlay by remember { mutableStateOf(false) }
    var selectedFnIndex by remember { mutableIntStateOf(0) }
    var showSonyMenu by remember { mutableStateOf(false) }
    var menuTab by remember { mutableIntStateOf(0) }
    var activeMenuSlideId by remember { mutableStateOf<Int?>(null) }
    var showModePicker by remember { mutableStateOf(false) }
    var showButtonGuide by remember { mutableStateOf(false) }
    val tickSound = remember { MechanicalTickSound() }
    DisposableEffect(Unit) {
        onDispose { tickSound.release() }
    }

    val customOptions = remember {
        listOf(
            CustomActionOption("af_on", "AF-ON", "Half-shutter autofocus lock karta hai", PtpIpClient.CTRL_AF_ON),
            CustomActionOption("focus_mag", "Focus Mag", "Manual focus check ke liye screen zoom karta hai", PtpIpClient.CTRL_FOCUS_MAG),
            CustomActionOption("ae_lock", "AE Lock", "Exposure (brightness) lock karta hai", PtpIpClient.CTRL_AE_LOCK),
            CustomActionOption("awb_lock", "AWB Lock", "White Balance color tone lock karta hai", PtpIpClient.CTRL_AWB_LOCK),
            CustomActionOption("mf_near", "MF Near", "Manual focus ko paas laata hai", PtpIpClient.CTRL_MF_NEAR),
            CustomActionOption("mf_far", "MF Far", "Manual focus ko door le jaata hai", PtpIpClient.CTRL_MF_FAR),
            CustomActionOption("grid", "Grid", "Rule-of-Thirds square grid ON/OFF karta hai", -1)
        )
    }
    var selectedC1Index by remember { mutableIntStateOf(0) }
    val activeC1 = customOptions[selectedC1Index]

    val modeOptions = remember {
        listOf(
            Triple("M", PtpIpClient.MODE_M, "Manual Exposure — Shutter, Aperture, ISO sab aapke control me"),
            Triple("A", PtpIpClient.MODE_A, "Aperture Priority — Background blur (F-stop) set karein"),
            Triple("S", PtpIpClient.MODE_S, "Shutter Priority — Motion freeze ya blur ke liye"),
            Triple("P", PtpIpClient.MODE_P, "Program Auto — Camera exposure set kare, baaki aapka control"),
            Triple("iAuto", PtpIpClient.MODE_IAUTO, "Intelligent Auto — Camera khud best scene detect kare"),
            Triple("Movie", PtpIpClient.MODE_MOVIE_M, "Movie Mode — Video shooting ke liye dedicated mode"),
            Triple("S&Q", PtpIpClient.MODE_SQ, "Slow & Quick Motion — Slow-mo / Fast-mo video mode")
        )
    }

    val wbOptions = remember {
        listOf(
            "AWB" to 0x0002,
            "Daylight" to 0x0004,
            "Cloudy" to 0x8010,
            "Shade" to 0x8011,
            "Tungsten" to 0x0006
        )
    }

    val fnTiles = listOf(
        FnTileItem(0, "Drive", settings.driveMode, "Drive Mode", "Single shot, Continuous burst ya Self-timer"),
        FnTileItem(1, "Focus", settings.focusMode, "Focus Mode", "AF-C, AF-S, AF-A, DMF ya Manual Focus"),
        FnTileItem(2, "Mag", "Zoom", "Focus Magnifier", "Sharp focus check karne ke liye zoom trigger", isAction = true),
        FnTileItem(3, "EV", settings.exposureComp, "Exposure Comp.", "Photo/Video brightness +/- EV adjust"),
        FnTileItem(4, "ISO", settings.iso, "ISO Sensitivity", "Low-light brightness (ISO AUTO ya manual)"),
        FnTileItem(5, "Meter", settings.meteringMode, "Metering Mode", "Multi, Center ya Spot light metering"),
        FnTileItem(6, "Flash", settings.flashMode, "Flash Mode", "Fill-flash, Slow Sync, Rear Sync ya Off"),
        FnTileItem(7, "Kelvin", settings.colorTemp, "Color Temp (K)", "Warm ya Cool custom Kelvin White Balance"),
        FnTileItem(8, "WB", settings.whiteBalance, "White Balance", "AWB, Daylight, Shade, Cloudy, Tungsten"),
        FnTileItem(9, "DRO", settings.droMode, "DRO / Auto HDR", "Shadow aur highlight dynamic range balance"),
        FnTileItem(10, "Effect", settings.pictureEffect, "Picture Effect", "In-camera creative color/filter effects"),
        FnTileItem(11, "Mode", settings.shootingMode, "Shoot Mode", "M, A, S, P, iAuto, Movie aur S&Q switch")
    )

    val menuSlideItems = listOf(
        MenuSlideOption(0, "File Format", "RAW / JPEG quality", settings.fileFormat, PtpIpClient.PROP_FILE_FORMAT),
        MenuSlideOption(1, "JPEG Image Size", "L:24M / M:12M / S:6M", settings.imageSize, PtpIpClient.PROP_IMAGE_SIZE),
        MenuSlideOption(2, "Aspect Ratio", "3:2 / 16:9 / 1:1", settings.aspectRatio, PtpIpClient.PROP_ASPECT_RATIO),
        MenuSlideOption(3, "Drive Mode", "Single / Continuous / Timer", settings.driveMode, PtpIpClient.PROP_DRIVE_MODE),
        MenuSlideOption(4, "Focus Mode", "AF-C / AF-S / AF-A / DMF / MF", settings.focusMode, PtpIpClient.PROP_FOCUS_MODE),
        MenuSlideOption(5, "Exposure Comp.", "Brightness +/- EV", settings.exposureComp, PtpIpClient.PROP_EXPOSURE_COMP),
        MenuSlideOption(6, "Metering Mode", "Multi / Center / Spot", settings.meteringMode, PtpIpClient.PROP_METERING_MODE),
        MenuSlideOption(7, "DRO / Auto HDR", "Shadow-Highlight dynamic range", settings.droMode, PtpIpClient.PROP_DRO),
        MenuSlideOption(8, "Kelvin Color Temp", "Custom warm/cool WB (K)", settings.colorTemp, PtpIpClient.PROP_COLOR_TEMP),
        MenuSlideOption(9, "Picture Effect", "Creative camera color filters", settings.pictureEffect, PtpIpClient.PROP_PICTURE_EFFECT),
        MenuSlideOption(10, "Flash Mode", "Fill / Slow / Rear / Off", settings.flashMode, PtpIpClient.PROP_FLASH_MODE),
        MenuSlideOption(11, "Flash Comp.", "Flash power +/- EV", settings.flashComp, PtpIpClient.PROP_FLASH_COMP)
    )

    fun stepFnTile(tileIndex: Int, delta: Int) {
        when (tileIndex) {
            0 -> onStepProSetting("Drive Mode", PtpIpClient.PROP_DRIVE_MODE, delta)
            1 -> onStepProSetting("Focus Mode", PtpIpClient.PROP_FOCUS_MODE, delta)
            2 -> onTriggerProAction("Focus Mag", PtpIpClient.CTRL_FOCUS_MAG)
            3 -> onStepProSetting("EV", PtpIpClient.PROP_EXPOSURE_COMP, delta)
            4 -> onStepIso(delta)
            5 -> onStepProSetting("Metering", PtpIpClient.PROP_METERING_MODE, delta)
            6 -> onStepProSetting("Flash Mode", PtpIpClient.PROP_FLASH_MODE, delta)
            7 -> onStepProSetting("Kelvin WB", PtpIpClient.PROP_COLOR_TEMP, delta)
            8 -> {
                val curIdx = wbOptions.indexOfFirst { it.first.equals(settings.whiteBalance, ignoreCase = true) }
                val nextIdx = ((if (curIdx < 0) 0 else curIdx) + delta + wbOptions.size) % wbOptions.size
                onSetWb(wbOptions[nextIdx].first, wbOptions[nextIdx].second)
            }
            9 -> onStepProSetting("DRO / HDR", PtpIpClient.PROP_DRO, delta)
            10 -> onStepProSetting("Pic Effect", PtpIpClient.PROP_PICTURE_EFFECT, delta)
            11 -> {
                val curIdx = modeOptions.indexOfFirst { it.first.equals(settings.shootingMode, ignoreCase = true) }
                val nextIdx = ((if (curIdx < 0) 0 else curIdx) + delta + modeOptions.size) % modeOptions.size
                onSetMode(modeOptions[nextIdx].first, modeOptions[nextIdx].second)
            }
        }
    }

    fun selectZoomPreset(targetPreset: Int) {
        tickSound.playTick()
        if (targetPreset == 1) {
            currentZoomPreset = 1
            onPulseZoom(-7, 2000L)
        } else {
            val diff = targetPreset - currentZoomPreset
            currentZoomPreset = targetPreset
            when {
                diff > 0 -> onPulseZoom(6, (diff * 620L).coerceAtMost(2200L))
                diff < 0 -> onPulseZoom(-6, (-diff * 620L).coerceAtMost(2200L))
                else -> onPulseZoom(5, 320L)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0C10))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // ============================================================
        // 1. SONY ZV-E10 AUTHENTIC CAMERA DISPLAY MONITOR (LIVE VIEW)
        // ============================================================
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, Color(0xFF262B36), RoundedCornerShape(10.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (liveFrame != null) {
                Image(
                    bitmap = liveFrame.asImageBitmap(),
                    contentDescription = "Sony ZV-E10 Live View",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Sony ZV-E10 Live View waiting...", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(settings.liveViewDebug, color = SonyOrange, fontSize = 11.sp)
                }
            }

            // Square Grid + Center Focus Frame (DISP Mode 0)
            if (dispMode == 0 && liveFrame != null) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val gridColor = Color(0x44FFFFFF)
                    drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1f)
                    drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1f)
                    drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1f)
                    drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1f)

                    val boxW = size.width * 0.16f
                    val boxH = size.height * 0.16f
                    val left = (size.width - boxW) / 2f
                    val top = (size.height - boxH) / 2f
                    val corner = 12f
                    val fColor = Color(0xAAFFFFFF)
                    drawLine(fColor, Offset(left, top), Offset(left + corner, top), 2f)
                    drawLine(fColor, Offset(left, top), Offset(left, top + corner), 2f)
                    drawLine(fColor, Offset(left + boxW, top), Offset(left + boxW - corner, top), 2f)
                    drawLine(fColor, Offset(left + boxW, top), Offset(left + boxW, top + corner), 2f)
                    drawLine(fColor, Offset(left, top + boxH), Offset(left + corner, top + boxH), 2f)
                    drawLine(fColor, Offset(left, top + boxH), Offset(left, top + boxH - corner), 2f)
                    drawLine(fColor, Offset(left + boxW, top + boxH), Offset(left + boxW - corner, top + boxH), 2f)
                    drawLine(fColor, Offset(left + boxW, top + boxH), Offset(left + boxW, top + boxH - corner), 2f)
                }
            }

            // TOP SONY CAMERA HUD BAR
            if (dispMode != 2) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(SonyHudBg)
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(SonyOrange)
                                .clickable { showModePicker = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(settings.shootingMode, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        if (settings.isRecording) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(RecRed))
                                Text("REC", color = RecRed, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        } else {
                            Text(settings.focusMode, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        HudBadge(settings.aspectRatio)
                        HudBadge(settings.imageSize)
                        HudBadge(settings.fileFormat)
                        Icon(Icons.Default.Wifi, contentDescription = "Wi-Fi", tint = Color(0xFF22C55E), modifier = Modifier.size(13.dp))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (settings.autoSaveShots) Color(0xFF14532D) else Color(0xFF374151))
                                .clickable { onToggleAutoSave() }
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (settings.autoSaveShots) "SAVE" else "OFF",
                                color = if (settings.autoSaveShots) Color(0xFF4ADE80) else Color(0xFF9CA3AF),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        val battColor = when {
                            settings.batteryPercent in 0..20 -> RecRed
                            settings.batteryPercent in 21..45 -> SonyYellow
                            else -> Color(0xFF22C55E)
                        }
                        Text(
                            text = if (settings.batteryPercent >= 0) "${settings.batteryPercent}%" else "--%",
                            color = battColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else if (settings.isRecording) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(SonyHudBg, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(RecRed))
                    Text("REC", color = RecRed, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }

            // BOTTOM SONY EXPOSURE BAR OR 2x6 Fn OVERLAY WITH TOUCH-SLIDE BAR!
            if (showFnOverlay) {
                val activeTile = fnTiles[selectedFnIndex]
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xEB0B0D12))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(activeTile.fullTitle, color = SonyYellow, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(activeTile.description, color = Color(0xFFD1D5DB), fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { showFnOverlay = false }, modifier = Modifier.size(26.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close Fn", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        fnTiles.subList(0, 6).forEach { tile ->
                            FnGridCell(tile, selectedFnIndex == tile.id, { selectedFnIndex = tile.id }, Modifier.weight(1f))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        fnTiles.subList(6, 12).forEach { tile ->
                            FnGridCell(tile, selectedFnIndex == tile.id, { selectedFnIndex = tile.id }, Modifier.weight(1f))
                        }
                    }

                    if (activeTile.isAction) {
                        Button(
                            onClick = { stepFnTile(activeTile.id, 1) },
                            colors = ButtonDefaults.buttonColors(containerColor = SonyOrange),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth().height(34.dp)
                        ) {
                            Text("Tap to Trigger ${activeTile.fullTitle}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        SonyTouchSlideBar(
                            label = activeTile.fullTitle,
                            currentValue = activeTile.value,
                            tickSound = tickSound,
                            onStep = { delta -> stepFnTile(activeTile.id, delta) }
                        )
                    }
                }
            } else if (dispMode != 2) {
                // Authentic Sony ZV-E10 Bottom Exposure Bar — Tap any readout to open Slide Bar!
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(SonyHudBg)
                        .padding(horizontal = 4.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExposureReadoutChip("Tv", settings.shutterSpeed, activeSliderPanel == 0, {
                        activeSliderPanel = if (activeSliderPanel == 0) null else 0
                    }, Modifier.weight(1f))
                    ExposureReadoutChip("Av", settings.aperture, activeSliderPanel == 1, {
                        activeSliderPanel = if (activeSliderPanel == 1) null else 1
                    }, Modifier.weight(1f))
                    ExposureReadoutChip("EV", settings.exposureComp, activeSliderPanel == 2, {
                        activeSliderPanel = if (activeSliderPanel == 2) null else 2
                    }, Modifier.weight(1f))
                    ExposureReadoutChip("ISO", settings.iso, activeSliderPanel == 3, {
                        activeSliderPanel = if (activeSliderPanel == 3) null else 3
                    }, Modifier.weight(1f))
                    ExposureReadoutChip("ZOOM", "${currentZoomPreset}x", activeSliderPanel == 4, {
                        activeSliderPanel = if (activeSliderPanel == 4) null else 4
                    }, Modifier.weight(1f))
                }
            }

            if (settings.isCapturing) {
                CircularProgressIndicator(color = SonyOrange)
            }
        }

        // ============================================================
        // 2. TOUCH-SLIDE BAR PANEL (Opens smoothly when any button/readout is tapped!)
        // ============================================================
        val panel = activeSliderPanel
        if (panel != null && !showFnOverlay) {
            if (panel == 4) {
                // POWER ZOOM BAR: Free W — T Slide + Quick 1x / 2x / 3x / 4x Presets
                SonyPowerZoomBar(
                    currentPreset = currentZoomPreset,
                    onSelectPreset = { selectZoomPreset(it) },
                    onFreeZoomSpeed = { onZoomSpeed(it) },
                    onClose = { activeSliderPanel = null }
                )
            } else {
                val slideLabel = when (panel) {
                    0 -> "SHUTTER (Tv)"
                    1 -> "APERTURE (Av)"
                    2 -> "EXP COMP (EV)"
                    else -> "ISO SENSITIVITY"
                }
                val slideValue = when (panel) {
                    0 -> settings.shutterSpeed
                    1 -> settings.aperture
                    2 -> settings.exposureComp
                    else -> "ISO ${settings.iso}"
                }
                val scaleLabels = when (panel) {
                    0 -> listOf("1/4000", "1/2000", "1/1000", "1/500", "1/250", "1/160", "1/125", "1/100", "1/60", "1/50", "1/30", "1/15", "1/8", "1/4", "1s")
                    1 -> listOf("f/1.4", "f/1.8", "f/2.0", "f/2.8", "f/3.5", "f/4.0", "f/5.6", "f/8.0", "f/11", "f/16", "f/22")
                    2 -> listOf("-3.0", "-2.0", "-1.3", "-1.0", "-0.7", "-0.3", "0.0", "+0.3", "+0.7", "+1.0", "+1.3", "+2.0", "+3.0")
                    else -> listOf("AUTO", "100", "200", "400", "800", "1600", "3200", "6400", "12800", "25600")
                }
                SonyTouchSlideBar(
                    label = slideLabel,
                    currentValue = slideValue,
                    scaleLabels = scaleLabels,
                    tickSound = tickSound,
                    onClose = { activeSliderPanel = null },
                    onStep = { delta ->
                        when (panel) {
                            0 -> onStepShutter(delta)
                            1 -> onStepAperture(delta)
                            2 -> onStepProSetting("EV", PtpIpClient.PROP_EXPOSURE_COMP, delta)
                            else -> onStepIso(delta)
                        }
                    }
                )
            }
        } else if (!showFnOverlay) {
            // Compact Quick Zoom + Slide Hint Strip (always 1-tap accessible!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(CardDark)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("ZOOM", color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    listOf(1, 2, 3, 4).forEach { z ->
                        val active = currentZoomPreset == z
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) SonyOrange else Color(0xFF1F2430))
                                .clickable { selectZoomPreset(z) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text("${z}x", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF1F2430))
                        .border(1.dp, SonyOrange, RoundedCornerShape(6.dp))
                        .clickable { activeSliderPanel = 4 }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("W ◀ Free ▶ T", color = SonyOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // ============================================================
        // 3. SONY ZV-E10 REAR CAMERA BUTTONS (MENU | Fn | DISP | MODE | ?)
        // ============================================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CameraHardButton("MENU", "Settings", showSonyMenu, SonyMenuRed, { showSonyMenu = true }, Modifier.weight(1f))
            CameraHardButton("Fn", "12 Slide", showFnOverlay, SonyOrange, { showFnOverlay = !showFnOverlay }, Modifier.weight(1f))
            CameraHardButton(
                title = "DISP",
                subtitle = when (dispMode) {
                    0 -> "Grid+HUD"
                    1 -> "HUD Only"
                    else -> "Clean"
                },
                active = dispMode == 0,
                accentColor = Color(0xFF2563EB),
                onClick = {
                    dispMode = (dispMode + 1) % 3
                    if ((dispMode == 0) != settings.showGrid) onToggleGrid()
                },
                modifier = Modifier.weight(1f)
            )
            CameraHardButton("MODE", settings.shootingMode, showModePicker, SonyOrange, { showModePicker = true }, Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A1E28))
                    .border(1.dp, Color(0xFF333B4D), RoundedCornerShape(10.dp))
                    .clickable { showButtonGuide = true },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.HelpOutline, contentDescription = "Button Guide", tint = SonyYellow, modifier = Modifier.size(18.dp))
                    Text("Guide", color = Color(0xFFD1D5DB), fontSize = 8.sp)
                }
            }
        }

        // ============================================================
        // 4. SONY ZV-E10 TOP DECK (C1 Custom | SHUTTER | REC | AI Voice)
        // ============================================================
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF202532))
                        .border(1.5.dp, SonyOrange, CircleShape)
                        .clickable {
                            if (activeC1.ctrlCode == -1) {
                                dispMode = if (dispMode == 0) 1 else 0
                                onToggleGrid()
                            } else {
                                onTriggerProAction("C1: ${activeC1.label}", activeC1.ctrlCode)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("C1", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                }
                Text(activeC1.label, color = SonyOrange, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(if (settings.isCapturing) Color.Gray else Color.White)
                        .border(3.dp, Color(0xFF374151), CircleShape)
                        .clickable(enabled = !settings.isCapturing) { onClickPhoto() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "Shutter", tint = Color.Black, modifier = Modifier.size(26.dp))
                }
                Text("Shutter", color = Color(0xFFD1D5DB), fontSize = 9.sp)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(if (settings.isRecording) Color(0xFF2A303D) else RecRed)
                        .border(3.dp, if (settings.isRecording) RecRed else Color(0xFF7F1D1D), CircleShape)
                        .clickable { onToggleVideo() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (settings.isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                        contentDescription = "REC",
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Text(if (settings.isRecording) "STOP" else "REC", color = RecRed, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(if (isVoiceListening) SonyOrange else Color(0xFF202532))
                        .border(1.5.dp, if (isVoiceListening) Color.White else Color(0xFF3A4254), CircleShape)
                        .clickable { onToggleVoice() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isVoiceListening) Icons.Default.Mic else Icons.Default.MicOff,
                        contentDescription = "Hey Sony AI",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(if (isVoiceListening) "AI ON" else "Hey Sony", color = Color(0xFFD1D5DB), fontSize = 9.sp)
            }
        }
    }

    // ============================================================
    // 5. SONY ZV-E10 TABBED MENU (TAP ANY SETTING -> TOUCH-SLIDE BAR!)
    // ============================================================
    if (showSonyMenu) {
        ModalBottomSheet(
            onDismissRequest = { showSonyMenu = false },
            containerColor = Color(0xFF101218)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { menuTab = 0 },
                        colors = ButtonDefaults.buttonColors(containerColor = if (menuTab == 0) SonyMenuRed else Color(0xFF1F2430)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Camera 1 (Shoot)", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    Button(
                        onClick = { menuTab = 1 },
                        colors = ButtonDefaults.buttonColors(containerColor = if (menuTab == 1) SonyMenuPurple else Color(0xFF1F2430)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) { Text("Camera 2 (C1 & AF)", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }

                if (menuTab == 0) {
                    Text(
                        "Kisi bhi setting par tap karein — slide bar khul jayega!",
                        color = Color(0xFFF87171),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    menuSlideItems.forEach { item ->
                        val isOpen = activeMenuSlideId == item.id
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isOpen) Color(0xFF1E1B24) else Color(0xFF171A22))
                                .border(1.dp, if (isOpen) SonyOrange else Color(0xFF262B36), RoundedCornerShape(8.dp))
                                .clickable { activeMenuSlideId = if (isOpen) null else item.id }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(item.desc, color = Color(0xFF9CA3AF), fontSize = 10.sp)
                                }
                                Text(item.value, color = SonyYellow, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            if (isOpen) {
                                SonyTouchSlideBar(
                                    label = item.title,
                                    currentValue = item.value,
                                    tickSound = tickSound,
                                    onStep = { delta -> onStepProSetting(item.title, item.propCode, delta) }
                                )
                            }
                        }
                    }

                    Text("White Balance Preset", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(wbOptions) { (label, code) ->
                            FilterChip(
                                selected = settings.whiteBalance == label,
                                onClick = { onSetWb(label, code) },
                                label = { Text(label, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = SonyOrange,
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                } else {
                    Text(
                        "Custom Button (C1) — Apni Pasand ka Shortcut Set Karein",
                        color = Color(0xFFD8B4FE),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    customOptions.forEachIndexed { index, opt ->
                        val isPicked = selectedC1Index == index
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isPicked) Color(0xFF2D1B4E) else Color(0xFF171A22))
                                .border(1.dp, if (isPicked) SonyOrange else Color(0xFF262B36), RoundedCornerShape(8.dp))
                                .clickable { selectedC1Index = index }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("C1 -> ${opt.label}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(opt.detail, color = Color(0xFF9CA3AF), fontSize = 11.sp)
                            }
                            if (isPicked) Text("ACTIVE", color = SonyOrange, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("Direct Focus & Lock Controls", color = SonyOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { onTriggerProAction("AF-ON", PtpIpClient.CTRL_AF_ON) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)), modifier = Modifier.weight(1f)) { Text("AF-ON", fontSize = 11.sp) }
                        Button(onClick = { onTriggerProAction("MF Near", PtpIpClient.CTRL_MF_NEAR) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)), modifier = Modifier.weight(1f)) { Text("MF Near", fontSize = 11.sp) }
                        Button(onClick = { onTriggerProAction("MF Far", PtpIpClient.CTRL_MF_FAR) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)), modifier = Modifier.weight(1f)) { Text("MF Far", fontSize = 11.sp) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { onTriggerProAction("Focus Mag", PtpIpClient.CTRL_FOCUS_MAG) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)), modifier = Modifier.weight(1f)) { Text("Mag Zoom", fontSize = 11.sp) }
                        Button(onClick = { onTriggerProAction("AE Lock", PtpIpClient.CTRL_AE_LOCK) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)), modifier = Modifier.weight(1f)) { Text("AE Lock", fontSize = 11.sp) }
                        Button(onClick = { onTriggerProAction("AWB Lock", PtpIpClient.CTRL_AWB_LOCK) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)), modifier = Modifier.weight(1f)) { Text("AWB Lock", fontSize = 11.sp) }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // ============================================================
    // 6. SONY ZV-E10 MODE SWITCHER SHEET
    // ============================================================
    if (showModePicker) {
        ModalBottomSheet(
            onDismissRequest = { showModePicker = false },
            containerColor = Color(0xFF101218)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Shoot Mode Switch (Photo / Movie / S&Q)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                modeOptions.forEach { (label, code, desc) ->
                    val isSelected = settings.shootingMode.equals(label, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) Color(0xFF2A180D) else Color(0xFF171A22))
                            .border(1.dp, if (isSelected) SonyOrange else Color(0xFF262B36), RoundedCornerShape(10.dp))
                            .clickable {
                                onSetMode(label, code)
                                showModePicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier.width(52.dp).clip(RoundedCornerShape(6.dp)).background(if (isSelected) SonyOrange else Color(0xFF262B36)).padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(label, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp) }
                        Text(desc, color = Color(0xFFD1D5DB), fontSize = 11.sp, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // ============================================================
    // 7. BUTTON GUIDE DIALOG
    // ============================================================
    if (showButtonGuide) {
        AlertDialog(
            onDismissRequest = { showButtonGuide = false },
            containerColor = Color(0xFF14171F),
            title = { Text("Sony ZV-E10 Button Guide", color = SonyYellow, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GuideRow("Touch-Slide System", "Tv, Av, EV, ISO, Fn ya MENU ki kisi bhi setting pe tap karein — slide bar khulega, finger left/right slide karke smoothly change karein!")
                    GuideRow("ZOOM (W-T & 1x-4x)", "1x/2x/3x/4x presets se instant zoom ya 'W ◀ Free ▶ T' bar slide karke PZ lens ko smooth zoom in/out karein.")
                    GuideRow("MENU", "Camera 1 (saare working Shoot/Quality/WB/Flash controls slide bar ke saath) aur Camera 2 (C1 Custom Key + Focus Locks).")
                    GuideRow("Fn", "Exact Sony ZV-E10 2x6 Quick Menu overlay — har tile pe tap karke slide bar se turant badlein.")
                    GuideRow("DISP / MODE / C1", "DISP screen HUD/Grid cycle karta hai, MODE Photo/Movie/S&Q badalta hai, aur C1 aapka custom shortcut ('${activeC1.label}') hai.")
                    GuideRow("Back Button Protection", "Galti se back dabne par app band nahi hoga — pehle exit confirmation puchega.")
                }
            },
            confirmButton = {
                TextButton(onClick = { showButtonGuide = false }) {
                    Text("Samajh Gaya", color = SonyOrange, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

/**
 * Spring-loaded Sony Touch-Slide Bar: slide finger left/right to smoothly step any camera setting!
 * Re-centers automatically when you lift your finger so you can slide infinitely without +/- buttons.
 */
@Composable
private fun SonyTouchSlideBar(
    label: String,
    currentValue: String,
    scaleLabels: List<String> = emptyList(),
    tickSound: MechanicalTickSound? = null,
    onStep: (Int) -> Unit,
    onClose: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var visualShiftPx by remember(label) { mutableFloatStateOf(0f) }
    var dragAccumPx by remember(label) { mutableFloatStateOf(0f) }
    var lastStepTimeMs by remember(label) { mutableLongStateOf(0L) }
    var virtualIndexOffset by remember(label) { mutableIntStateOf(0) }

    // Find closest index in scaleLabels to show live neighboring numbers (e.g. 1/100 | 1/125 | 1/160)
    val cleanVal = currentValue.replace("ISO ", "").replace(" EV", "").trim()
    val matchedIdx = remember(cleanVal, scaleLabels) {
        if (scaleLabels.isEmpty()) -1
        else scaleLabels.indexOfFirst { it.equals(cleanVal, ignoreCase = true) || cleanVal.contains(it, ignoreCase = true) }
    }
    val centerIdx = if (scaleLabels.isNotEmpty()) {
        val baseIdx = if (matchedIdx >= 0) matchedIdx else (scaleLabels.size / 2)
        ((baseIdx + virtualIndexOffset) % scaleLabels.size + scaleLabels.size) % scaleLabels.size
    } else -1

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF12151E))
            .border(1.dp, SonyOrange, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF28190E))
                    .border(1.dp, SonyOrange, RoundedCornerShape(5.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(currentValue, color = SonyYellow, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
            }
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF9CA3AF), modifier = Modifier.size(14.dp))
                }
            } else {
                Text("◀ Slide ▶", color = SonyOrange, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }

        // LIVE MECHANICAL NUMBER RULER WHEEL (drag left/right -> numbers slide + tik-tik-tik gear click!)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0A0C10))
                .pointerInput(label) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            dragAccumPx = 0f
                            virtualIndexOffset = 0
                        },
                        onDragCancel = {
                            dragAccumPx = 0f
                            virtualIndexOffset = 0
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            visualShiftPx = (visualShiftPx + dragAmount) % 36f
                            dragAccumPx += dragAmount
                            val notchPx = 32f
                            if (abs(dragAccumPx) >= notchPx) {
                                val delta = if (dragAccumPx > 0f) -1 else 1
                                dragAccumPx -= if (dragAccumPx > 0f) notchPx else -notchPx
                                // Instant mechanical gear "tik-tik-tik" sound + haptic feedback!
                                tickSound?.playTick()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                virtualIndexOffset += delta
                                val now = System.currentTimeMillis()
                                if (now - lastStepTimeMs >= 95L) {
                                    lastStepTimeMs = now
                                    onStep(delta)
                                }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            // Precision scrolling ruler ticks + glowing orange center needle
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stepPx = 12f
                val midX = size.width / 2f
                var x = (visualShiftPx % stepPx)
                var tickIdx = 0
                while (x < size.width) {
                    val isMajor = tickIdx % 3 == 0
                    val topY = if (isMajor) size.height * 0.52f else size.height * 0.66f
                    drawLine(
                        color = if (isMajor) Color(0x99FFFFFF) else Color(0x44FFFFFF),
                        start = Offset(x, topY),
                        end = Offset(x, size.height - 3f),
                        strokeWidth = if (isMajor) 2f else 1.2f
                    )
                    x += stepPx
                    tickIdx++
                }
                // Center Sony Orange Needle
                drawLine(
                    color = SonyOrange,
                    start = Offset(midX, 0f),
                    end = Offset(midX, size.height),
                    strokeWidth = 3f
                )
            }

            // Live visible numbers along the top half of the ruler
            if (scaleLabels.isNotEmpty() && centerIdx >= 0) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(top = 3.dp, start = 6.dp, end = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (offset in -2..2) {
                        val idx = ((centerIdx + offset) % scaleLabels.size + scaleLabels.size) % scaleLabels.size
                        val isCenter = offset == 0
                        Text(
                            text = if (isCenter && matchedIdx >= 0) cleanVal else scaleLabels[idx],
                            color = if (isCenter) SonyOrange else Color(0xFF9CA3AF),
                            fontSize = if (isCenter) 11.sp else 9.sp,
                            fontWeight = if (isCenter) FontWeight.ExtraBold else FontWeight.Medium,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                Text(
                    text = "◀  $currentValue  ▶",
                    color = Color(0xFFE5E7EB),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 3.dp)
                )
            }
        }
    }
}

/**
 * Sony ZV-E10 Power Zoom Bar: Quick 1x / 2x / 3x / 4x presets + smooth Free W — T slider!
 */
@Composable
private fun SonyPowerZoomBar(
    currentPreset: Int,
    onSelectPreset: (Int) -> Unit,
    onFreeZoomSpeed: (Int) -> Unit,
    onClose: () -> Unit
) {
    var zoomSlider by remember { mutableFloatStateOf(0f) }
    var lastSentSpeed by remember { mutableIntStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF151923))
            .border(1.dp, SonyOrange, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("POWER ZOOM", color = SonyYellow, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                listOf(1, 2, 3, 4).forEach { z ->
                    val active = currentPreset == z
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (active) SonyOrange else Color(0xFF242B3A))
                            .clickable { onSelectPreset(z) }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text("${z}x", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            IconButton(onClick = {
                if (lastSentSpeed != 0) {
                    lastSentSpeed = 0
                    onFreeZoomSpeed(0)
                }
                onClose()
            }, modifier = Modifier.size(22.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Close Zoom", tint = Color(0xFF9CA3AF), modifier = Modifier.size(14.dp))
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("W", color = SonyOrange, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
            Slider(
                value = zoomSlider,
                onValueChange = { v ->
                    zoomSlider = v
                    val spd = v.roundToInt().coerceIn(-7, 7)
                    if (spd != lastSentSpeed) {
                        lastSentSpeed = spd
                        onFreeZoomSpeed(spd)
                    }
                },
                onValueChangeFinished = {
                    zoomSlider = 0f
                    lastSentSpeed = 0
                    onFreeZoomSpeed(0)
                },
                valueRange = -7f..7f,
                colors = SliderDefaults.colors(
                    thumbColor = SonyOrange,
                    activeTrackColor = SonyOrange,
                    inactiveTrackColor = Color(0xFF2D3548)
                ),
                modifier = Modifier.weight(1f).height(30.dp)
            )
            Text("T", color = SonyOrange, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
        }
    }
}

@Composable
private fun HudBadge(text: String) {
    if (text == "--" || text.isBlank()) return
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0x55FFFFFF))
            .padding(horizontal = 4.dp, vertical = 1.dp)
    ) {
        Text(text, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ExposureReadoutChip(
    label: String,
    value: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) Color(0x33FF6D00) else Color.Transparent)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) SonyOrange else Color.Transparent,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable { onClick() }
            .padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = if (selected) SonyOrange else Color(0xFF9CA3AF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun FnGridCell(
    tile: FnTileItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) SonyOrange else Color(0xCC222630))
            .border(1.dp, if (selected) Color.White else Color(0xFF4B5563), RoundedCornerShape(4.dp))
            .clickable { onClick() }
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(tile.shortTitle, color = if (selected) Color.White else Color(0xFFD1D5DB), fontSize = 8.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(tile.value, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CameraHardButton(
    title: String,
    subtitle: String,
    active: Boolean,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accentColor else Color(0xFF1A1E28))
            .border(1.dp, if (active) Color.White else Color(0xFF333B4D), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        Text(subtitle, color = if (active) Color.White else Color(0xFF9CA3AF), fontSize = 8.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun GuideRow(buttonName: String, detail: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(buttonName, color = SonyOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text(detail, color = Color(0xFFE5E7EB), fontSize = 11.sp)
    }
}
