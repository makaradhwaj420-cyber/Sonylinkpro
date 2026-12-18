package com.thelensstory.sonylinkpro.model

import android.graphics.Bitmap
import java.text.SimpleDateFormat
import java.util.Locale

enum class CameraMode(val label: String) {
    REMOTE_SHOOT("Live Control & AI"),
    FILE_TRANSFER("SD Card File Transfer")
}

enum class FileCategory(val label: String) {
    ALL("All"),
    PHOTO_JPG("JPG Photos"),
    RAW_ARW("RAW (.ARW)"),
    VIDEO_MP4("Videos")
}

data class CameraFile(
    val objectHandle: Int,
    val fileName: String,
    val sizeBytes: Long,
    val objectFormat: Int,
    val category: FileCategory,
    val captureDateRaw: String = "",
    val thumbnail: Bitmap? = null,
    val isDownloaded: Boolean = false
) {
    val formattedSize: String
        get() = when {
            sizeBytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", sizeBytes / (1024.0 * 1024.0 * 1024.0))
            sizeBytes >= 1024L * 1024L -> String.format("%.1f MB", sizeBytes / (1024.0 * 1024.0))
            sizeBytes >= 1024L -> String.format("%.0f KB", sizeBytes / 1024.0)
            else -> "$sizeBytes B"
        }

    /**
     * Converts PTP/IP ISO-like date string ("20261218T194512") into compact "18 Dec • 7:45 PM".
     */
    val formattedDateTime: String
        get() {
            val clean = captureDateRaw.trim()
            if (clean.length < 15 || !clean.contains("T")) return ""
            return runCatching {
                val parser = SimpleDateFormat("yyyyMMdd'T'HHmmss", Locale.US)
                val date = parser.parse(clean.substring(0, 15)) ?: return ""
                SimpleDateFormat("dd MMM • h:mm a", Locale.US).format(date)
            }.getOrDefault("")
        }
}

sealed class ConnectionState {
    data object Disconnected : ConnectionState()
    data class ConnectingWifi(val ssid: String) : ConnectionState()
    data class ConnectingPtp(val ip: String) : ConnectionState()
    data class Connected(val cameraName: String, val ip: String, val mode: CameraMode) : ConnectionState()
    data class Error(val message: String) : ConnectionState()
}

data class CameraSettings(
    val shootingMode: String = "M",
    val iso: String = "AUTO",
    val shutterSpeed: String = "--",
    val aperture: String = "--",
    val whiteBalance: String = "AWB",
    val exposureComp: String = "0.0 EV",
    val batteryPercent: Int = -1,
    val fileFormat: String = "--",
    val imageSize: String = "--",
    val aspectRatio: String = "--",
    val focusMode: String = "--",
    val driveMode: String = "--",
    val meteringMode: String = "--",
    val droMode: String = "--",
    val colorTemp: String = "--",
    val flashMode: String = "--",
    val flashComp: String = "--",
    val pictureEffect: String = "--",
    val showGrid: Boolean = true,
    val isRecording: Boolean = false,
    val isCapturing: Boolean = false,
    val autoSaveShots: Boolean = true,
    val liveViewDebug: String = "Waiting..."
)

data class TransferProgress(
    val isTransferring: Boolean = false,
    val currentFileName: String = "",
    val completedCount: Int = 0,
    val totalCount: Int = 0,
    val currentFileProgress: Float = 0f
)

data class AiExportProgress(
    val isExporting: Boolean = false,
    val stageLabel: String = "",
    val progress: Float = 0f
)
