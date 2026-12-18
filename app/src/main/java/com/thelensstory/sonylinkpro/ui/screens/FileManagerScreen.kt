package com.thelensstory.sonylinkpro.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RawOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thelensstory.sonylinkpro.ai.TrackingAspectMode
import com.thelensstory.sonylinkpro.model.AiExportProgress
import com.thelensstory.sonylinkpro.model.CameraFile
import com.thelensstory.sonylinkpro.model.FileCategory
import com.thelensstory.sonylinkpro.model.TransferProgress
import com.thelensstory.sonylinkpro.ui.theme.CardDark
import com.thelensstory.sonylinkpro.ui.theme.SonyOrange
import com.thelensstory.sonylinkpro.ui.theme.SuccessGreen

private data class AlbumBucket(
    val category: FileCategory,
    val title: String,
    val icon: ImageVector,
    val count: Int,
    val coverFile: CameraFile?
)

@Composable
fun FileManagerScreen(
    files: List<CameraFile>,
    selectedHandles: Set<Int>,
    transferProgress: TransferProgress,
    onRefresh: () -> Unit,
    onAutoImportClick: () -> Unit,
    onToggleSelect: (Int) -> Unit,
    onSetSelected: (Int, Boolean) -> Unit,
    onSelectAll: (FileCategory) -> Unit,
    onClearSelection: () -> Unit,
    onDownloadSelected: () -> Unit,
    onRequestThumb: (Int) -> Unit,
    aiExportProgress: AiExportProgress = AiExportProgress(),
    onPickVideoForAiExport: (TrackingAspectMode) -> Unit = {}
) {
    // null = Modern Albums Home (All / Photos / Videos / RAW); non-null = 3-col Grid inside that album
    var openAlbum by remember { mutableStateOf<FileCategory?>(null) }

    val jpgFiles = remember(files) { files.filter { it.category == FileCategory.PHOTO_JPG } }
    val vidFiles = remember(files) { files.filter { it.category == FileCategory.VIDEO_MP4 } }
    val rawFiles = remember(files) { files.filter { it.category == FileCategory.RAW_ARW } }

    val albums = remember(files, jpgFiles, vidFiles, rawFiles) {
        listOf(
            AlbumBucket(FileCategory.ALL, "All Media", Icons.Default.PhotoLibrary, files.size, files.firstOrNull()),
            AlbumBucket(FileCategory.PHOTO_JPG, "Photos", Icons.Default.Image, jpgFiles.size, jpgFiles.firstOrNull()),
            AlbumBucket(FileCategory.VIDEO_MP4, "Videos", Icons.Default.Movie, vidFiles.size, vidFiles.firstOrNull()),
            AlbumBucket(FileCategory.RAW_ARW, "RAW (.ARW)", Icons.Default.RawOn, rawFiles.size, rawFiles.firstOrNull())
        )
    }

    val activeAlbum = openAlbum
    val filtered = remember(files, activeAlbum) {
        when (activeAlbum) {
            null, FileCategory.ALL -> files
            else -> files.filter { it.category == activeAlbum }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0C10))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // ============================================================
        // TOP HEADER (Albums Home vs Inside Album 3-Col Grid)
        // ============================================================
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (activeAlbum != null) {
                    IconButton(onClick = { openAlbum = null }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back to Albums", tint = Color.White)
                    }
                }
                Column {
                    Text(
                        text = when (activeAlbum) {
                            null -> "Camera Albums"
                            FileCategory.ALL -> "All Media"
                            FileCategory.PHOTO_JPG -> "Photos (JPG)"
                            FileCategory.VIDEO_MP4 -> "Videos (MP4)"
                            FileCategory.RAW_ARW -> "RAW (.ARW)"
                        },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = if (activeAlbum == null) {
                            "${files.size} items live • ${selectedHandles.size} selected"
                        } else {
                            "${filtered.size} items • ${selectedHandles.size} selected (Hold & slide to multi-select)"
                        },
                        fontSize = 11.sp,
                        color = Color(0xFF9CA3AF)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (activeAlbum != null || selectedHandles.isNotEmpty()) {
                    TextButton(onClick = {
                        if (selectedHandles.isEmpty()) {
                            onSelectAll(activeAlbum ?: FileCategory.ALL)
                        } else {
                            onClearSelection()
                        }
                    }) {
                        Text(
                            text = if (selectedHandles.isEmpty()) "Select All" else "Clear",
                            color = SonyOrange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (activeAlbum == null || activeAlbum == FileCategory.VIDEO_MP4) {
                    TextButton(onClick = { onPickVideoForAiExport(TrackingAspectMode.SHORTS_9_16) }, enabled = !aiExportProgress.isExporting) {
                        Text(
                            text = if (aiExportProgress.isExporting) "${(aiExportProgress.progress * 100).toInt()}%" else "AI 9:16",
                            color = Color(0xFF38BDF8),
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Default.Refresh, contentDescription = "Scan SD Card", tint = Color.White)
                }
            }
        }

        // ============================================================
        // LIVE DOWNLOAD PROGRESS CARD
        // ============================================================
        if (aiExportProgress.isExporting) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF101824)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(aiExportProgress.stageLabel, fontSize = 12.sp, color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(
                        progress = { aiExportProgress.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = Color(0xFF00B8D4)
                    )
                }
            }
        }

        if (transferProgress.isTransferring) {
            Card(
                colors = CardDefaults.cardColors(containerColor = CardDark),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "Downloading (${transferProgress.completedCount + 1}/${transferProgress.totalCount}): ${transferProgress.currentFileName}",
                            fontSize = 12.sp,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${(transferProgress.currentFileProgress * 100).toInt()}%",
                            fontSize = 12.sp,
                            color = SonyOrange,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    LinearProgressIndicator(
                        progress = { transferProgress.currentFileProgress },
                        modifier = Modifier.fillMaxWidth(),
                        color = SonyOrange
                    )
                }
            }
        }

        // ============================================================
        // EMPTY STATE (Auto-Switch to Wireless Data Transfer)
        // ============================================================
        if (files.isEmpty()) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Tap the button below to switch your camera into Wireless Data Transfer mode and load all SD card photos, videos, and RAW files live.",
                    color = Color(0xFF9CA3AF),
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = onAutoImportClick, colors = ButtonDefaults.buttonColors(containerColor = SonyOrange)) {
                    Text("Import Camera Images (Auto-Switch)")
                }
            }
        } else if (activeAlbum == null) {
            // ============================================================
            // MODERN ALBUMS VIEW (Just like Phone Gallery!)
            // ============================================================
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(albums, key = { it.category.name }) { album ->
                    val cover = album.coverFile
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openAlbum = album.category },
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(CardDark)
                                .border(1.dp, Color(0xFF232834), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (cover?.thumbnail != null) {
                                Image(
                                    bitmap = cover.thumbnail.asImageBitmap(),
                                    contentDescription = album.title,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            } else {
                                if (cover != null) {
                                    LaunchedEffect(cover.objectHandle) {
                                        onRequestThumb(cover.objectHandle)
                                    }
                                }
                                Icon(
                                    imageVector = album.icon,
                                    contentDescription = album.title,
                                    tint = SonyOrange,
                                    modifier = Modifier.size(44.dp)
                                )
                            }

                            // Subtle bottom-right badge
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xBB000000))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "${album.count}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        Text(
                            text = album.title,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${album.count} items",
                            color = Color(0xFF9CA3AF),
                            fontSize = 11.sp
                        )
                    }
                }
            }
        } else {
            // ============================================================
            // 3-COLUMN GALLERY GRID WITH HOLD & SLIDE MULTI-SELECT!
            // ============================================================
            val gridState = rememberLazyGridState()
            val latestFiltered by rememberUpdatedState(filtered)
            val latestSelected by rememberUpdatedState(selectedHandles)
            var dragTargetSelected by remember { mutableStateOf(true) }
            var lastDraggedIndex by remember { mutableIntStateOf(-1) }

            fun findGridIndexAt(pos: Offset): Int {
                val visible = gridState.layoutInfo.visibleItemsInfo
                for (item in visible) {
                    val left = item.offset.x.toFloat()
                    val top = item.offset.y.toFloat()
                    val right = left + item.size.width.toFloat()
                    val bottom = top + item.size.height.toFloat()
                    if (pos.x in left..right && pos.y in top..bottom) {
                        return item.index
                    }
                }
                return -1
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                modifier = Modifier
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startOffset ->
                                val idx = findGridIndexAt(startOffset)
                                if (idx in latestFiltered.indices) {
                                    val h = latestFiltered[idx].objectHandle
                                    dragTargetSelected = !latestSelected.contains(h)
                                    onSetSelected(h, dragTargetSelected)
                                    lastDraggedIndex = idx
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val idx = findGridIndexAt(change.position)
                                if (idx in latestFiltered.indices && idx != lastDraggedIndex) {
                                    val from = if (lastDraggedIndex >= 0) minOf(lastDraggedIndex, idx) else idx
                                    val to = if (lastDraggedIndex >= 0) maxOf(lastDraggedIndex, idx) else idx
                                    for (i in from..to) {
                                        if (i in latestFiltered.indices) {
                                            onSetSelected(latestFiltered[i].objectHandle, dragTargetSelected)
                                        }
                                    }
                                    lastDraggedIndex = idx
                                }
                            },
                            onDragEnd = { lastDraggedIndex = -1 },
                            onDragCancel = { lastDraggedIndex = -1 }
                        )
                    },
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                items(filtered, key = { it.objectHandle }) { file ->
                    val isSelected = selectedHandles.contains(file.objectHandle)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF151821))
                            .border(
                                width = if (isSelected) 2.5.dp else 0.dp,
                                color = if (isSelected) SonyOrange else Color.Transparent,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .clickable { onToggleSelect(file.objectHandle) },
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
                            Icon(icon, contentDescription = null, tint = SonyOrange, modifier = Modifier.size(28.dp))
                        }

                        // Subtle dark scrim when selected
                        if (isSelected) {
                            Box(modifier = Modifier.fillMaxSize().background(Color(0x33FF6D00)))
                        }

                        // Top-right selection checkbox (just like phone gallery)
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(5.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (isSelected) SonyOrange else Color(0x88000000))
                                .border(1.5.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }

                        // Top-left downloaded green tick
                        if (file.isDownloaded) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Saved",
                                tint = SuccessGreen,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(5.dp)
                                    .size(18.dp)
                            )
                        }

                        // Bottom bar: Date & Time + MP4/RAW badge + File size
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color(0xAA000000))
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            if (file.formattedDateTime.isNotEmpty()) {
                                Text(
                                    text = file.formattedDateTime,
                                    color = Color(0xFFFDE68A),
                                    fontSize = 7.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val tag = when (file.category) {
                                    FileCategory.VIDEO_MP4 -> "MP4"
                                    FileCategory.RAW_ARW -> "RAW"
                                    else -> "JPG"
                                }
                                Text(
                                    text = tag,
                                    color = if (file.category == FileCategory.VIDEO_MP4) SonyOrange else Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = file.formattedSize,
                                    color = Color(0xFFE5E7EB),
                                    fontSize = 9.sp,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // ============================================================
        // BOTTOM DOWNLOAD BAR
        // ============================================================
        if (selectedHandles.isNotEmpty() && !transferProgress.isTransferring) {
            Button(
                onClick = onDownloadSelected,
                colors = ButtonDefaults.buttonColors(containerColor = SonyOrange),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Download ${selectedHandles.size} Files (Original Quality)", fontWeight = FontWeight.Bold)
            }
        }
    }
}
