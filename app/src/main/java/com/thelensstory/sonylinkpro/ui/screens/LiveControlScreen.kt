package com.thelensstory.sonylinkpro.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Remove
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thelensstory.sonylinkpro.model.CameraSettings
import com.thelensstory.sonylinkpro.ptpip.PtpIpClient
import com.thelensstory.sonylinkpro.ui.theme.CardDark
import com.thelensstory.sonylinkpro.ui.theme.RecRed
import com.thelensstory.sonylinkpro.ui.theme.SonyOrange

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
    onToggleVoice: () -> Unit
) {
    // 0 = Full HUD + Grid, 1 = Full HUD (No Grid), 2 = Clean View
    var dispMode by remember { mutableIntStateOf(if (settings.showGrid) 0 else 1) }
    // 0 = Shutter (Tv), 1 = Aperture (Av), 2 = EV Comp, 3 = ISO
    var activeDial by remember { mutableIntStateOf(0) }
    var showFnOverlay by remember { mutableStateOf(false) }
    var selectedFnIndex by remember { mutableIntStateOf(0) }
    var showSonyMenu by remember { mutableStateOf(false) }
    var menuTab by remember { mutableIntStateOf(0) } // 0 = Red Camera 1, 1 = Purple Camera 2 / Custom
    var showModePicker by remember { mutableStateOf(false) }
    var showButtonGuide by remember { mutableStateOf(false) }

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

    // Exact 2x6 Sony ZV-E10 Fn Grid (12 verified working PTP/IP features only)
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

                    // Subtle Sony center focus box
                    val boxW = size.width * 0.16f
                    val boxH = size.height * 0.16f
                    val left = (size.width - boxW) / 2f
                    val top = (size.height - boxH) / 2f
                    val corner = 12f
                    val fColor = Color(0xAAFFFFFF)
                    // Top-left
                    drawLine(fColor, Offset(left, top), Offset(left + corner, top), 2f)
                    drawLine(fColor, Offset(left, top), Offset(left, top + corner), 2f)
                    // Top-right
                    drawLine(fColor, Offset(left + boxW, top), Offset(left + boxW - corner, top), 2f)
                    drawLine(fColor, Offset(left + boxW, top), Offset(left + boxW, top + corner), 2f)
                    // Bottom-left
                    drawLine(fColor, Offset(left, top + boxH), Offset(left + corner, top + boxH), 2f)
                    drawLine(fColor, Offset(left, top + boxH), Offset(left, top + boxH - corner), 2f)
                    // Bottom-right
                    drawLine(fColor, Offset(left + boxW, top + boxH), Offset(left + boxW - corner, top + boxH), 2f)
                    drawLine(fColor, Offset(left + boxW, top + boxH), Offset(left + boxW, top + boxH - corner), 2f)
                }
            }

            // TOP SONY CAMERA HUD BAR (matches ZV-E10 screen: Mode | 3:2 24M X.FINE Wi-Fi | Battery%)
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
                        // Shooting Mode Box (tap to switch mode)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(SonyOrange)
                                .clickable { showModePicker = true }
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                settings.shootingMode,
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        if (settings.isRecording) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(RecRed))
                                Text("REC", color = RecRed, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        } else {
                            Text(
                                settings.focusMode,
                                color = Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Center: Aspect Ratio, Image Size, Format, Wi-Fi
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HudBadge(settings.aspectRatio)
                        HudBadge(settings.imageSize)
                        HudBadge(settings.fileFormat)
                        Icon(
                            Icons.Default.Wifi,
                            contentDescription = "Wi-Fi",
                            tint = Color(0xFF22C55E),
                            modifier = Modifier.size(13.dp)
                        )
                    }

                    // Right: Battery % + Auto-Save indicator
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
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

            // BOTTOM SONY EXPOSURE BAR OR 2x6 Fn OVERLAY (right inside camera display!)
            if (showFnOverlay) {
                val activeTile = fnTiles[selectedFnIndex]
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color(0xE60B0D12))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Sony Yellow Fn Title + Description
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeTile.fullTitle,
                                color = SonyYellow,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = activeTile.description,
                                color = Color(0xFFD1D5DB),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { showFnOverlay = false },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close Fn", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }

                    // Row 1 (6 Sony Fn Tiles)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        fnTiles.subList(0, 6).forEach { tile ->
                            FnGridCell(
                                tile = tile,
                                selected = selectedFnIndex == tile.id,
                                onClick = { selectedFnIndex = tile.id },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Row 2 (6 Sony Fn Tiles)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        fnTiles.subList(6, 12).forEach { tile ->
                            FnGridCell(
                                tile = tile,
                                selected = selectedFnIndex == tile.id,
                                onClick = { selectedFnIndex = tile.id },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Sony Fn Change Bar (◀ Prev | Value | Next ▶)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF171B24))
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (activeTile.isAction) {
                            Button(
                                onClick = { stepFnTile(activeTile.id, 1) },
                                colors = ButtonDefaults.buttonColors(containerColor = SonyOrange),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.fillMaxWidth().height(32.dp)
                            ) {
                                Text("Trigger ${activeTile.fullTitle}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { stepFnTile(activeTile.id, -1) },
                                border = BorderStroke(1.dp, SonyOrange),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("◀ Prev", color = SonyOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = activeTile.value,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                            OutlinedButton(
                                onClick = { stepFnTile(activeTile.id, 1) },
                                border = BorderStroke(1.dp, SonyOrange),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text("Next ▶", color = SonyOrange, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else if (dispMode != 2) {
                // Authentic Sony ZV-E10 Bottom Exposure Bar: 1/160 | F3.5 | ±0.0 | ISO AUTO
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(SonyHudBg)
                        .padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExposureReadoutChip(
                        label = "Tv",
                        value = settings.shutterSpeed,
                        selected = activeDial == 0,
                        onClick = { activeDial = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    ExposureReadoutChip(
                        label = "Av",
                        value = settings.aperture,
                        selected = activeDial == 1,
                        onClick = { activeDial = 1 },
                        modifier = Modifier.weight(1f)
                    )
                    ExposureReadoutChip(
                        label = "EV",
                        value = settings.exposureComp,
                        selected = activeDial == 2,
                        onClick = { activeDial = 2 },
                        modifier = Modifier.weight(1f)
                    )
                    ExposureReadoutChip(
                        label = "ISO",
                        value = settings.iso,
                        selected = activeDial == 3,
                        onClick = { activeDial = 3 },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (settings.isCapturing) {
                CircularProgressIndicator(color = SonyOrange)
            }
        }

        // ============================================================
        // 2. ACTIVE CONTROL WHEEL STRIP (Adjusts selected Tv / Av / EV / ISO)
        // ============================================================
        val dialTitle = when (activeDial) {
            0 -> "SHUTTER (Tv)"
            1 -> "APERTURE (Av)"
            2 -> "EXP COMP (EV)"
            else -> "ISO SENSITIVITY"
        }
        val dialValue = when (activeDial) {
            0 -> settings.shutterSpeed
            1 -> settings.aperture
            2 -> settings.exposureComp
            else -> "ISO ${settings.iso}"
        }
        fun stepActiveDial(delta: Int) {
            when (activeDial) {
                0 -> onStepShutter(delta)
                1 -> onStepAperture(delta)
                2 -> onStepProSetting("EV", PtpIpClient.PROP_EXPOSURE_COMP, delta)
                else -> onStepIso(delta)
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(CardDark)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { stepActiveDial(-1) },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1F2430))
            ) {
                Icon(Icons.Default.Remove, contentDescription = "Decrease", tint = SonyOrange)
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(dialTitle, color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                Text(dialValue, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = if (isVoiceListening) "AI Listening: $lastHeard" else "Tap Tv / Av / EV / ISO above to switch dial",
                    color = if (isVoiceListening) SonyOrange else Color(0xFF6B7280),
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = { stepActiveDial(1) },
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1F2430))
            ) {
                Icon(Icons.Default.Add, contentDescription = "Increase", tint = SonyOrange)
            }
        }

        // ============================================================
        // 3. SONY ZV-E10 REAR CAMERA BUTTONS (MENU | Fn | DISP | MODE | ?)
        // ============================================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CameraHardButton(
                title = "MENU",
                subtitle = "Settings",
                active = showSonyMenu,
                accentColor = SonyMenuRed,
                onClick = { showSonyMenu = true },
                modifier = Modifier.weight(1f)
            )
            CameraHardButton(
                title = "Fn",
                subtitle = "12 Quick",
                active = showFnOverlay,
                accentColor = SonyOrange,
                onClick = { showFnOverlay = !showFnOverlay },
                modifier = Modifier.weight(1f)
            )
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
                    if ((dispMode == 0) != settings.showGrid) {
                        onToggleGrid()
                    }
                },
                modifier = Modifier.weight(1f)
            )
            CameraHardButton(
                title = "MODE",
                subtitle = settings.shootingMode,
                active = showModePicker,
                accentColor = SonyOrange,
                onClick = { showModePicker = true },
                modifier = Modifier.weight(1f)
            )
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // C1 Custom Button (Exact ZV-E10 top custom button!)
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

            // Shutter Button (Photo)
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

            // REC Button (Movie)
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

            // Hey Sony Offline AI Voice Button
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
    // 5. SONY ZV-E10 TABBED CAMERA MENU (ONLY ENABLED PTP/IP FEATURES)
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
                // Sony Menu Header + Red/Purple Tabs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { menuTab = 0 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (menuTab == 0) SonyMenuRed else Color(0xFF1F2430)
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Camera 1 (Shoot)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { menuTab = 1 },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (menuTab == 1) SonyMenuPurple else Color(0xFF1F2430)
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Camera 2 (C1 & AF)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (menuTab == 0) {
                    Text(
                        "Camera Settings 1 — Sirf ZV-E10 PTP/IP Supported Features",
                        color = Color(0xFFF87171),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )

                    SonyMenuStepperRow("File Format", "RAW / JPEG quality", settings.fileFormat,
                        { onStepProSetting("File Format", PtpIpClient.PROP_FILE_FORMAT, -1) },
                        { onStepProSetting("File Format", PtpIpClient.PROP_FILE_FORMAT, 1) })
                    SonyMenuStepperRow("JPEG Image Size", "L:24M / M:12M / S:6M", settings.imageSize,
                        { onStepProSetting("Image Size", PtpIpClient.PROP_IMAGE_SIZE, -1) },
                        { onStepProSetting("Image Size", PtpIpClient.PROP_IMAGE_SIZE, 1) })
                    SonyMenuStepperRow("Aspect Ratio", "3:2 / 16:9 / 1:1", settings.aspectRatio,
                        { onStepProSetting("Aspect Ratio", PtpIpClient.PROP_ASPECT_RATIO, -1) },
                        { onStepProSetting("Aspect Ratio", PtpIpClient.PROP_ASPECT_RATIO, 1) })
                    SonyMenuStepperRow("Drive Mode", "Single / Continuous / Timer", settings.driveMode,
                        { onStepProSetting("Drive Mode", PtpIpClient.PROP_DRIVE_MODE, -1) },
                        { onStepProSetting("Drive Mode", PtpIpClient.PROP_DRIVE_MODE, 1) })
                    SonyMenuStepperRow("Focus Mode", "AF-C / AF-S / AF-A / DMF / MF", settings.focusMode,
                        { onStepProSetting("Focus Mode", PtpIpClient.PROP_FOCUS_MODE, -1) },
                        { onStepProSetting("Focus Mode", PtpIpClient.PROP_FOCUS_MODE, 1) })
                    SonyMenuStepperRow("Exposure Comp.", "Brightness +/- EV", settings.exposureComp,
                        { onStepProSetting("EV", PtpIpClient.PROP_EXPOSURE_COMP, -1) },
                        { onStepProSetting("EV", PtpIpClient.PROP_EXPOSURE_COMP, 1) })
                    SonyMenuStepperRow("Metering Mode", "Multi / Center / Spot", settings.meteringMode,
                        { onStepProSetting("Metering", PtpIpClient.PROP_METERING_MODE, -1) },
                        { onStepProSetting("Metering", PtpIpClient.PROP_METERING_MODE, 1) })
                    SonyMenuStepperRow("DRO / Auto HDR", "Shadow-Highlight dynamic range", settings.droMode,
                        { onStepProSetting("DRO", PtpIpClient.PROP_DRO, -1) },
                        { onStepProSetting("DRO", PtpIpClient.PROP_DRO, 1) })
                    SonyMenuStepperRow("Kelvin Color Temp", "Custom warm/cool WB (K)", settings.colorTemp,
                        { onStepProSetting("Kelvin WB", PtpIpClient.PROP_COLOR_TEMP, -1) },
                        { onStepProSetting("Kelvin WB", PtpIpClient.PROP_COLOR_TEMP, 1) })
                    SonyMenuStepperRow("Picture Effect", "Creative camera color filters", settings.pictureEffect,
                        { onStepProSetting("Pic Effect", PtpIpClient.PROP_PICTURE_EFFECT, -1) },
                        { onStepProSetting("Pic Effect", PtpIpClient.PROP_PICTURE_EFFECT, 1) })
                    SonyMenuStepperRow("Flash Mode", "Fill / Slow / Rear / Off", settings.flashMode,
                        { onStepProSetting("Flash Mode", PtpIpClient.PROP_FLASH_MODE, -1) },
                        { onStepProSetting("Flash Mode", PtpIpClient.PROP_FLASH_MODE, 1) })
                    SonyMenuStepperRow("Flash Comp.", "Flash power +/- EV", settings.flashComp,
                        { onStepProSetting("Flash EV", PtpIpClient.PROP_FLASH_COMP, -1) },
                        { onStepProSetting("Flash EV", PtpIpClient.PROP_FLASH_COMP, 1) })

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
                                .border(
                                    1.dp,
                                    if (isPicked) SonyOrange else Color(0xFF262B36),
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable { selectedC1Index = index }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("C1 -> ${opt.label}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(opt.detail, color = Color(0xFF9CA3AF), fontSize = 11.sp)
                            }
                            if (isPicked) {
                                Text("ACTIVE", color = SonyOrange, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("Direct Focus & Lock Controls", color = SonyOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = { onTriggerProAction("AF-ON", PtpIpClient.CTRL_AF_ON) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)),
                            modifier = Modifier.weight(1f)
                        ) { Text("AF-ON", fontSize = 11.sp) }
                        Button(
                            onClick = { onTriggerProAction("MF Near", PtpIpClient.CTRL_MF_NEAR) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)),
                            modifier = Modifier.weight(1f)
                        ) { Text("MF Near", fontSize = 11.sp) }
                        Button(
                            onClick = { onTriggerProAction("MF Far", PtpIpClient.CTRL_MF_FAR) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)),
                            modifier = Modifier.weight(1f)
                        ) { Text("MF Far", fontSize = 11.sp) }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = { onTriggerProAction("Focus Mag", PtpIpClient.CTRL_FOCUS_MAG) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)),
                            modifier = Modifier.weight(1f)
                        ) { Text("Mag Zoom", fontSize = 11.sp) }
                        Button(
                            onClick = { onTriggerProAction("AE Lock", PtpIpClient.CTRL_AE_LOCK) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)),
                            modifier = Modifier.weight(1f)
                        ) { Text("AE Lock", fontSize = 11.sp) }
                        Button(
                            onClick = { onTriggerProAction("AWB Lock", PtpIpClient.CTRL_AWB_LOCK) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF262D3D)),
                            modifier = Modifier.weight(1f)
                        ) { Text("AWB Lock", fontSize = 11.sp) }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    // ============================================================
    // 6. SONY ZV-E10 MODE SWITCHER SHEET (Photo / Movie / S&Q)
    // ============================================================
    if (showModePicker) {
        ModalBottomSheet(
            onDismissRequest = { showModePicker = false },
            containerColor = Color(0xFF101218)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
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
                            modifier = Modifier
                                .width(52.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isSelected) SonyOrange else Color(0xFF262B36))
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                        }
                        Text(desc, color = Color(0xFFD1D5DB), fontSize = 11.sp, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    // ============================================================
    // 7. BUTTON GUIDE DIALOG (Kis Button Se Kya Hota Hai)
    // ============================================================
    if (showButtonGuide) {
        AlertDialog(
            onDismissRequest = { showButtonGuide = false },
            containerColor = Color(0xFF14171F),
            title = {
                Text("Sony ZV-E10 Button Guide", color = SonyYellow, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GuideRow("MENU", "Camera 1 (Quality, Focus, Drive, EV, WB, DRO, Flash) aur Camera 2 (C1 Custom Key + Focus Locks) kholta hai.")
                    GuideRow("Fn", "Exact Sony ZV-E10 2x6 Quick Menu overlay kholta hai — Drive, Focus, Mag, EV, ISO, Metering, Flash, Kelvin, WB, DRO, Effect aur Mode 1-tap me badalne ke liye.")
                    GuideRow("DISP", "Screen display cycle karta hai: Grid + Full HUD -> HUD Only -> Clean Live View.")
                    GuideRow("MODE", "Photo (M/A/S/P/iAuto), Movie aur S&Q mode switch karta hai.")
                    GuideRow("C1", "Custom shortcut button (abhi '${activeC1.label}' set hai). MENU -> Camera 2 se aap C1 ko AF-ON, Focus Mag, AE Lock, AWB Lock, MF Near/Far ya Grid pe set kar sakte hain.")
                    GuideRow("Tv / Av / EV / ISO", "Live View ke neeche kisi bhi value pe tap karein aur '-' / '+' dial se seedha adjust karein.")
                    GuideRow("Shutter / REC", "White button se Photo click aur Red button se Video Start/Stop hoti hai.")
                    GuideRow("Hey Sony (Mic)", "100% offline AI voice control ON/OFF karta hai.")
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
            .padding(vertical = 3.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = if (selected) SonyOrange else Color(0xFF9CA3AF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Text(value, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        Text(
            text = tile.shortTitle,
            color = if (selected) Color.White else Color(0xFFD1D5DB),
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
        Text(
            text = tile.value,
            color = Color.White,
            fontSize = 9.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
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
        Text(
            subtitle,
            color = if (active) Color.White else Color(0xFF9CA3AF),
            fontSize = 8.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SonyMenuStepperRow(
    title: String,
    desc: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF171A22))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(desc, color = Color(0xFF9CA3AF), fontSize = 10.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = onMinus, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Remove, contentDescription = "-", tint = SonyOrange, modifier = Modifier.size(18.dp))
            }
            Text(
                text = value,
                color = SonyYellow,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.widthIn(min = 52.dp),
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            IconButton(onClick = onPlus, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Add, contentDescription = "+", tint = SonyOrange, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun GuideRow(buttonName: String, detail: String) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(buttonName, color = SonyOrange, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        Text(detail, color = Color(0xFFE5E7EB), fontSize = 11.sp)
    }
}
