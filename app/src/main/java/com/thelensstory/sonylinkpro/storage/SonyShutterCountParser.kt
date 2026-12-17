package com.thelensstory.sonylinkpro.storage

import android.content.Context
import android.net.Uri
import java.io.InputStream

data class ShutterCountResult(
    val cameraMake: String,
    val cameraModel: String,
    val shutterCount: Int?,
    val ratedLife: Int,
    val dateTime: String,
    val sourceTag: String,
    val errorNote: String? = null
)

/**
 * 100% Offline Pure-Kotlin Sony Shutter Count Extractor (JPG & RAW .ARW).
 * Uses ExifTool's reverse-engineered Sony MakerNote byte-substitution cipher
 * (encrypted = plain^3 mod 249) and model-aware Tag 0x9050 / 0x940F / 0x2010 / 0x9400 offsets.
 */
object SonyShutterCountParser {

    // Exact 246-byte encrypted search list from ExifTool Sony.pm Decipher()
    private val cipherSearchList = intArrayOf(
        0x08, 0x1b, 0x40, 0x7d, 0xd8, 0x5e, 0x0e, 0xe7, 0x04, 0x56, 0xea, 0xcd, 0x05, 0x8a, 0x70, 0xb6,
        0x69, 0x88, 0x20, 0x30, 0xbe, 0xd7, 0x81, 0xbb, 0x92, 0x0c, 0x28, 0xec, 0x6c, 0xa0, 0x95, 0x51,
        0xd3, 0x2f, 0x5d, 0x6a, 0x5c, 0x39, 0x07, 0xc5, 0x87, 0x4c, 0x1a, 0xf0, 0xe2, 0xef, 0x24, 0x79,
        0x02, 0xb7, 0xac, 0xe0, 0x60, 0x2b, 0x47, 0xba, 0x91, 0xcb, 0x75, 0x8e, 0x23, 0x33, 0xc4, 0xe3,
        0x96, 0xdc, 0xc2, 0x4e, 0x7f, 0x62, 0xf6, 0x4f, 0x65, 0x45, 0xee, 0x74, 0xcf, 0x13, 0x38, 0x4b,
        0x52, 0x53, 0x54, 0x5b, 0x6e, 0x93, 0xd0, 0x32, 0xb1, 0x61, 0x41, 0x57, 0xa9, 0x44, 0x27, 0x58,
        0xdd, 0xc3, 0x10, 0xbc, 0xdb, 0x73, 0x83, 0x18, 0x31, 0xd4, 0x15, 0xe5, 0x5f, 0x7b, 0x46, 0xbf,
        0xf3, 0xe8, 0xa4, 0x2d, 0x82, 0xb0, 0xbd, 0xaf, 0x8c, 0x5a, 0x1f, 0xda, 0x9f, 0x6d, 0x4a, 0x3c,
        0x49, 0x77, 0xcc, 0x55, 0x11, 0x06, 0x3a, 0xb3, 0x7e, 0x9a, 0x14, 0xe4, 0x25, 0xc8, 0xe1, 0x76,
        0x86, 0x1e, 0x3d, 0xe9, 0x36, 0x1c, 0xa1, 0xd2, 0xb5, 0x50, 0xa2, 0xb8, 0x98, 0x48, 0xc7, 0x29,
        0x66, 0x8b, 0x9e, 0xa5, 0xa6, 0xa7, 0xae, 0xc1, 0xe6, 0x2a, 0x85, 0x0b, 0xb4, 0x94, 0xaa, 0x03,
        0x97, 0x7a, 0xab, 0x37, 0x1d, 0x63, 0x16, 0x35, 0xc6, 0xd6, 0x6b, 0x84, 0x2e, 0x68, 0x3f, 0xb2,
        0xce, 0x99, 0x19, 0x4d, 0x42, 0xf7, 0x80, 0xd5, 0x0a, 0x17, 0x09, 0xdf, 0xad, 0x72, 0x34, 0xf2,
        0xc0, 0x9d, 0x8f, 0x9c, 0xca, 0x26, 0xa8, 0x64, 0x59, 0x8d, 0x0d, 0xd1, 0xed, 0x67, 0x3e, 0x78,
        0x22, 0x3b, 0xc9, 0xd9, 0x71, 0x90, 0x43, 0x89, 0x6f, 0xf4, 0x2c, 0x0f, 0xa3, 0xf5, 0x12, 0xeb,
        0x9b, 0x21, 0x7c, 0xb9, 0xde, 0xf1
    )

    private val decipherLut = ByteArray(256).apply {
        for (i in 0 until 256) this[i] = i.toByte()
        for (i in cipherSearchList.indices) {
            this[cipherSearchList[i]] = (i + 2).toByte()
        }
    }

    fun parseFromUri(context: Context, uri: Uri): ShutterCountResult {
        return try {
            // Only need the first 512 KB of a JPG or ARW file to read EXIF + Sony MakerNote
            val bytes = context.contentResolver.openInputStream(uri)?.use { readPrefix(it, 512 * 1024) }
                ?: return ShutterCountResult("", "", null, 100000, "", "", "Could not open file.")
            parseFromBytes(bytes)
        } catch (e: Exception) {
            ShutterCountResult("", "", null, 100000, "", "", "Read error: ${e.message}")
        }
    }

    private fun readPrefix(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArray(maxBytes)
        var total = 0
        while (total < maxBytes) {
            val r = input.read(out, total, maxBytes - total)
            if (r <= 0) break
            total += r
        }
        return if (total == maxBytes) out else out.copyOf(total)
    }

    fun parseFromBytes(data: ByteArray): ShutterCountResult {
        if (data.size < 16) {
            return ShutterCountResult("", "", null, 100000, "", "", "File is too small or empty.")
        }

        val tiffStart = findTiffHeaderOffset(data)
        if (tiffStart < 0 || tiffStart + 8 > data.size) {
            return ShutterCountResult("", "", null, 100000, "", "", "No EXIF metadata found. Please choose an unedited original JPG or RAW (.ARW) directly from your Sony camera.")
        }

        val littleEndian = data[tiffStart] == 'I'.code.toByte() && data[tiffStart + 1] == 'I'.code.toByte()
        val ifd0Rel = readU32(data, tiffStart + 4, littleEndian).toInt()
        val ifd0Abs = tiffStart + ifd0Rel

        var make = ""
        var model = ""
        var dateTime = ""
        var exifIfdOffset = -1

        walkIfd(data, ifd0Abs, littleEndian) { tag, type, count, valOrOff, entryValPos ->
            when (tag) {
                0x010F -> make = readAscii(data, tiffStart, count, valOrOff, entryValPos)
                0x0110 -> model = readAscii(data, tiffStart, count, valOrOff, entryValPos)
                0x0132 -> dateTime = readAscii(data, tiffStart, count, valOrOff, entryValPos)
                0x8769 -> exifIfdOffset = tiffStart + valOrOff
            }
        }

        if (exifIfdOffset < 0 || exifIfdOffset >= data.size) {
            return ShutterCountResult(make, model, null, estimateRatedLife(model), dateTime, "", "No ExifIFD found (metadata may have been stripped).")
        }

        var makerNoteOffset = -1
        var makerNoteLen = 0

        walkIfd(data, exifIfdOffset, littleEndian) { tag, _, count, valOrOff, entryValPos ->
            when (tag) {
                0x9003 -> if (dateTime.isEmpty()) dateTime = readAscii(data, tiffStart, count, valOrOff, entryValPos)
                0x927C -> {
                    makerNoteOffset = tiffStart + valOrOff
                    makerNoteLen = count
                }
            }
        }

        if (makerNoteOffset < 0 || makerNoteLen < 16 || makerNoteOffset + 12 > data.size) {
            return ShutterCountResult(
                make, model, null, estimateRatedLife(model), dateTime, "",
                "Sony MakerNote missing. WhatsApp/edited photos strip shutter count — use an original JPG or ARW from your camera."
            )
        }

        val mnEnd = (makerNoteOffset + makerNoteLen).coerceAtMost(data.size)
        val makerNote = data.copyOfRange(makerNoteOffset, mnEnd)

        // Sony MakerNote header can be "SONY DSC \0\0\0" (12 bytes) or start directly with IFD (ARW)
        val sonyIfdStart = when {
            makerNote.size > 14 && String(makerNote, 0, 8, Charsets.US_ASCII) == "SONY DSC" -> 12
            else -> 0
        }

        // Check for models without mechanical shutter (e.g. ZV-E10 II, ZV-E1, ZV-1F)
        val modelUpper = model.uppercase()
        if (modelUpper.contains("ZV-E10M2") || modelUpper.contains("ZV-E1 ") || modelUpper == "ZV-E1" || modelUpper.contains("ZV-1F")) {
            return ShutterCountResult(
                make, model, null, 0, dateTime, "",
                "$model uses an electronic-only shutter and has no mechanical shutter count."
            )
        }

        // Sony MakerNote sub-block offsets can be relative to TIFF header (ARW/some JPG) OR relative to MakerNote start
        val subBlocks = HashMap<Int, Pair<Int, Int>>() // tag -> (offsetVal, count)
        walkIfd(makerNote, sonyIfdStart, true) { tag, _, count, valOrOff, _ ->
            if (tag == 0x9050 || tag == 0x940F || tag == 0x2010 || tag == 0x9400) {
                subBlocks[tag] = valOrOff to count
            }
        }

        fun extractDecryptedBlock(tag: Int): ByteArray? {
            val (offVal, cnt) = subBlocks[tag] ?: return null
            val len = cnt.coerceIn(0, 16384)
            if (len < 64) return null

            // Prefer TIFF-relative offset (standard for Sony ARW & modern JPG), fallback to MakerNote-relative
            val rawSlice: ByteArray? = when {
                tiffStart + offVal >= 0 && tiffStart + offVal + 64 <= data.size &&
                    (tiffStart + offVal >= makerNoteOffset && tiffStart + offVal < mnEnd) -> {
                    val end = (tiffStart + offVal + len).coerceAtMost(data.size)
                    data.copyOfRange(tiffStart + offVal, end)
                }
                offVal >= 0 && offVal + 64 <= makerNote.size -> {
                    val end = (offVal + len).coerceAtMost(makerNote.size)
                    makerNote.copyOfRange(offVal, end)
                }
                tiffStart + offVal >= 0 && tiffStart + offVal + 64 <= data.size -> {
                    val end = (tiffStart + offVal + len).coerceAtMost(data.size)
                    data.copyOfRange(tiffStart + offVal, end)
                }
                else -> null
            }
            if (rawSlice == null) return null
            val dec = ByteArray(rawSlice.size)
            for (i in rawSlice.indices) {
                dec[i] = decipherLut[rawSlice[i].toInt() and 0xFF]
            }
            return dec
        }

        val rated = estimateRatedLife(model)

        // 1. Tag 0x9050 (Modern Sony Alpha & ZV-E10 Mark I)
        extractDecryptedBlock(0x9050)?.let { dec ->
            val preferredOffsets = when {
                modelUpper.contains("7M4") || modelUpper.contains("7CM2") || modelUpper.contains("7CR") ||
                    modelUpper.contains("6700") || modelUpper.contains("7RM5") || modelUpper.contains("9M3") ->
                    listOf(0x000A, 0x003A, 0x0032)
                modelUpper.contains("ZV-E10") || modelUpper.contains("6400") || modelUpper.contains("6600") ||
                    modelUpper.contains("6100") || modelUpper.contains("7M3") || modelUpper.contains("7RM3") ||
                    modelUpper.contains("7RM4") || modelUpper.contains("7C") || modelUpper.contains("7SM3") ||
                    modelUpper.contains("ILCE-1") || modelUpper.contains("ILCE-9") ->
                    listOf(0x003A, 0x0032, 0x000A)
                else -> listOf(0x0032, 0x003A, 0x000A)
            }
            for (off in preferredOffsets) {
                val c = readValidSonyCount(dec, off)
                if (c != null) {
                    return ShutterCountResult(
                        cameraMake = make.ifEmpty { "SONY" },
                        cameraModel = model.ifEmpty { "Sony Camera" },
                        shutterCount = c,
                        ratedLife = rated,
                        dateTime = dateTime,
                        sourceTag = "Tag 0x9050 @ 0x${off.toString(16)}"
                    )
                }
            }
        }

        // 2. Tag 0x940F (ILCE-6000 & similar — repeating cluster scan)
        extractDecryptedBlock(0x940F)?.let { dec ->
            val c = findRepeatingClusterCount(dec)
            if (c != null) {
                return ShutterCountResult(make.ifEmpty { "SONY" }, model.ifEmpty { "Sony Camera" }, c, rated, dateTime, "Tag 0x940F")
            }
        }

        // 3. Tag 0x2010 (SLT / NEX)
        extractDecryptedBlock(0x2010)?.let { dec ->
            val c = readValidSonyCount(dec, 0x0032) ?: readValidSonyCount(dec, 0x003A)
            if (c != null) {
                return ShutterCountResult(make.ifEmpty { "SONY" }, model.ifEmpty { "Sony Camera" }, c, rated, dateTime, "Tag 0x2010")
            }
        }

        // 4. Tag 0x9400 fallback
        extractDecryptedBlock(0x9400)?.let { dec ->
            val c = findRepeatingClusterCount(dec)
            if (c != null) {
                return ShutterCountResult(make.ifEmpty { "SONY" }, model.ifEmpty { "Sony Camera" }, c, rated, dateTime, "Tag 0x9400")
            }
        }

        return ShutterCountResult(
            make, model, null, rated, dateTime, "",
            "Could not locate encrypted Sony ShutterCount tag in this file."
        )
    }

    private fun readValidSonyCount(dec: ByteArray, offset: Int): Int? {
        if (offset < 0 || offset + 4 > dec.size) return null
        val raw = readU32(dec, offset, true)
        if (raw == 0xFFFFFFFFL || raw == 0L) return null
        val count = (raw and 0x00FFFFFFL).toInt()
        return if (count in 1..5_000_000) count else null
    }

    private fun findRepeatingClusterCount(dec: ByteArray): Int? {
        val seen = HashMap<Int, Int>()
        var i = 0
        while (i + 4 <= dec.size) {
            val v = readU32(dec, i, true).toInt()
            if (v in 10..5_000_000) {
                val prev = seen[v]
                if (prev != null && i - prev in 4..240) {
                    return v
                }
                seen[v] = i
            }
            i += 2
        }
        return null
    }

    private fun findTiffHeaderOffset(data: ByteArray): Int {
        // Case A: Raw TIFF / Sony .ARW file ("II*\0" or "MM\0*")
        if (data.size >= 8 && isTiffHeader(data, 0)) return 0

        // Case B: JPEG file (FF D8 ...) -> scan APP1 "Exif\0\0"
        if (data.size >= 16 && (data[0].toInt() and 0xFF) == 0xFF && (data[1].toInt() and 0xFF) == 0xD8) {
            var pos = 2
            while (pos + 4 < data.size) {
                if ((data[pos].toInt() and 0xFF) != 0xFF) break
                val marker = data[pos + 1].toInt() and 0xFF
                if (marker == 0xDA || marker == 0xD9) break // Start of scan / EOI
                val segLen = ((data[pos + 2].toInt() and 0xFF) shl 8) or (data[pos + 3].toInt() and 0xFF)
                if (segLen < 2) break
                if (marker == 0xE1 && pos + 10 < data.size) {
                    if (data[pos + 4] == 'E'.code.toByte() &&
                        data[pos + 5] == 'x'.code.toByte() &&
                        data[pos + 6] == 'i'.code.toByte() &&
                        data[pos + 7] == 'f'.code.toByte()
                    ) {
                        val tiffOff = pos + 10
                        if (isTiffHeader(data, tiffOff)) return tiffOff
                    }
                }
                pos += 2 + segLen
            }
        }
        return -1
    }

    private fun isTiffHeader(data: ByteArray, off: Int): Boolean {
        if (off + 8 > data.size) return false
        val ii = data[off] == 'I'.code.toByte() && data[off + 1] == 'I'.code.toByte() &&
            data[off + 2].toInt() == 42 && data[off + 3].toInt() == 0
        val mm = data[off] == 'M'.code.toByte() && data[off + 1] == 'M'.code.toByte() &&
            data[off + 2].toInt() == 0 && data[off + 3].toInt() == 42
        return ii || mm
    }

    private fun walkIfd(
        data: ByteArray,
        ifdOffset: Int,
        le: Boolean,
        visitor: (tag: Int, type: Int, count: Int, valOrOff: Int, entryValPos: Int) -> Unit
    ) {
        if (ifdOffset < 0 || ifdOffset + 2 > data.size) return
        val numEntries = readU16(data, ifdOffset, le)
        if (numEntries <= 0 || numEntries > 400) return
        var pos = ifdOffset + 2
        for (i in 0 until numEntries) {
            if (pos + 12 > data.size) break
            val tag = readU16(data, pos, le)
            val type = readU16(data, pos + 2, le)
            val count = readU32(data, pos + 4, le).toInt()
            val valOrOff = readU32(data, pos + 8, le).toInt()
            visitor(tag, type, count, valOrOff, pos + 8)
            pos += 12
        }
    }

    private fun readAscii(data: ByteArray, tiffStart: Int, count: Int, valOrOff: Int, entryValPos: Int): String {
        val len = count.coerceIn(0, 128)
        if (len == 0) return ""
        val start = if (len <= 4) entryValPos else tiffStart + valOrOff
        if (start < 0 || start + len > data.size) return ""
        return String(data, start, len, Charsets.US_ASCII).trim('\u0000', ' ')
    }

    private fun readU16(d: ByteArray, o: Int, le: Boolean): Int {
        val b0 = d[o].toInt() and 0xFF
        val b1 = d[o + 1].toInt() and 0xFF
        return if (le) b0 or (b1 shl 8) else (b0 shl 8) or b1
    }

    private fun readU32(d: ByteArray, o: Int, le: Boolean): Long {
        val b0 = (d[o].toInt() and 0xFF).toLong()
        val b1 = (d[o + 1].toInt() and 0xFF).toLong()
        val b2 = (d[o + 2].toInt() and 0xFF).toLong()
        val b3 = (d[o + 3].toInt() and 0xFF).toLong()
        return if (le) b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        else (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
    }

    private fun estimateRatedLife(model: String): Int {
        val u = model.uppercase()
        return when {
            u.contains("ILCE-1") || u.contains("ILCE-9") || u.contains("7RM4") || u.contains("7RM5") -> 500_000
            u.contains("7M3") || u.contains("7M4") || u.contains("7RM3") || u.contains("7SM3") ||
                u.contains("6400") || u.contains("6600") || u.contains("6700") -> 200_000
            else -> 100_000 // ZV-E10, A6000, A6100, A7C, etc.
        }
    }
}
