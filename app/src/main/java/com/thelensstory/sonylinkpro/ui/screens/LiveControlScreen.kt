package com.thelensstory.sonylinkpro.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.sp
import com.thelensstory.sonylinkpro.model.CameraSettings
import com.thelensstory.sonylinkpro.ptpip.PtpIpClient
import com.thelensstory.sonylinkpro.ui.theme.CardDark
import com.thelensstory.sonylinkpro.ui.theme.RecRed
import com.thelensstory.sonylinkpro.ui.theme.SonyOrange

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
    var showProMenu by remember { mutableStateOf(false) }
    val modeOptions = listOf(
        "iAuto" to PtpIpClient.MODE_IAUTO,
        "P" to PtpIpClient.MODE_P,
        "A" to PtpIpClient.MODE_A,
        "S" to PtpIpClient.MODE_S,
        "M" to PtpIpClient.MODE_M,
        "Movie" to PtpIpClient.MODE_MOVIE_M,
        "S&Q" to PtpIpClient.MODE_SQ
    )
    val wbOptions = listOf(
        "AWB" to 0x0002,
        "Daylight" to 0x0004,
        "Cloudy" to 0x8010,
        "Shade" to 0x8011,
        "Tungsten" to 0x0006
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            if (liveFrame != null) {
                Image(
                    bitmap = liveFrame.asImageBitmap(),
                    contentDescription = "Live View",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
                if (settings.showGrid) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val gridColor = Color(0x55FFFFFF)
                        drawLine(gridColor, Offset(size.width / 3f, 0f), Offset(size.width / 3f, size.height), 1f)
                        drawLine(gridColor, Offset(size.width * 2f / 3f, 0f), Offset(size.width * 2f / 3f, size.height), 1f)
                        drawLine(gridColor, Offset(0f, size.height / 3f), Offset(size.width, size.height / 3f), 1f)
                        drawLine(gridColor, Offset(0f, size.height * 2f / 3f), Offset(size.width, size.height * 2f / 3f), 1f)
                    }
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Live View waiting for Sony camera...", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(settings.liveViewDebug, color = SonyOrange, fontSize = 11.sp)
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .background(Color(0xAA000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (settings.isRecording) {
                    Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(RecRed))
                    Text("REC", color = RecRed, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
                Text(settings.shootingMode, color = SonyOrange, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("ISO ${settings.iso}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(settings.shutterSpeed, color = Color.White, fontSize = 12.sp)
                Text(settings.aperture, color = Color.White, fontSize = 12.sp)
                Text(settings.exposureComp, color = Color(0xFFD1D5DB), fontSize = 11.sp)
                Text(settings.whiteBalance, color = SonyOrange, fontSize = 11.sp)
                if (settings.batteryPercent >= 0) {
                    Text("${settings.batteryPercent}%", color = Color(0xFF22C55E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            Column(
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xAA000000))
                        .clickable { onToggleAutoSave() }
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (settings.autoSaveShots) "Auto-Save: ON" else "Auto-Save: OFF",
                        color = if (settings.autoSaveShots) Color(0xFF22C55E) else Color(0xFF9CA3AF),
                        fontSize = 11.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (settings.showGrid) Color(0xCCFF6D00) else Color(0xAA000000))
                            .clickable { onToggleGrid() }
                            .padding(horizontal = 7.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.GridOn, contentDescription = "Grid", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xCCFF6D00))
                            .clickable { showProMenu = true }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = "ZV-E10 Pro Menu", tint = Color.White, modifier = Modifier.size(14.dp))
                        Text("Pro Menu", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (settings.isCapturing) {
                CircularProgressIndicator(color = SonyOrange)
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(modeOptions) { (label, code) ->
                        FilterChip(
                            selected = settings.shootingMode == label,
                            onClick = { onSetMode(label, code) },
                            label = { Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SonyOrange,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingStepper(
                        title = "ISO",
                        value = settings.iso,
                        onMinus = { onStepIso(-1) },
                        onPlus = { onStepIso(1) },
                        modifier = Modifier.weight(1f)
                    )
                    SettingStepper(
                        title = "SHUTTER",
                        value = settings.shutterSpeed,
                        onMinus = { onStepShutter(-1) },
                        onPlus = { onStepShutter(1) },
                        modifier = Modifier.weight(1f)
                    )
                    SettingStepper(
                        title = "APERTURE",
                        value = settings.aperture,
                        onMinus = { onStepAperture(-1) },
                        onPlus = { onStepAperture(1) },
                        modifier = Modifier.weight(1f)
                    )
                }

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
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                IconButton(
                    onClick = onToggleVoice,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(if (isVoiceListening) SonyOrange else Color(0xFF2A303D))
                ) {
                    Icon(
                        imageVector = if (isVoiceListening) Icons.Default.Mic else Icons.Default.MicOff,
                        contentDescription = "Hey Sony Offline AI",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isVoiceListening) "Offline AI Active: 'Hey Sony...'" else "Hey Sony Offline AI (Tap Mic)",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color.White
                    )
                    Text(lastHeard, fontSize = 11.sp, color = Color(0xFF9CA3AF), maxLines = 2)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(if (settings.isCapturing) Color.Gray else Color.White)
                    .clickable(enabled = !settings.isCapturing) { onClickPhoto() },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.CameraAlt, contentDescription = "Click Photo", tint = Color.Black, modifier = Modifier.size(28.dp))
            }

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(if (settings.isRecording) Color(0xFF2A303D) else RecRed)
                    .clickable { onToggleVideo() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (settings.isRecording) Icons.Default.Stop else Icons.Default.FiberManualRecord,
                    contentDescription = "Record Video",
                    tint = Color.White,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }

    if (showProMenu) {
        ModalBottomSheet(
            onDismissRequest = { showProMenu = false },
            containerColor = Color(0xFF14171F)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Sony ZV-E10 Pro Camera Menu",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )
                Text(
                    "Quality, Focus, Drive, Exposure, Flash & MF Controls",
                    color = Color(0xFF9CA3AF),
                    fontSize = 11.sp
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingStepper("EXP COMP", settings.exposureComp,
                        { onStepProSetting("EV", PtpIpClient.PROP_EXPOSURE_COMP, -1) },
                        { onStepProSetting("EV", PtpIpClient.PROP_EXPOSURE_COMP, 1) },
                        Modifier.weight(1f))
                    SettingStepper("FILE FORMAT", settings.fileFormat,
                        { onStepProSetting("Format", PtpIpClient.PROP_FILE_FORMAT, -1) },
                        { onStepProSetting("Format", PtpIpClient.PROP_FILE_FORMAT, 1) },
                        Modifier.weight(1f))
                    SettingStepper("IMAGE SIZE", settings.imageSize,
                        { onStepProSetting("Size", PtpIpClient.PROP_IMAGE_SIZE, -1) },
                        { onStepProSetting("Size", PtpIpClient.PROP_IMAGE_SIZE, 1) },
                        Modifier.weight(1f))
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingStepper("ASPECT", settings.aspectRatio,
                        { onStepProSetting("Aspect", PtpIpClient.PROP_ASPECT_RATIO, -1) },
                        { onStepProSetting("Aspect", PtpIpClient.PROP_ASPECT_RATIO, 1) },
                        Modifier.weight(1f))
                    SettingStepper("FOCUS MODE", settings.focusMode,
                        { onStepProSetting("Focus", PtpIpClient.PROP_FOCUS_MODE, -1) },
                        { onStepProSetting("Focus", PtpIpClient.PROP_FOCUS_MODE, 1) },
                        Modifier.weight(1f))
                    SettingStepper("DRIVE MODE", settings.driveMode,
                        { onStepProSetting("Drive", PtpIpClient.PROP_DRIVE_MODE, -1) },
                        { onStepProSetting("Drive", PtpIpClient.PROP_DRIVE_MODE, 1) },
                        Modifier.weight(1f))
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingStepper("METERING", settings.meteringMode,
                        { onStepProSetting("Metering", PtpIpClient.PROP_METERING_MODE, -1) },
                        { onStepProSetting("Metering", PtpIpClient.PROP_METERING_MODE, 1) },
                        Modifier.weight(1f))
                    SettingStepper("DRO / HDR", settings.droMode,
                        { onStepProSetting("DRO", PtpIpClient.PROP_DRO, -1) },
                        { onStepProSetting("DRO", PtpIpClient.PROP_DRO, 1) },
                        Modifier.weight(1f))
                    SettingStepper("KELVIN WB", settings.colorTemp,
                        { onStepProSetting("Kelvin", PtpIpClient.PROP_COLOR_TEMP, -1) },
                        { onStepProSetting("Kelvin", PtpIpClient.PROP_COLOR_TEMP, 1) },
                        Modifier.weight(1f))
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingStepper("FLASH MODE", settings.flashMode,
                        { onStepProSetting("Flash", PtpIpClient.PROP_FLASH_MODE, -1) },
                        { onStepProSetting("Flash", PtpIpClient.PROP_FLASH_MODE, 1) },
                        Modifier.weight(1f))
                    SettingStepper("FLASH COMP", settings.flashComp,
                        { onStepProSetting("Flash EV", PtpIpClient.PROP_FLASH_COMP, -1) },
                        { onStepProSetting("Flash EV", PtpIpClient.PROP_FLASH_COMP, 1) },
                        Modifier.weight(1f))
                    SettingStepper("PIC EFFECT", settings.pictureEffect,
                        { onStepProSetting("Effect", PtpIpClient.PROP_PICTURE_EFFECT, -1) },
                        { onStepProSetting("Effect", PtpIpClient.PROP_PICTURE_EFFECT, 1) },
                        Modifier.weight(1f))
                }

                Text("Quick Focus & Lock Triggers", color = SonyOrange, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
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
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun SettingStepper(
    title: String,
    value: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0D0F14))
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 10.sp, color = Color(0xFF9CA3AF))
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = onMinus, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Remove, contentDescription = "-", tint = SonyOrange, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onPlus, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Add, contentDescription = "+", tint = SonyOrange, modifier = Modifier.size(18.dp))
            }
        }
    }
}
