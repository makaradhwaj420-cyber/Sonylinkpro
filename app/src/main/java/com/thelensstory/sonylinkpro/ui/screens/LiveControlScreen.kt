package com.thelensstory.sonylinkpro.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowLeft
import androidx.compose.material.icons.filled.ArrowRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thelensstory.sonylinkpro.ai.AiSubjectTracker
import com.thelensstory.sonylinkpro.ai.AiTrackingState
import com.thelensstory.sonylinkpro.ai.TrackingAspectMode
import com.thelensstory.sonylinkpro.ai.TrackingPreviewStyle
import com.thelensstory.sonylinkpro.model.AiExportProgress
import com.thelensstory.sonylinkpro.model.CameraSettings
import com.thelensstory.sonylinkpro.ptpip.PtpIpClient
import com.thelensstory.sonylinkpro.ui.MechanicalTickSound
import com.thelensstory.sonylinkpro.ui.theme.CardDark
import com.thelensstory.sonylinkpro.ui.theme.RecRed
import com.thelensstory.sonylinkpro.ui.theme.SonyOrange
import kotlin.math.roundToInt

private data class FnTileItem(
    val id: Int,
    val shortTitle: String,
    val value: String,
    val fullTitle: String,
    val description: String,
    val propCode: Int,
    val isAction: Boolean = false,
    val isContinuousSlider: Boolean = false
)

private data class CustomActionOption(
    val id: String,
    val label: String,
    val detail: String,
    val ctrlCode: Int
)

private data class MenuOptionItem(
    val id: Int,
    val title: String,
    val desc: String,
    val value: String,
    val propCode: Int,
    val isSlider: Boolean = false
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
    onGetPropOptions: (Int) -> List<Pair<Long, String>>,
    onSetDirectProp: (Int, Long, String) -> Unit,
    onTriggerProAction: (String, Int) -> Unit,
    onZoomSpeed: (Int) -> Unit,
    onPulseZoom: (Int, Long) -> Unit,
    onToggleVoice: () -> Unit,
    aiTrackingState: AiTrackingState = AiTrackingState(),
    onToggleAiTracking: () -> Unit = {},
    onSetAiAspectMode: (TrackingAspectMode) -> Unit = {},
    onToggleAiPreviewStyle: () -> Unit = {},
    onToggleAiLensZoom: () -> Unit = {},
    onToggleAiFocusAssist: () -> Unit = {},
    onToggleAiRecording: () -> Unit = {},
    aiExportProgress: AiExportProgress = AiExportProgress(),
    onPickVideoForAiExport: (TrackingAspectMode) -> Unit = {}
) {
    // 0 = Full HUD + Grid, 1 = Full HUD (No Grid), 2 = Clean View
    var dispMode by remember { mutableIntStateOf(if (settings.showGrid) 0 else 1) }
    // Live View display rotation (0, 90, 180, 270 degrees)
    var liveRotation by remember { mutableIntStateOf(0) }
    // null = hidden, 0 = Shutter (Tv), 1 = Aperture (IRIS), 2 = EV Comp, 3 = ISO, 4 = Power Zoom
    var activeSliderPanel by remember { mutableStateOf<Int?>(null) }
    var currentZoomPreset by remember { mutableIntStateOf(1) }

    var showFnOverlay by remember { mutableStateOf(false) }
    var selectedFnIndex by remember { mutableIntStateOf(0) }
    var showSonyMenu by remember { mutableStateOf(false) }
    var menuTab by remember { mutableIntStateOf(0) }
    var activeMenuItemId by remember { mutableStateOf<Int?>(null) }
    var showModePicker by remember { mutableStateOf(false) }
    var showButtonGuide by remember { mutableStateOf(false) }
    var guideLang by remember { mutableStateOf("EN") }

    val tickSound = remember { MechanicalTickSound() }
    val haptic = LocalHapticFeedback.current
    DisposableEffect(Unit) {
        onDispose { tickSound.release() }
    }

    val customOptions = remember {
        listOf(
            CustomActionOption("af_on", "AF-ON", "Triggers half-shutter autofocus lock", PtpIpClient.CTRL_AF_ON),
            CustomActionOption("focus_mag", "Focus Mag", "Zooms display for critical manual focus check", PtpIpClient.CTRL_FOCUS_MAG),
            CustomActionOption("ae_lock", "AE Lock", "Locks current exposure brightness", PtpIpClient.CTRL_AE_LOCK),
            CustomActionOption("awb_lock", "AWB Lock", "Locks current White Balance color temperature", PtpIpClient.CTRL_AWB_LOCK),
            CustomActionOption("mf_near", "MF Near", "Steps manual focus closer", PtpIpClient.CTRL_MF_NEAR),
            CustomActionOption("mf_far", "MF Far", "Steps manual focus farther", PtpIpClient.CTRL_MF_FAR),
            CustomActionOption("grid", "Grid", "Toggles Rule-of-Thirds composition grid", -1)
        )
    }
    var selectedC1Index by remember { mutableIntStateOf(0) }
    val activeC1 = customOptions[selectedC1Index]

    val modeOptions = remember {
        listOf(
            Triple("M", PtpIpClient.MODE_M, "Manual Exposure — Full control over Shutter, Aperture, and ISO"),
            Triple("A", PtpIpClient.MODE_A, "Aperture Priority — Set F-stop for background blur (bokeh)"),
            Triple("S", PtpIpClient.MODE_S, "Shutter Priority — Control motion freeze or cinematic blur"),
            Triple("P", PtpIpClient.MODE_P, "Program Auto — Automatic exposure with manual overrides"),
            Triple("iAuto", PtpIpClient.MODE_IAUTO, "Intelligent Auto — Automatic scene recognition"),
            Triple("Movie", PtpIpClient.MODE_MOVIE_M, "Movie Mode — Dedicated video recording mode"),
            Triple("S&Q", PtpIpClient.MODE_SQ, "Slow & Quick Motion — Slow-motion / fast-motion video")
        )
    }

    val wbOptions = remember {
        listOf(
            0x0002L to "AWB",
            0x0004L to "Daylight",
            0x8011L to "Shade",
            0x8010L to "Cloudy",
            0x0006L to "Tungsten",
            0x0007L to "Flash",
            0x8012L to "Kelvin"
        )
    }

    val fnTiles = listOf(
        FnTileItem(0, "Drive", settings.driveMode, "Drive Mode", "Single shot, Continuous burst, or Self-timer", PtpIpClient.PROP_DRIVE_MODE),
        FnTileItem(1, "Focus", settings.focusMode, "Focus Mode", "AF-C, AF-S, AF-A, DMF, or Manual Focus", PtpIpClient.PROP_FOCUS_MODE),
        FnTileItem(2, "Mag", "Zoom", "Focus Magnifier", "Zooms Live View to verify sharp focus", -1, isAction = true),
        FnTileItem(3, "EV", settings.exposureComp, "Exposure Comp.", "Adjust exposure brightness (+/- EV)", PtpIpClient.PROP_EXPOSURE_COMP, isContinuousSlider = true),
        FnTileItem(4, "ISO", settings.iso, "ISO Sensitivity", "Sensor sensitivity (ISO AUTO or manual)", PtpIpClient.PROP_ISO, isContinuousSlider = true),
        FnTileItem(5, "Meter", settings.meteringMode, "Metering Mode", "Multi, Center, Spot, or Highlight metering", PtpIpClient.PROP_METERING_MODE),
        FnTileItem(6, "Flash", settings.flashMode, "Flash Mode", "Fill-Flash, Slow Sync, Rear Sync, or Off", PtpIpClient.PROP_FLASH_MODE),
        FnTileItem(7, "Kelvin", settings.colorTemp, "Color Temp (K)", "Custom Kelvin White Balance (warm/cool)", PtpIpClient.PROP_COLOR_TEMP, isContinuousSlider = true),
        FnTileItem(8, "WB", settings.whiteBalance, "White Balance", "AWB, Daylight, Shade, Cloudy, Tungsten, Kelvin", PtpIpClient.PROP_WHITE_BALANCE),
        FnTileItem(9, "DRO", settings.droMode, "D-Range Optimizer", "Shadow & highlight dynamic range / Auto HDR", PtpIpClient.PROP_DRO),
        FnTileItem(10, "Effect", settings.pictureEffect, "Picture Effect", "In-camera creative color effects", PtpIpClient.PROP_PICTURE_EFFECT),
        FnTileItem(11, "Mode", settings.shootingMode, "Shoot Mode", "Switch between M, A, S, P, iAuto, Movie, and S&Q", PtpIpClient.PROP_EXPOSURE_MODE)
    )

    val menuItems = listOf(
        MenuOptionItem(0, "File Format", "RAW / JPEG quality", settings.fileFormat, PtpIpClient.PROP_FILE_FORMAT),
        MenuOptionItem(1, "JPEG Image Size", "L: 24M / M: 12M / S: 6M", settings.imageSize, PtpIpClient.PROP_IMAGE_SIZE),
        MenuOptionItem(2, "Aspect Ratio", "3:2 / 16:9 / 4:3 / 1:1", settings.aspectRatio, PtpIpClient.PROP_ASPECT_RATIO),
        MenuOptionItem(3, "Drive Mode", "Single / Continuous / Self-Timer", settings.driveMode, PtpIpClient.PROP_DRIVE_MODE),
        MenuOptionItem(4, "Focus Mode", "AF-C / AF-S / AF-A / DMF / MF", settings.focusMode, PtpIpClient.PROP_FOCUS_MODE),
        MenuOptionItem(5, "Exposure Comp.", "Exposure brightness +/- EV", settings.exposureComp, PtpIpClient.PROP_EXPOSURE_COMP, isSlider = true),
        MenuOptionItem(6, "Metering Mode", "Multi / Center / Spot", settings.meteringMode, PtpIpClient.PROP_METERING_MODE),
        MenuOptionItem(7, "D-Range Optimizer", "DRO Auto / Lv1-5 / Auto HDR", settings.droMode, PtpIpClient.PROP_DRO),
        MenuOptionItem(8, "White Balance", "AWB / Daylight / Shade / Cloudy / Kelvin", settings.whiteBalance, PtpIpClient.PROP_WHITE_BALANCE),
        MenuOptionItem(9, "Kelvin Color Temp", "Fine-tune color temperature (K)", settings.colorTemp, PtpIpClient.PROP_COLOR_TEMP, isSlider = true),
        MenuOptionItem(10, "Picture Effect", "Creative color filter effects", settings.pictureEffect, PtpIpClient.PROP_PICTURE_EFFECT),
        MenuOptionItem(11, "Flash Mode", "Fill-Flash / Slow Sync / Rear Sync", settings.flashMode, PtpIpClient.PROP_FLASH_MODE),
        MenuOptionItem(12, "Flash Comp.", "Flash output compensation +/- EV", settings.flashComp, PtpIpClient.PROP_FLASH_COMP, isSlider = true)
    )

    fun selectZoomPreset(targetPreset: Int) {
        tickSound.playTick()
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
        // 1. SONY ZV-E10 LIVE VIEW MONITOR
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
                val showCropped = aiTrackingState.enabled && aiTrackingState.previewStyle == TrackingPreviewStyle.REFRAMED
                val displayBitmap = remember(liveFrame, showCropped, aiTrackingState.cropRectNorm) {
                    if (showCropped) AiSubjectTracker.cropBitmap(liveFrame, aiTrackingState.cropRectNorm)
                    else liveFrame
                }
                Image(
                    bitmap = displayBitmap.asImageBitmap(),
                    contentDescription = "Sony Live View",
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = liveRotation.toFloat() },
                    contentScale = ContentScale.Fit
                )

                // Director Overlay: shows live AI Face-Lock box + moving 9:16 / 16:9 Auto-Crop frame
                if (aiTrackingState.enabled && aiTrackingState.previewStyle == TrackingPreviewStyle.DIRECTOR) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = liveRotation.toFloat() }
                    ) {
                        val imgW = liveFrame.width.toFloat().coerceAtLeast(1f)
                        val imgH = liveFrame.height.toFloat().coerceAtLeast(1f)
                        val scale = minOf(size.width / imgW, size.height / imgH)
                        val drawW = imgW * scale
                        val drawH = imgH * scale
                        val offX = (size.width - drawW) * 0.5f
                        val offY = (size.height - drawH) * 0.5f

                        val crop = aiTrackingState.cropRectNorm
                        val cLeft = offX + crop.left * drawW
                        val cTop = offY + crop.top * drawH
                        val cRight = offX + crop.right * drawW
                        val cBottom = offY + crop.bottom * drawH
                        val cW = (cRight - cLeft).coerceAtLeast(2f)
                        val cH = (cBottom - cTop).coerceAtLeast(2f)

                        // Dimmed mask outside the auto-reframe window
                        val maskColor = Color(0x88000000)
                        drawRect(maskColor, Offset(offX, offY), Size(drawW, (cTop - offY).coerceAtLeast(0f)))
                        drawRect(maskColor, Offset(offX, cBottom), Size(drawW, (offY + drawH - cBottom).coerceAtLeast(0f)))
                        drawRect(maskColor, Offset(offX, cTop), Size((cLeft - offX).coerceAtLeast(0f), cH))
                        drawRect(maskColor, Offset(cRight, cTop), Size((offX + drawW - cRight).coerceAtLeast(0f), cH))

                        // Glowing Cyan Auto-Crop Frame
                        val frameColor = Color(0xFF00E5FF)
                        drawRect(
                            color = frameColor,
                            topLeft = Offset(cLeft, cTop),
                            size = Size(cW, cH),
                            style = Stroke(width = 3f)
                        )
                        // Center crosshair inside crop frame
                        val midX = cLeft + cW * 0.5f
                        val midY = cTop + cH * 0.5f
                        drawLine(Color(0x8800E5FF), Offset(midX - 10f, midY), Offset(midX + 10f, midY), 1.5f)
                        drawLine(Color(0x8800E5FF), Offset(midX, midY - 10f), Offset(midX, midY + 10f), 1.5f)

                        // Glowing Green AI Face-Lock Box
                        val face = aiTrackingState.faceBoxNorm
                        if (face != null) {
                            val fLeft = offX + face.left * drawW
                            val fTop = offY + face.top * drawH
                            val fW = ((face.right - face.left) * drawW).coerceAtLeast(2f)
                            val fH = ((face.bottom - face.top) * drawH).coerceAtLeast(2f)
                            drawRect(
                                color = Color(0xFF22C55E),
                                topLeft = Offset(fLeft, fTop),
                                size = Size(fW, fH),
                                style = Stroke(width = 3.5f)
                            )
                        }
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Waiting for Sony camera Live View...", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(settings.liveViewDebug, color = SonyOrange, fontSize = 11.sp)
                }
            }

            // Composition Grid + Center Focus Frame (DISP Mode 0)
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

            // TOP SONY HUD BAR + ROTATE SCREEN BUTTON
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
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        HudBadge(settings.aspectRatio)
                        HudBadge(settings.imageSize)
                        HudBadge(settings.fileFormat)
                        Icon(Icons.Default.Wifi, contentDescription = "Wi-Fi", tint = Color(0xFF22C55E), modifier = Modifier.size(13.dp))
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        // 1-Tap AI Auto-Track Toggle
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (aiTrackingState.enabled) Color(0xFF00B8D4) else Color(0xFF2A303D))
                                .clickable {
                                    tickSound.playTick()
                                    onToggleAiTracking()
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (aiTrackingState.enabled) "AI ON" else "AI TRACK",
                                color = if (aiTrackingState.enabled) Color.Black else Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        // Rotate Live View Button (0 -> 90 -> 180 -> 270)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (liveRotation != 0) SonyOrange else Color(0xFF2A303D))
                                .clickable {
                                    tickSound.playTick()
                                    liveRotation = (liveRotation + 90) % 360
                                }
                                .padding(horizontal = 5.dp, vertical = 2.dp)
                        ) {
                            Icon(Icons.Default.ScreenRotation, contentDescription = "Rotate Display", tint = Color.White, modifier = Modifier.size(13.dp))
                        }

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
            } else {
                // Clean Mode: only show REC dot (if recording) and Rotate icon
                if (settings.isRecording) {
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
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(SonyHudBg)
                        .clickable {
                            tickSound.playTick()
                            liveRotation = (liveRotation + 90) % 360
                        }
                        .padding(6.dp)
                ) {
                    Icon(Icons.Default.ScreenRotation, contentDescription = "Rotate Display", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }

            // BOTTOM OVERLAY: 2x6 Fn MENU OR EXPOSURE READOUT BAR
            if (showFnOverlay) {
                val activeTile = fnTiles[selectedFnIndex]
                val liveOptions = remember(activeTile.propCode, showFnOverlay, settings) {
                    when {
                        activeTile.propCode == PtpIpClient.PROP_WHITE_BALANCE -> {
                            val camOpts = onGetPropOptions(activeTile.propCode)
                            if (camOpts.isNotEmpty()) camOpts else wbOptions
                        }
                        activeTile.propCode == PtpIpClient.PROP_EXPOSURE_MODE -> {
                            modeOptions.map { it.second.toLong() to it.first }
                        }
                        activeTile.propCode > 0 -> onGetPropOptions(activeTile.propCode)
                        else -> emptyList()
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xEE0B0D12))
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
                            FnGridCell(tile, selectedFnIndex == tile.id, {
                                tickSound.playTick()
                                selectedFnIndex = tile.id
                            }, Modifier.weight(1f))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        fnTiles.subList(6, 12).forEach { tile ->
                            FnGridCell(tile, selectedFnIndex == tile.id, {
                                tickSound.playTick()
                                selectedFnIndex = tile.id
                            }, Modifier.weight(1f))
                        }
                    }

                    // Instant Direct Control for selected Fn tile:
                    // Action -> Trigger button | Continuous -> Direct Live Slider | Discrete -> Tappable Option Pills!
                    if (activeTile.isAction) {
                        Button(
                            onClick = {
                                tickSound.playTick()
                                onTriggerProAction("Focus Mag", PtpIpClient.CTRL_FOCUS_MAG)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = SonyOrange),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.fillMaxWidth().height(34.dp)
                        ) {
                            Text("Trigger ${activeTile.fullTitle}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    } else if (activeTile.isContinuousSlider || liveOptions.size > 8) {
                        SonyInstantDirectSlider(
                            title = activeTile.fullTitle,
                            currentValue = activeTile.value,
                            options = liveOptions,
                            tickSound = tickSound,
                            onSelectDirect = { v, lbl -> onSetDirectProp(activeTile.propCode, v, lbl) },
                            onFallbackStep = { d ->
                                if (activeTile.propCode == PtpIpClient.PROP_ISO) onStepIso(d)
                                else onStepProSetting(activeTile.fullTitle, activeTile.propCode, d)
                            }
                        )
                    } else if (liveOptions.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(liveOptions) { (rawVal, label) ->
                                val picked = activeTile.value.equals(label, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (picked) SonyOrange else Color(0xFF1F2430))
                                        .border(1.dp, if (picked) Color.White else Color(0xFF374151), RoundedCornerShape(6.dp))
                                        .clickable {
                                            tickSound.playTick()
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            if (activeTile.propCode == PtpIpClient.PROP_EXPOSURE_MODE) {
                                                onSetMode(label, rawVal.toInt())
                                            } else if (activeTile.propCode == PtpIpClient.PROP_WHITE_BALANCE) {
                                                onSetWb(label, rawVal.toInt())
                                            } else {
                                                onSetDirectProp(activeTile.propCode, rawVal, label)
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(label, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        SonyInstantDirectSlider(
                            title = activeTile.fullTitle,
                            currentValue = activeTile.value,
                            options = emptyList(),
                            tickSound = tickSound,
                            onSelectDirect = { v, lbl -> onSetDirectProp(activeTile.propCode, v, lbl) },
                            onFallbackStep = { d -> onStepProSetting(activeTile.fullTitle, activeTile.propCode, d) }
                        )
                    }
                }
            } else if (dispMode != 2) {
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
                        tickSound.playTick()
                        activeSliderPanel = if (activeSliderPanel == 0) null else 0
                    }, Modifier.weight(1f))
                    ExposureReadoutChip("IRIS", settings.aperture, activeSliderPanel == 1, {
                        tickSound.playTick()
                        activeSliderPanel = if (activeSliderPanel == 1) null else 1
                    }, Modifier.weight(1f))
                    ExposureReadoutChip("EV", settings.exposureComp, activeSliderPanel == 2, {
                        tickSound.playTick()
                        activeSliderPanel = if (activeSliderPanel == 2) null else 2
                    }, Modifier.weight(1f))
                    ExposureReadoutChip("ISO", settings.iso, activeSliderPanel == 3, {
                        tickSound.playTick()
                        activeSliderPanel = if (activeSliderPanel == 3) null else 3
                    }, Modifier.weight(1f))
                    ExposureReadoutChip("ZOOM", "${currentZoomPreset}x", activeSliderPanel == 4, {
                        tickSound.playTick()
                        activeSliderPanel = if (activeSliderPanel == 4) null else 4
                    }, Modifier.weight(1f))
                }
            }

            if (aiTrackingState.enabled) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 8.dp, top = if (dispMode == 2) 8.dp else 34.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xCC0B0F17))
                        .border(
                            1.dp,
                            if (aiTrackingState.subjectLocked) Color(0xFF22C55E) else Color(0xFF00E5FF),
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (aiTrackingState.subjectLocked) Color(0xFF22C55E) else SonyYellow)
                    )
                    Text(
                        text = "${aiTrackingState.aspectMode.shortLabel} • ${aiTrackingState.statusLabel}",
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (aiTrackingState.isAiRecording) {
                        val mm = aiTrackingState.aiRecSeconds / 60
                        val ss = aiTrackingState.aiRecSeconds % 60
                        Text(
                            text = "● %02d:%02d".format(mm, ss),
                            color = RecRed,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            if (settings.isCapturing) {
                CircularProgressIndicator(color = SonyOrange)
            }
        }

        // ============================================================
        // 1B. AI AUTO-TRACK & AUTO-REFRAME BAR (SHORTS 9:16 & LONG 16:9)
        // ============================================================
        if (aiTrackingState.enabled && !showFnOverlay) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF101824))
                    .border(1.dp, Color(0xFF00B8D4), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Shorts 9:16 pill
                    val isShorts = aiTrackingState.aspectMode == TrackingAspectMode.SHORTS_9_16
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isShorts) Color(0xFF00B8D4) else Color(0xFF1F2937))
                            .clickable {
                                tickSound.playTick()
                                onSetAiAspectMode(TrackingAspectMode.SHORTS_9_16)
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Shorts 9:16",
                            color = if (isShorts) Color.Black else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // Long 16:9 pill
                    val isLong = aiTrackingState.aspectMode == TrackingAspectMode.LONG_16_9
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isLong) Color(0xFF00B8D4) else Color(0xFF1F2937))
                            .clickable {
                                tickSound.playTick()
                                onSetAiAspectMode(TrackingAspectMode.LONG_16_9)
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Long 16:9",
                            color = if (isLong) Color.Black else Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }

                    // Reframed / Director View Toggle
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF1F2937))
                            .border(1.dp, Color(0xFF374151), RoundedCornerShape(6.dp))
                            .clickable {
                                tickSound.playTick()
                                onToggleAiPreviewStyle()
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            aiTrackingState.previewStyle.shortLabel,
                            color = Color(0xFF38BDF8),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Real HD/4K AI Auto-Reframe Exporter (Original Sony Audio!)
                    Box(
                        modifier = Modifier
                            .weight(1.15f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(SonyOrange)
                            .clickable(enabled = !aiExportProgress.isExporting) {
                                tickSound.playTick()
                                onPickVideoForAiExport(aiTrackingState.aspectMode)
                            }
                            .padding(vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (aiExportProgress.isExporting) "${(aiExportProgress.progress * 100).toInt()}%" else "AI HD Export",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (aiTrackingState.lensAutoZoomEnabled) Color(0xFF14532D) else Color(0xFF1F2937))
                            .clickable {
                                tickSound.playTick()
                                onToggleAiLensZoom()
                            }
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (aiTrackingState.lensAutoZoomEnabled) "Lens Auto-Zoom: ON" else "Lens Auto-Zoom: OFF",
                            color = if (aiTrackingState.lensAutoZoomEnabled) Color(0xFF4ADE80) else Color(0xFF9CA3AF),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (aiTrackingState.autoFocusAssistEnabled) Color(0xFF14532D) else Color(0xFF1F2937))
                            .clickable {
                                tickSound.playTick()
                                onToggleAiFocusAssist()
                            }
                            .padding(vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (aiTrackingState.autoFocusAssistEnabled) "AF-ON Assist: ON" else "AF-ON Assist: OFF",
                            color = if (aiTrackingState.autoFocusAssistEnabled) Color(0xFF4ADE80) else Color(0xFF9CA3AF),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // ============================================================
        // 2. INSTANT DIRECT-JUMP LIVE SLIDER OR POWER ZOOM STRIP
        // ============================================================
        val panel = activeSliderPanel
        if (panel != null && !showFnOverlay) {
            if (panel == 4) {
                SonyPowerZoomBar(
                    currentPreset = currentZoomPreset,
                    onSelectPreset = { selectZoomPreset(it) },
                    onFreeZoomSpeed = { onZoomSpeed(it) },
                    onClose = { activeSliderPanel = null }
                )
            } else {
                val propCode = when (panel) {
                    0 -> PtpIpClient.PROP_SHUTTER_SPEED
                    1 -> PtpIpClient.PROP_APERTURE
                    2 -> PtpIpClient.PROP_EXPOSURE_COMP
                    else -> PtpIpClient.PROP_ISO
                }
                val title = when (panel) {
                    0 -> "Shutter Speed"
                    1 -> "IRIS (Aperture)"
                    2 -> "Exposure Comp."
                    else -> "ISO Sensitivity"
                }
                val curDisplay = when (panel) {
                    0 -> settings.shutterSpeed
                    1 -> settings.aperture
                    2 -> settings.exposureComp
                    else -> settings.iso
                }
                val camOptions = remember(propCode, settings) { onGetPropOptions(propCode) }
                SonyInstantDirectSlider(
                    title = title,
                    currentValue = curDisplay,
                    options = camOptions,
                    tickSound = tickSound,
                    onClose = { activeSliderPanel = null },
                    onSelectDirect = { v, lbl -> onSetDirectProp(propCode, v, lbl) },
                    onFallbackStep = { d ->
                        when (panel) {
                            0 -> onStepShutter(d)
                            1 -> onStepAperture(d)
                            2 -> onStepProSetting("EV", PtpIpClient.PROP_EXPOSURE_COMP, d)
                            else -> onStepIso(d)
                        }
                    }
                )
            }
        } else if (!showFnOverlay) {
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
                        .clickable {
                            tickSound.playTick()
                            activeSliderPanel = 4
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("W ◀ Free ▶ T", color = SonyOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // ============================================================
        // 3. SONY CAMERA REAR BUTTONS (MENU | Fn | DISP | MODE | ?)
        // ============================================================
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CameraHardButton("MENU", "Settings", showSonyMenu, SonyMenuRed, {
                tickSound.playTick()
                showSonyMenu = true
            }, Modifier.weight(1f))
            CameraHardButton("Fn", "Quick 12", showFnOverlay, SonyOrange, {
                tickSound.playTick()
                showFnOverlay = !showFnOverlay
            }, Modifier.weight(1f))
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
                    tickSound.playTick()
                    dispMode = (dispMode + 1) % 3
                    if ((dispMode == 0) != settings.showGrid) onToggleGrid()
                },
                modifier = Modifier.weight(1f)
            )
            CameraHardButton("MODE", settings.shootingMode, showModePicker, SonyOrange, {
                tickSound.playTick()
                showModePicker = true
            }, Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A1E28))
                    .border(1.dp, Color(0xFF333B4D), RoundedCornerShape(10.dp))
                    .clickable {
                        tickSound.playTick()
                        showButtonGuide = true
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.HelpOutline, contentDescription = "Guide", tint = SonyYellow, modifier = Modifier.size(18.dp))
                    Text("Guide", color = Color(0xFFD1D5DB), fontSize = 8.sp)
                }
            }
        }

        // ============================================================
        // 4. TOP DECK (C1 Custom | SHUTTER | REC | Hey Sony AI)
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
                            tickSound.playTick()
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
    // 5. SONY CAMERA MENU (TAP ANY ROW -> DIRECT PICKER OR LIVE SLIDER!)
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
                        "Tap any setting to select directly or adjust with the live slider.",
                        color = Color(0xFFF87171),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    menuItems.forEach { item ->
                        val isOpen = activeMenuItemId == item.id
                        val opts = remember(item.propCode, isOpen, settings) {
                            if (!isOpen) emptyList()
                            else if (item.propCode == PtpIpClient.PROP_WHITE_BALANCE) {
                                val camOpts = onGetPropOptions(item.propCode)
                                if (camOpts.isNotEmpty()) camOpts else wbOptions
                            } else onGetPropOptions(item.propCode)
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isOpen) Color(0xFF1E1B24) else Color(0xFF171A22))
                                .border(1.dp, if (isOpen) SonyOrange else Color(0xFF262B36), RoundedCornerShape(8.dp))
                                .clickable {
                                    tickSound.playTick()
                                    activeMenuItemId = if (isOpen) null else item.id
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                                if (item.isSlider || opts.isEmpty() || opts.size > 8) {
                                    SonyInstantDirectSlider(
                                        title = item.title,
                                        currentValue = item.value,
                                        options = opts,
                                        tickSound = tickSound,
                                        onSelectDirect = { v, lbl -> onSetDirectProp(item.propCode, v, lbl) },
                                        onFallbackStep = { d -> onStepProSetting(item.title, item.propCode, d) }
                                    )
                                } else {
                                    // Direct tappable radio-style grid (just like Sony Imaging Edge!)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        opts.chunked(3).forEach { rowChunk ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                rowChunk.forEach { (rawVal, lbl) ->
                                                    val picked = item.value.equals(lbl, ignoreCase = true)
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(if (picked) SonyOrange else Color(0xFF242A38))
                                                            .border(1.dp, if (picked) Color.White else Color(0xFF374151), RoundedCornerShape(6.dp))
                                                            .clickable {
                                                                tickSound.playTick()
                                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                                if (item.propCode == PtpIpClient.PROP_WHITE_BALANCE) {
                                                                    onSetWb(lbl, rawVal.toInt())
                                                                } else {
                                                                    onSetDirectProp(item.propCode, rawVal, lbl)
                                                                }
                                                            }
                                                            .padding(vertical = 7.dp, horizontal = 4.dp),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(lbl, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "Custom Button (C1) — Assign Your Preferred Shortcut",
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
                                .clickable {
                                    tickSound.playTick()
                                    selectedC1Index = index
                                }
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
                    Text("Direct Focus & Exposure Locks", color = SonyOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
    // 6. SHOOT MODE GRID PICKER (Imaging Edge Mobile Style!)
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
                Text("Shoot Mode (Photo / Movie / S&Q)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                modeOptions.forEach { (label, code, desc) ->
                    val isSelected = settings.shootingMode.equals(label, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isSelected) Color(0xFF2A180D) else Color(0xFF171A22))
                            .border(1.dp, if (isSelected) SonyOrange else Color(0xFF262B36), RoundedCornerShape(10.dp))
                            .clickable {
                                tickSound.playTick()
                                onSetMode(label, code)
                                showModePicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier.width(56.dp).clip(RoundedCornerShape(6.dp)).background(if (isSelected) SonyOrange else Color(0xFF262B36)).padding(vertical = 6.dp),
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
    // 7. COMPLETE MULTI-LANGUAGE FEATURE & BUTTON GUIDE (8 SONY REGIONS!)
    // ============================================================
    if (showButtonGuide) {
        val languages = listOf(
            "EN" to "English",
            "HI" to "हिन्दी",
            "JA" to "日本語",
            "ES" to "Español",
            "FR" to "Français",
            "DE" to "Deutsch",
            "ZH" to "中文",
            "KO" to "한국어"
        )
        val guideItems = getLocalizedGuideItems(guideLang, activeC1.label)

        AlertDialog(
            onDismissRequest = { showButtonGuide = false },
            containerColor = Color(0xFF14171F),
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("SonyLink Pro — Complete Guide", color = SonyYellow, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(languages) { (code, name) ->
                            val picked = guideLang == code
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (picked) SonyOrange else Color(0xFF222836))
                                    .clickable {
                                        tickSound.playTick()
                                        guideLang = code
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    guideItems.forEach { (heading, desc) ->
                        GuideRow(heading, desc)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showButtonGuide = false }) {
                    Text("Close", color = SonyOrange, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

/**
 * Zero-Delay Sony Imaging Edge Style Direct-Jump Live Slider with mechanical "tik-tik-tik" gear sound!
 * Drag or tap anywhere on the bar to jump directly to any supported camera value immediately.
 */
@Composable
private fun SonyInstantDirectSlider(
    title: String,
    currentValue: String,
    options: List<Pair<Long, String>>,
    tickSound: MechanicalTickSound,
    onSelectDirect: (Long, String) -> Unit,
    onFallbackStep: (Int) -> Unit,
    onClose: (() -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    val hasEnums = options.size >= 2

    val matchedIdx = remember(currentValue, options) {
        if (!hasEnums) 0
        else {
            val clean = currentValue.replace("ISO ", "").replace(" EV", "").trim()
            val exact = options.indexOfFirst {
                it.second.equals(currentValue, ignoreCase = true) ||
                    it.second.replace(" EV", "").equals(clean, ignoreCase = true)
            }
            if (exact >= 0) exact else 0
        }
    }

    var sliderIdx by remember(title, hasEnums) { mutableFloatStateOf(matchedIdx.toFloat()) }
    var isDragging by remember(title) { mutableStateOf(false) }
    var lastTickIdx by remember(title) { mutableIntStateOf(matchedIdx) }

    // Keep slider synced with camera when user is not actively dragging
    LaunchedEffect(matchedIdx, isDragging) {
        if (!isDragging && hasEnums) {
            sliderIdx = matchedIdx.toFloat()
            lastTickIdx = matchedIdx
        }
    }

    val liveDisplay = if (hasEnums) {
        val idx = sliderIdx.roundToInt().coerceIn(0, options.lastIndex)
        options[idx].second
    } else currentValue

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF151923))
            .border(1.dp, SonyOrange, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(title, color = Color(0xFF9CA3AF), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(liveDisplay, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            if (onClose != null) {
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF9CA3AF), modifier = Modifier.size(16.dp))
                }
            } else {
                Spacer(Modifier.width(24.dp))
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = {
                    tickSound.playTick()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (hasEnums) {
                        val next = (sliderIdx.roundToInt() - 1).coerceIn(0, options.lastIndex)
                        sliderIdx = next.toFloat()
                        lastTickIdx = next
                        onSelectDirect(options[next].first, options[next].second)
                    } else {
                        onFallbackStep(-1)
                    }
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.ArrowLeft, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(26.dp))
            }

            if (hasEnums) {
                Slider(
                    value = sliderIdx.coerceIn(0f, options.lastIndex.toFloat()),
                    onValueChange = { newVal ->
                        isDragging = true
                        sliderIdx = newVal
                        val idx = newVal.roundToInt().coerceIn(0, options.lastIndex)
                        if (idx != lastTickIdx) {
                            lastTickIdx = idx
                            tickSound.playTick()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectDirect(options[idx].first, options[idx].second)
                        }
                    },
                    onValueChangeFinished = {
                        isDragging = false
                        val idx = sliderIdx.roundToInt().coerceIn(0, options.lastIndex)
                        onSelectDirect(options[idx].first, options[idx].second)
                    },
                    valueRange = 0f..options.lastIndex.toFloat(),
                    colors = SliderDefaults.colors(
                        thumbColor = SonyOrange,
                        activeTrackColor = SonyOrange,
                        inactiveTrackColor = Color(0xFF374151)
                    ),
                    modifier = Modifier.weight(1f).height(32.dp)
                )
            } else {
                // Fallback spring slider if camera hasn't populated enum list yet
                var fallbackVal by remember(title) { mutableFloatStateOf(0f) }
                var lastNotch by remember(title) { mutableIntStateOf(0) }
                Slider(
                    value = fallbackVal,
                    onValueChange = { v ->
                        fallbackVal = v
                        val notch = v.roundToInt()
                        if (notch != lastNotch) {
                            val dir = if (notch > lastNotch) 1 else -1
                            lastNotch = notch
                            tickSound.playTick()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFallbackStep(dir)
                        }
                    },
                    onValueChangeFinished = {
                        fallbackVal = 0f
                        lastNotch = 0
                    },
                    valueRange = -5f..5f,
                    colors = SliderDefaults.colors(
                        thumbColor = SonyOrange,
                        activeTrackColor = SonyOrange,
                        inactiveTrackColor = Color(0xFF374151)
                    ),
                    modifier = Modifier.weight(1f).height(32.dp)
                )
            }

            IconButton(
                onClick = {
                    tickSound.playTick()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (hasEnums) {
                        val next = (sliderIdx.roundToInt() + 1).coerceIn(0, options.lastIndex)
                        sliderIdx = next.toFloat()
                        lastTickIdx = next
                        onSelectDirect(options[next].first, options[next].second)
                    } else {
                        onFallbackStep(1)
                    }
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.ArrowRight, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
    }
}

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

private fun getLocalizedGuideItems(lang: String, activeC1Label: String): List<Pair<String, String>> = when (lang) {
    "HI" -> listOf(
        "लाइव स्लाइडर + गियर साउंड" to "Tv, IRIS, EV, ISO या किसी भी सेटिंग पर टैप करें और स्लाइड या टैप करके बिना देरी (0ms) तुरंत वैल्यू बदलें — हर क्लिक पर असली मैकेनिकल गियर साउंड आएगा।",
        "पावर ज़ूम (W–T और 1x–4x)" to "1x/2x/3x/4x प्रीसेट या W–T फ्री स्लाइडर से अपने Sony PZ लेंस को स्मूथ ज़ूम इन/आउट करें।",
        "स्क्रीन रोटेट" to "लाइव व्यू के टॉप-राइट रोटेट आइकन से वर्टिकल/रील्स शूटिंग के लिए डिस्प्ले घुमाएं।",
        "Fn (12 क्विक मेन्यू)" to "Sony ZV-E10 जैसा 2×6 क्विक मेन्यू — Drive, Focus, Mag, EV, ISO, Meter, Flash, Kelvin, WB, DRO, Effect और Mode तुरंत बदलें।",
        "MENU (Camera 1 & 2)" to "सभी समर्थित Sony सेटिंग्स टैप करके चुनें, और Camera 2 से C1 कस्टम बटन ($activeC1Label) सेट करें।",
        "ऑफ़लाइन 'Hey Sony' AI" to "बिना इंटरनेट के बोलकर फोटो क्लिक करें या वीडियो रिकॉर्डिंग स्टार्ट/स्टॉप करें।",
        "गैलरी एल्बम + बैकग्राउंड ट्रांसफर" to "All/Photos/Videos/RAW एल्बम, लॉन्ग-प्रेस स्लाइड मल्टी-सिलेक्ट, 4GB+ डायरेक्ट स्ट्रीमिंग, ऑटो-रीकनेक्ट और स्क्रीन वेक-लॉक।"
    )
    "JA" -> listOf(
        "ライブスライダー＋クリック音" to "Tv・IRIS・EV・ISOをタップし、スライドまたはタップで遅延なく即座に調整できます（機械式ダイヤル音付き）。",
        "パワーズーム (W–T / 1x–4x)" to "1x〜4xプリセットまたはW–TスライダーでSonyパワーズームレンズを滑らかに操作します。",
        "画面回転" to "ライブビュー右上の回転ボタンで縦撮り・横撮りに合わせて表示を回転できます。",
        "Fn（2×6クイックメニュー）" to "Sonyカメラと同じ12項目のFnメニューでドライブ・フォーカス・WB・DROなどを素早く変更できます。",
        "MENU & C1カスタムキー" to "Camera 1で撮影設定を直接選択し、Camera 2でC1ボタン（現在：$activeC1Label）をカスタマイズできます。",
        "オフライン音声AI 'Hey Sony'" to "インターネット不要で音声による写真撮影・動画録画の開始／停止が可能です。",
        "高速ファイル転送＆保護機能" to "アルバム表示・ドラッグ複数選択・バックグラウンド転送維持・自動再接続・誤終了防止ダイアログ対応。"
    )
    "ES" -> listOf(
        "Deslizador Instantáneo + Clic Mecánico" to "Toca Tv, IRIS, EV o ISO y desliza o toca cualquier punto para cambiar al instante con sonido mecánico.",
        "Zoom Motorizado (W–T y 1x–4x)" to "Controla tu lente Sony PZ con los accesos 1x–4x o la barra libre W–T.",
        "Rotar Pantalla" to "Gira la vista en vivo (0°/90°/180°/270°) desde el botón superior derecho.",
        "Menú Rápido Fn (2×6)" to "Acceso inmediato a Drive, Enfoque, EV, ISO, Medición, Flash, Kelvin, WB, DRO, Efectos y Modo.",
        "MENU y Botón C1" to "Configuración completa de cámara y asignación personalizada del botón C1 ($activeC1Label).",
        "Voz IA Offline 'Hey Sony'" to "Dispara fotos o graba video por voz sin conexión a internet.",
        "Galería Moderna y Transferencia Segura" to "Álbumes en vivo, selección deslizando, transferencia en segundo plano, reconexión automática y confirmación de salida."
    )
    "FR" -> listOf(
        "Curseur Direct + Clic Mécanique" to "Touchez Tv, IRIS, EV ou ISO et glissez pour ajuster instantanément avec un clic de molette mécanique.",
        "Zoom Motorisé (W–T et 1x–4x)" to "Pilotez votre objectif Sony PZ avec les préréglages 1x–4x ou le curseur fluide W–T.",
        "Rotation de l'Écran" to "Faites pivoter l'aperçu en direct pour le cadrage vertical ou horizontal.",
        "Menu Rapide Fn (2×6)" to "Accès direct à 12 réglages Sony : Drive, Focus, EV, ISO, Mesure, Flash, Kelvin, WB, DRO, Effet et Mode.",
        "MENU et Touche C1" to "Sélection directe des paramètres et personnalisation de la touche C1 ($activeC1Label).",
        "IA Vocale Hors-Ligne 'Hey Sony'" to "Déclenchez photo et vidéo à la voix sans connexion Internet.",
        "Galerie et Transfert Anti-Coupure" to "Albums en direct, sélection par glissement, transfert en arrière-plan et reconnexion automatique."
    )
    "DE" -> listOf(
        "Direkt-Schieberegler + Klickton" to "Tippe auf Tv, IRIS, EV oder ISO und schiebe ohne Verzögerung mit mechanischem Einstellrad-Klick.",
        "Power-Zoom (W–T & 1x–4x)" to "Steuere dein Sony PZ-Objektiv per 1x–4x-Schnellwahl oder stufenlosem W–T-Regler.",
        "Live-Ansicht Drehen" to "Drehe die Live-Ansicht oben rechts in 90°-Schritten für Hoch- und Querformat.",
        "Fn-Schnellmenü (2×6)" to "Original Sony 12-Felder-Menü für Drive, Fokus, EV, ISO, Messung, Blitz, Kelvin, WB, DRO, Effekt & Modus.",
        "MENU & C1-Taste" to "Direktauswahl aller unterstützten Kameraoptionen und Belegung der C1-Taste ($activeC1Label).",
        "Offline-Sprach-KI 'Hey Sony'" to "Fotos auslösen und Video starten/stoppen komplett ohne Internet.",
        "Galerie-Alben & Hintergrund-Transfer" to "Live-Laden, Wisch-Mehrfachauswahl, Auto-Reconnect, Wake-Lock und Beenden-Bestätigung."
    )
    "ZH" -> listOf(
        "即时滑动条 + 机械齿轮音" to "点击 Tv、IRIS、EV 或 ISO，直接滑动或点选即可零延迟调节，并带有真实机械拨轮音效。",
        "电动变焦 (W–T 与 1x–4x)" to "支持 1x/2x/3x/4x 快捷变焦及 W–T 无级平滑变焦控制。",
        "画面旋转" to "点击实时取景右上角旋转按钮，轻松切换横竖拍视角。",
        "Fn 快捷菜单 (2×6)" to "还原索尼 12 格 Fn 菜单，一键调节驱动、对焦、曝光、ISO、白平衡、DRO 与模式。",
        "MENU 与 C1 自定义键" to "支持所有 PTP/IP 相机设置直选，并可在 Camera 2 自定义 C1 键（当前：$activeC1Label）。",
        "离线语音 AI 'Hey Sony'" to "无需网络，语音控制拍照与视频录制开始/停止。",
        "现代相册与后台高速传输" to "支持实时加载、长按滑动多选、断线自动重连、屏幕常亮与防误触退出确认。"
    )
    "KO" -> listOf(
        "실시간 슬라이더 + 기계식 틱 소리" to "Tv, IRIS, EV, ISO를 탭하고 슬라이드하면 지연 없이 즉시 변경되며 기계식 다이얼 클릭음이 재생됩니다.",
        "파워 줌 (W–T 및 1x–4x)" to "1x–4x 프리셋과 W–T 프리 슬라이더로 Sony PZ 렌즈를 부드럽게 줌합니다.",
        "화면 회전" to "라이브 뷰 우측 상단 버튼으로 세로/가로 촬영에 맞게 화면을 회전합니다.",
        "Fn 빠른 메뉴 (2×6)" to "드라이브, 포커스, EV, ISO, 측광, 플래시, 켈빈, WB, DRO, 효과, 모드를 빠르게 전환합니다.",
        "MENU 및 C1 사용자 버튼" to "지원되는 모든 카메라 설정을 직접 탭하여 선택하고 C1 버튼($activeC1Label)을 지정합니다.",
        "오프라인 음성 AI 'Hey Sony'" to "인터넷 없이 음성으로 사진 촬영 및 동영상 녹화를 제어합니다.",
        "앨범 갤러리 및 안정적 전송" to "실시간 로딩, 드래그 다중 선택, 백그라운드 전송, 자동 재연결 및 종료 확인을 지원합니다."
    )
    else -> listOf(
        "Zero-Delay Live Slider + Mechanical Click" to "Tap Tv, IRIS, EV, or ISO and drag or tap anywhere on the bar for instant value changes with realistic mechanical gear clicks and haptics.",
        "Power Zoom (W–T & 1x–4x)" to "Drive your Sony Power Zoom lens smoothly with the free W–T slider or 1x / 2x / 3x / 4x quick zoom presets.",
        "Rotate Live View" to "Tap the top-right Rotate icon on the viewfinder to rotate the display (0°/90°/180°/270°) for vertical Reels or horizontal shoots.",
        "Fn Quick Menu (2×6 Grid)" to "Authentic Sony 12-tile Fn overlay for instant access to Drive, Focus, Focus Mag, EV, ISO, Metering, Flash, Kelvin, WB, DRO, Picture Effect, and Mode.",
        "MENU (Camera 1 & Camera 2)" to "Tap any Camera 1 setting for direct radio-grid selection or live slider, and customize your C1 button (currently '$activeC1Label') in Camera 2.",
        "DISP & MODE Buttons" to "DISP cycles Grid+HUD -> HUD Only -> Clean View; MODE switches between M, A, S, P, iAuto, Movie, and S&Q.",
        "100% Offline 'Hey Sony' Voice AI" to "Trigger photo capture and video recording hands-free with zero internet required.",
        "Modern Gallery & Anti-Kill Transfer" to "Live-loading Albums (All/Photos/Videos/RAW), long-press slide multi-select, 4GB+ disk streaming, automatic Wi-Fi reconnect, screen wake-lock, and safe cancel/exit prompts."
    )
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
