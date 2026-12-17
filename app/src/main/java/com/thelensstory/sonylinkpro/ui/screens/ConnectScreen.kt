package com.thelensstory.sonylinkpro.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thelensstory.sonylinkpro.model.CameraMode
import com.thelensstory.sonylinkpro.model.ConnectionState
import com.thelensstory.sonylinkpro.ui.theme.CardDark
import com.thelensstory.sonylinkpro.ui.theme.SonyOrange
import com.thelensstory.sonylinkpro.ui.theme.SuccessGreen

@Composable
fun ConnectScreen(
    connectionState: ConnectionState,
    onDirectPtp: (String, CameraMode) -> Unit,
    onConnectWifi: (String, String, String, CameraMode) -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sonylink_camera_prefs", Context.MODE_PRIVATE) }

    var selectedMode by remember { mutableStateOf(CameraMode.REMOTE_SHOOT) }
    var ip by remember { mutableStateOf(prefs.getString("camera_ip", "192.168.122.1") ?: "192.168.122.1") }
    var ssid by remember { mutableStateOf(prefs.getString("camera_ssid", "DIRECT-") ?: "DIRECT-") }
    var password by remember { mutableStateOf(prefs.getString("camera_pass", "") ?: "") }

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
    }
}
