package com.thelensstory.sonylinkpro.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thelensstory.sonylinkpro.model.CameraMode
import com.thelensstory.sonylinkpro.model.ConnectionState
import com.thelensstory.sonylinkpro.storage.ShutterCountResult
import com.thelensstory.sonylinkpro.storage.SonyShutterCountParser
import com.thelensstory.sonylinkpro.ui.theme.CardDark
import com.thelensstory.sonylinkpro.ui.theme.SonyOrange
import com.thelensstory.sonylinkpro.ui.theme.SuccessGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale

@Composable
fun ConnectScreen(
    connectionState: ConnectionState,
    onDirectPtp: (String, CameraMode) -> Unit,
    onConnectWifi: (String, String, String, CameraMode) -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("sonylink_camera_prefs", Context.MODE_PRIVATE) }

    var selectedMode by remember { mutableStateOf(CameraMode.REMOTE_SHOOT) }
    var ip by remember { mutableStateOf(prefs.getString("camera_ip", "192.168.122.1") ?: "192.168.122.1") }
    var ssid by remember { mutableStateOf(prefs.getString("camera_ssid", "DIRECT-") ?: "DIRECT-") }
    var password by remember { mutableStateOf(prefs.getString("camera_pass", "") ?: "") }

    var shutterResult by remember { mutableStateOf<ShutterCountResult?>(null) }
    var isCheckingShutter by remember { mutableStateOf(false) }

    val shutterPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            isCheckingShutter = true
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    SonyShutterCountParser.parseFromUri(context, uri)
                }
                shutterResult = res
                isCheckingShutter = false
            }
        }
    }

    fun saveCameraPrefs() {
        prefs.edit()
            .putString("camera_ip", ip.trim())
            .putString("camera_ssid", ssid.trim())
            .putString("camera_pass", password)
            .apply()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("SonyLink Pro", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Dual-Network Camera Wi-Fi (4G/5G Stays ON) + Offline AI Voice", fontSize = 12.sp, color = Color(0xFF9CA3AF))

        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Wifi,
                    contentDescription = null,
                    tint = if (connectionState is ConnectionState.Connected) SuccessGreen else SonyOrange
                )
                val statusText = when (connectionState) {
                    ConnectionState.Disconnected -> "Disconnected"
                    is ConnectionState.ConnectingWifi -> "Requesting Camera Wi-Fi: ${connectionState.ssid}..."
                    is ConnectionState.ConnectingPtp -> "Connecting PTP/IP: ${connectionState.ip}..."
                    is ConnectionState.Connected -> "Connected (${connectionState.mode.label}) • Dual-Network Ready"
                    is ConnectionState.Error -> "Error: ${connectionState.message}"
                }
                Text(statusText, fontWeight = FontWeight.SemiBold, color = Color.White, fontSize = 13.sp)
            }
        }

        // PRIMARY: Official Sony-Style Dual-Network Auto-Connect (Camera Wi-Fi + 4G/5G Internet ON!)
        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Smart Dual-Connect (Camera + 4G/5G ON)", fontWeight = FontWeight.Bold, color = SonyOrange)
                Text(
                    "Save your Sony camera Wi-Fi once. Tap below to request a direct camera Wi-Fi link while keeping your 4G/5G mobile internet running at the same time.",
                    fontSize = 12.sp,
                    color = Color(0xFFD1D5DB)
                )
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text("Camera Wi-Fi SSID (e.g. DIRECT-xxxx:ZV-E10)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Camera Wi-Fi Password (Saved Locally)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                if (connectionState is ConnectionState.Connected) {
                    Button(
                        onClick = onDisconnect,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Disconnect Camera")
                    }
                } else {
                    Button(
                        onClick = {
                            saveCameraPrefs()
                            onConnectWifi(ssid.trim(), password, ip.trim(), selectedMode)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = SonyOrange),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Auto-Connect Camera (Keep Internet ON)")
                    }
                }
            }
        }

        // SECONDARY: Direct PTP/IP Connect (if already joined camera Wi-Fi in Android Settings)
        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Direct PTP/IP Connect (Already on Wi-Fi)", fontWeight = FontWeight.Bold, color = Color.White)
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("Camera IP (Default 192.168.122.1)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedButton(
                    onClick = {
                        saveCameraPrefs()
                        onDirectPtp(ip.trim(), selectedMode)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Connect Directly to Camera IP")
                }
            }
        }

        // TERTIARY: 100% Offline Built-In Sony Shutter Count Checker (JPG & RAW .ARW)
        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, tint = SonyOrange)
                    Text("Sony Shutter Count Checker (Offline)", fontWeight = FontWeight.Bold, color = Color.White)
                }
                Text(
                    "Pick any unedited original Sony JPG or RAW (.ARW) photo from your phone to decrypt the exact shutter actuation count offline.",
                    fontSize = 12.sp,
                    color = Color(0xFFD1D5DB)
                )

                Button(
                    onClick = { shutterPickerLauncher.launch(arrayOf("image/*", "*/*")) },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isCheckingShutter
                ) {
                    Text(if (isCheckingShutter) "Reading Sony EXIF..." else "Check Shutter Count (Pick JPG / ARW)")
                }

                val res = shutterResult
                if (res != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF111520))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (res.shutterCount != null) {
                            val formattedCount = NumberFormat.getNumberInstance(Locale.US).format(res.shutterCount)
                            val pct = ((res.shutterCount.toFloat() / res.ratedLife.coerceAtLeast(1)) * 100f).coerceIn(0f, 100f)
                            val healthLabel = when {
                                pct < 15f -> "Like New"
                                pct < 45f -> "Excellent"
                                pct < 75f -> "Good"
                                else -> "Heavy Use"
                            }
                            val healthColor = when {
                                pct < 45f -> SuccessGreen
                                pct < 75f -> Color(0xFFFACC15)
                                else -> Color(0xFFEF4444)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${res.cameraMake} ${res.cameraModel}".trim(),
                                    color = Color(0xFF93C5FD),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = healthLabel,
                                    color = healthColor,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }

                            Text(
                                text = "$formattedCount shots",
                                color = SonyOrange,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.ExtraBold
                            )

                            LinearProgressIndicator(
                                progress = { pct / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = healthColor,
                                trackColor = Color(0xFF262E40)
                            )

                            val ratedFormatted = NumberFormat.getNumberInstance(Locale.US).format(res.ratedLife)
                            Text(
                                text = String.format(Locale.US, "%.1f%% of ~%s rated shutter life", pct, ratedFormatted),
                                color = Color(0xFFD1D5DB),
                                fontSize = 11.sp
                            )
                            if (res.dateTime.isNotEmpty()) {
                                Text("Shot Date: ${res.dateTime} • ${res.sourceTag}", color = Color(0xFF9CA3AF), fontSize = 10.sp)
                            }
                        } else {
                            if (res.cameraModel.isNotEmpty()) {
                                Text("Detected Camera: ${res.cameraMake} ${res.cameraModel}".trim(), color = Color(0xFF93C5FD), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Text(
                                text = res.errorNote ?: "Could not read shutter count from this file.",
                                color = Color(0xFFF87171),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
