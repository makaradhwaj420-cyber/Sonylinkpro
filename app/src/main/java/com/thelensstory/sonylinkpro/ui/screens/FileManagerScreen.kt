package com.thelensstory.sonylinkpro.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.RawOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thelensstory.sonylinkpro.model.CameraFile
import com.thelensstory.sonylinkpro.model.FileCategory
import com.thelensstory.sonylinkpro.model.TransferProgress
import com.thelensstory.sonylinkpro.ui.theme.CardDark
import com.thelensstory.sonylinkpro.ui.theme.SonyOrange
import com.thelensstory.sonylinkpro.ui.theme.SuccessGreen

@Composable
fun FileManagerScreen(
    files: List<CameraFile>,
    selectedHandles: Set<Int>,
    transferProgress: TransferProgress,
    onRefresh: () -> Unit,
    onAutoImportClick: () -> Unit,
    onToggleSelect: (Int) -> Unit,
    onSelectAll: (FileCategory) -> Unit,
    onClearSelection: () -> Unit,
    onDownloadSelected: () -> Unit,
    onRequestThumb: (Int) -> Unit
) {
    var activeTab by remember { mutableStateOf(FileCategory.ALL) }

    val filtered = remember(files, activeTab) {
        if (activeTab == FileCategory.ALL) files else files.filter { it.category == activeTab }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Camera File Manager", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("${filtered.size} items • ${selectedHandles.size} selected", fontSize = 12.sp, color = Color(0xFF9CA3AF))
            }
            Row {
                TextButton(onClick = {
                    if (selectedHandles.isEmpty()) onSelectAll(activeTab) else onClearSelection()
                }) {
                    Text(if (selectedHandles.isEmpty()) "Select All" else "Clear", color = SonyOrange)
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Scan SD Card", tint = Color.White)
                }
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(FileCategory.entries) { cat ->
                FilterChip(
                    selected = activeTab == cat,
                    onClick = { activeTab = cat },
                    label = { Text(cat.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SonyOrange,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        if (transferProgress.isTransferring) {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardDark),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Downloading (${transferProgress.completedCount + 1}/${transferProgress.totalCount}): ${transferProgress.currentFileName}",
                        fontSize = 12.sp,
                        color = Color.White
                    )
                    LinearProgressIndicator(
                        progress = { transferProgress.currentFileProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = SonyOrange
                    )
                }
            }
        }

        if (filtered.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Neeche button dabate hi camera apne aap Wireless Data Transfer mode me chala jayega aur saari SD card photos/videos dikh jayengi.",
                    color = Color(0xFF9CA3AF),
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = onAutoImportClick, colors = ButtonDefaults.buttonColors(containerColor = SonyOrange)) {
                    Text("Import Camera Images (Auto-Switch)")
                }
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filtered, key = { it.objectHandle }) { file ->
                    val isSelected = selectedHandles.contains(file.objectHandle)
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) Color(0xFF262D3D) else CardDark
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().clickable { onToggleSelect(file.objectHandle) }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF0D0F14)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (file.thumbnail != null) {
                                    Image(
                                        bitmap = file.thumbnail.asImageBitmap(),
                                        contentDescription = file.fileName,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                } else {
                                    LaunchedEffect(file.objectHandle) {
                                        onRequestThumb(file.objectHandle)
                                    }
                                    val icon = when (file.category) {
                                        FileCategory.VIDEO_MP4 -> Icons.Default.Movie
                                        FileCategory.RAW_ARW -> Icons.Default.RawOn
                                        else -> Icons.Default.Image
                                    }
                                    Icon(icon, contentDescription = null, tint = SonyOrange)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.fileName, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                Text("${file.category.label} • ${file.formattedSize}", color = Color(0xFF9CA3AF), fontSize = 12.sp)
                            }
                            if (file.isDownloaded) {
                                Icon(Icons.Default.CheckCircle, contentDescription = "Saved", tint = SuccessGreen)
                            }
                            Checkbox(checked = isSelected, onCheckedChange = { onToggleSelect(file.objectHandle) })
                        }
                    }
                }
            }
        }

        if (selectedHandles.isNotEmpty() && !transferProgress.isTransferring) {
            Button(
                onClick = onDownloadSelected,
                colors = ButtonDefaults.buttonColors(containerColor = SonyOrange),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Download ${selectedHandles.size} Files (Original Quality)")
            }
        }
    }
}
