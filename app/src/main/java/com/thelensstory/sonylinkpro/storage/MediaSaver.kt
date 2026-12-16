package com.thelensstory.sonylinkpro.storage

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.thelensstory.sonylinkpro.model.FileCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.OutputStream

class MediaSaver(private val context: Context) {

    suspend fun saveCameraFile(
        fileName: String,
        category: FileCategory,
        bytes: ByteArray
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val (collection, mimeType, relativeDir) = when (category) {
                FileCategory.PHOTO_JPG -> Triple(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    "image/jpeg",
                    "${Environment.DIRECTORY_PICTURES}/SonyLinkPro"
                )
                FileCategory.VIDEO_MP4 -> Triple(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    "video/mp4",
                    "${Environment.DIRECTORY_MOVIES}/SonyLinkPro"
                )
                FileCategory.RAW_ARW -> Triple(
                    MediaStore.Files.getContentUri("external"),
                    "image/x-sony-arw",
                    "${Environment.DIRECTORY_DOCUMENTS}/SonyLinkPro/RAW"
                )
                FileCategory.ALL -> Triple(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    "application/octet-stream",
                    "${Environment.DIRECTORY_DOWNLOADS}/SonyLinkPro"
                )
            }

            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }

            val uri = resolver.insert(collection, values)
                ?: throw IllegalStateException("MediaStore file create nahi ho payi")

            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: throw IllegalStateException("OutputStream open nahi hua")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            Result.success("$relativeDir/$fileName")
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: e.javaClass.simpleName))
        }
    }

    /**
     * Streams large files (150 MB - 4 GB+ videos) directly into MediaStore storage
     * without holding the file in RAM. Fully wrapped in try/catch with automatic
     * Downloads fallback so it NEVER crashes the app on any Android version/ROM.
     */
    suspend fun saveCameraFileStream(
        fileName: String,
        category: FileCategory,
        streamWriter: suspend (OutputStream) -> Result<Long>
    ): Result<String> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var createdUri: android.net.Uri? = null
        try {
            val (collection, mimeType, relativeDir) = when (category) {
                FileCategory.PHOTO_JPG -> Triple(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    "image/jpeg",
                    "${Environment.DIRECTORY_PICTURES}/SonyLinkPro"
                )
                FileCategory.VIDEO_MP4 -> Triple(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    "video/mp4",
                    "${Environment.DIRECTORY_MOVIES}/SonyLinkPro"
                )
                FileCategory.RAW_ARW -> Triple(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    } else {
                        MediaStore.Files.getContentUri("external")
                    },
                    "application/octet-stream",
                    "${Environment.DIRECTORY_DOWNLOADS}/SonyLinkPro/RAW"
                )
                FileCategory.ALL -> Triple(
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI
                    } else {
                        MediaStore.Files.getContentUri("external")
                    },
                    "application/octet-stream",
                    "${Environment.DIRECTORY_DOWNLOADS}/SonyLinkPro"
                )
            }

            var usedRelativeDir = relativeDir
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativeDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
            }

            // Primary insert; if ROM/MediaStore rejects collection or MIME, fallback to Downloads
            createdUri = runCatching { resolver.insert(collection, values) }.getOrNull()
            if (createdUri == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                usedRelativeDir = "${Environment.DIRECTORY_DOWNLOADS}/SonyLinkPro"
                val fbValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, usedRelativeDir)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                createdUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, fbValues)
            }

            val uri = createdUri
                ?: return@withContext Result.failure(IllegalStateException("Storage file create nahi ho payi"))

            val rawOut = resolver.openOutputStream(uri, "w")
                ?: resolver.openOutputStream(uri)
                ?: throw IllegalStateException("Storage OutputStream open nahi hua")

            val writeResult = BufferedOutputStream(rawOut, 262144).use { bufferedOut ->
                val res = streamWriter(bufferedOut)
                bufferedOut.flush()
                res
            }

            if (writeResult.isFailure) {
                runCatching { resolver.delete(uri, null, null) }
                return@withContext Result.failure(
                    writeResult.exceptionOrNull() ?: Exception("Transfer interrupted")
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                runCatching { resolver.update(uri, doneValues, null, null) }
            }
            Result.success("$usedRelativeDir/$fileName")
        } catch (t: Throwable) {
            createdUri?.let { uri -> runCatching { resolver.delete(uri, null, null) } }
            Result.failure(Exception(t.message ?: t.javaClass.simpleName))
        }
    }
}
