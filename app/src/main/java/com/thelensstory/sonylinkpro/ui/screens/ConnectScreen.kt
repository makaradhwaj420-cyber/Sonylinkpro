package com.thelensstory.sonylinkpro.ui.screens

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
    var selectedMode by remember { mutableStateOf(CameraMode.REMOTE_SHOOT) }
    var ip by remember { mutableStateOf("192.168.122.1") }
    var ssid by remember { mutableStateOf("DIRECT-") }
    var password by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("SonyLink Pro v4", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Auto-Switch File Transfer + Built-in Offline AI Voice", fontSize = 13.sp, color = Color(0xFF9CA3AF))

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
                    is ConnectionState.ConnectingWifi -> "Joining Wi-Fi: ${connectionState.ssid}..."
                    is ConnectionState.ConnectingPtp -> "Connecting PTP/IP: ${connectionState.ip}..."
                    is ConnectionState.Connected -> "Connected (${connectionState.mode.label})"
                    is ConnectionState.Error -> "Error: ${connectionState.message}"
                }
                Text(statusText, fontWeight = FontWeight.SemiBold, color = Color.White, fontSize = 14.sp)
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("One-Tap Connect", fontWeight = FontWeight.Bold, color = SonyOrange)
                Text(
                    "Connect hone ke baad Files tab par tap karte hi camera apne aap Wireless File Transfer mode par switch ho jayega!",
                    fontSize = 12.sp,
                    color = Color(0xFFD1D5DB)
                )

                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("Camera IP (Default 192.168.122.1)") },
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
                        onClick = { onDirectPtp(ip, selectedMode) },
                        colors = ButtonDefaults.buttonColors(containerColor = SonyOrange),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Connect to Sony Camera")
                    }
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = CardDark),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Auto Wi-Fi Join (Optional)", fontWeight = FontWeight.Bold, color = Color.White)
                OutlinedTextField(
                    value = ssid,
                    onValueChange = { ssid = it },
                    label = { Text("Camera SSID (DIRECT-...)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Wi-Fi Password") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedButton(
                    onClick = { onConnectWifi(ssid, password, ip, selectedMode) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Join Wi-Fi & Connect")
                }
            }
        }
    }
}
