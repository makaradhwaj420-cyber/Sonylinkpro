package com.thelensstory.sonylinkpro.ptpip

import android.net.Network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.thelensstory.sonylinkpro.model.CameraFile
import com.thelensstory.sonylinkpro.model.CameraMode
import com.thelensstory.sonylinkpro.model.FileCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

data class ParsedCameraStatus(
    val shootingMode: String? = null,
    val iso: String? = null,
    val shutterSpeed: String? = null,
    val aperture: String? = null,
    val whiteBalance: String? = null,
    val exposureComp: String? = null,
    val batteryPercent: Int? = null,
    val fileFormat: String? = null,
    val imageSize: String? = null,
    val aspectRatio: String? = null,
    val focusMode: String? = null,
    val driveMode: String? = null,
    val meteringMode: String? = null,
    val droMode: String? = null,
    val colorTemp: String? = null,
    val flashMode: String? = null,
    val flashComp: String? = null,
    val pictureEffect: String? = null,
    val isRecording: Boolean? = null
)

data class CapturedShot(
    val fileName: String,
    val bytes: ByteArray,
    val category: FileCategory
)

data class LiveViewResult(
    val bitmap: Bitmap?,
    val statusInfo: String
)

class PtpIpClient {

    companion object {
        const val DEFAULT_PORT = 15740

        private const val PKT_INIT_CMD_REQ = 1
        private const val PKT_INIT_CMD_ACK = 2
        private const val PKT_INIT_EVENT_REQ = 3
        private const val PKT_INIT_EVENT_ACK = 4
        private const val PKT_CMD_REQ = 6
        private const val PKT_CMD_RESP = 7
        private const val PKT_START_DATA = 9
        private const val PKT_DATA = 10
        private const val PKT_END_DATA = 12

        // Standard PTP Operation Codes
        private const val OP_OPEN_SESSION = 0x1002
        private const val OP_CLOSE_SESSION = 0x1003
        private const val OP_GET_STORAGE_IDS = 0x1004
        private const val OP_GET_OBJECT_HANDLES = 0x1007
        private const val OP_GET_OBJECT_INFO = 0x1008
        private const val OP_GET_OBJECT = 0x1009
        private const val OP_GET_THUMB = 0x100A

        // Sony Official SDIO Opcodes (Creators' App / Imaging Edge protocol for ZV-E10)
        private const val OP_SONY_SDIO_CONNECT = 0x9201
        private const val OP_SONY_SDIO_GET_EXT_DEVICE_INFO = 0x9202
        private const val OP_SONY_SET_EXT_PROP_VALUE = 0x9205
        private const val OP_SONY_CONTROL_DEVICE = 0x9207
        private const val OP_SONY_GET_ALL_EXT_PROP_INFO = 0x9209
        private const val OP_SONY_SDIO_OPEN_SESSION = 0x9210
        private const val OP_SONY_SDIO_SET_CONTENTS_TRANSFER_MODE = 0x9212

        // Sony Storage & Special Object Handles
        private const val STORAGE_MEDIA_1 = 0x00010001
        private const val HANDLE_CAPTURED_IMAGE = 0xFFFFC001.toInt()
        private const val HANDLE_LIVE_VIEW = 0xFFFFC002.toInt()

        // Sony Function Modes for SDIO_OpenSession (0x9210)
        private const val FUNC_MODE_REMOTE_CONTROL = 0
        private const val FUNC_MODE_CONTENTS_TRANSFER = 1

        private const val PROP_SHUTTER_HALF = 0xD2C1
        private const val PROP_SHUTTER_FULL = 0xD2C2
        private const val PROP_MOVIE_REC = 0xD2C8

        const val PROP_ISO = 0xD21E
        const val PROP_SHUTTER_SPEED = 0xD20D
        const val PROP_APERTURE = 0x5007
        const val PROP_WHITE_BALANCE = 0x5005
        const val PROP_EXPOSURE_MODE = 0x500E

        // Full Sony ZV-E10 Mark I PTP/IP Properties (verified Sony SDIO extensions)
        const val PROP_FILE_FORMAT = 0x5004
        const val PROP_FOCUS_MODE = 0x500A
        const val PROP_METERING_MODE = 0x500B
        const val PROP_FLASH_MODE = 0x500C
        const val PROP_EXPOSURE_COMP = 0x5010
        const val PROP_DRIVE_MODE = 0x5013
        const val PROP_FLASH_COMP = 0xD200
        const val PROP_DRO = 0xD201
        const val PROP_IMAGE_SIZE = 0xD203
        const val PROP_COLOR_TEMP = 0xD20F
        const val PROP_ASPECT_RATIO = 0xD211
        const val PROP_BATTERY = 0xD218
        const val PROP_PICTURE_EFFECT = 0xD21B
        const val PROP_MOVIE_REC_STATE = 0xD21D

        // Sony ZV-E10 Direct Action Controls (0x9207)
        const val CTRL_AF_ON = 0xD2C1
        const val CTRL_AE_LOCK = 0xD2C3
        const val CTRL_FOCUS_MAG = 0xD2CB
        const val CTRL_FOCUS_MAG_CANCEL = 0xD2CC
        const val CTRL_MF_NEAR = 0xD2D7
        const val CTRL_MF_FAR = 0xD2D8
        const val CTRL_AWB_LOCK = 0xD2D9
        const val CTRL_ZOOM_OPERATION = 0xD2DD

        // Sony ZV-E10 ExposureProgramMode (0x500E, UINT16)
        const val MODE_IAUTO = 0x8000
        const val MODE_P = 0x0002
        const val MODE_A = 0x0003
        const val MODE_S = 0x0004
        const val MODE_M = 0x0001
        const val MODE_MOVIE_M = 0x8053
        const val MODE_SQ = 0x8054

        private const val RESP_OK = 0x2001
    }

    private var cmdSocket: Socket? = null
    private var eventSocket: Socket? = null
    private var cmdIn: DataInputStream? = null
    private var cmdOut: OutputStream? = null

    private var transactionId = 1
    private var sessionId = 1
    private val ioMutex = Mutex()
    private val propValueSizes = HashMap<Int, Int>()
    private val propCurrentVals = HashMap<Int, Long>()
    private val propEnumLists = HashMap<Int, List<Long>>()
    private var liveViewPrimed = false
    @Volatile var cancelScanRequested: Boolean = false

    var isConnected: Boolean = false
        private set
    var activeMode: CameraMode = CameraMode.REMOTE_SHOOT
        private set
    var connectedIp: String = "192.168.122.1"
        private set

    @Volatile
    var cameraNetwork: Network? = null

    suspend fun connect(
        ip: String = "192.168.122.1",
        mode: CameraMode = CameraMode.REMOTE_SHOOT,
        port: Int = DEFAULT_PORT
    ): Result<String> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            try {
                disconnectInternal()

                val cSocket = runCatching { cameraNetwork?.socketFactory?.createSocket() }.getOrNull() ?: Socket()
                cSocket.connect(InetSocketAddress(ip, port), 6000)
                cSocket.soTimeout = 15000
                cSocket.tcpNoDelay = true
                cSocket.keepAlive = true
                cSocket.receiveBufferSize = 524288
                cSocket.sendBufferSize = 262144
                cmdSocket = cSocket
                cmdIn = DataInputStream(BufferedInputStream(cSocket.getInputStream(), 262144))
                cmdOut = cSocket.getOutputStream()

                val guid = UUID.randomUUID()
                val nameBytes = "SonyLinkPro\u0000".toByteArray(Charsets.UTF_16LE)
                val initLen = 8 + 16 + nameBytes.size + 4
                val initBuf = ByteBuffer.allocate(initLen).order(ByteOrder.LITTLE_ENDIAN)
                initBuf.putInt(initLen)
                initBuf.putInt(PKT_INIT_CMD_REQ)
                initBuf.putLong(guid.mostSignificantBits)
                initBuf.putLong(guid.leastSignificantBits)
                initBuf.put(nameBytes)
                initBuf.putInt(0x00010000)
                cmdOut!!.write(initBuf.array())
                cmdOut!!.flush()

                val (ackType, ackPayload) = readPacket()
                if (ackType != PKT_INIT_CMD_ACK || ackPayload.size < 4) {
                    throw IllegalStateException("Camera rejected PTP/IP InitCommand (type=$ackType)")
                }
                val connectionNumber = ByteBuffer.wrap(ackPayload).order(ByteOrder.LITTLE_ENDIAN).int

                val eSocket = runCatching { cameraNetwork?.socketFactory?.createSocket() }.getOrNull() ?: Socket()
                eSocket.connect(InetSocketAddress(ip, port), 6000)
                eSocket.soTimeout = 15000
                eSocket.keepAlive = true
                eventSocket = eSocket
                val evBuf = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                evBuf.putInt(12)
                evBuf.putInt(PKT_INIT_EVENT_REQ)
                evBuf.putInt(connectionNumber)
                eSocket.getOutputStream().write(evBuf.array())
                eSocket.getOutputStream().flush()

                val evIn = DataInputStream(BufferedInputStream(eSocket.getInputStream()))
                val evLen = readIntLE(evIn)
                val evType = readIntLE(evIn)
                if (evLen > 8) {
                    val rest = ByteArray(evLen - 8)
                    evIn.readFully(rest)
                }
                if (evType != PKT_INIT_EVENT_ACK) {
                    throw IllegalStateException("Camera rejected PTP/IP Event channel")
                }

                transactionId = 1
                openSessionForMode(mode)

                connectedIp = ip
                activeMode = mode
                isConnected = true
                Result.success("Sony Camera ($ip)")
            } catch (e: Exception) {
                disconnectInternal()
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    /**
     * Switches ZV-E10 seamlessly between Remote Control and Wireless Contents Transfer
     * using Sony's official SDIO_OpenSession (0x9210) + SDIO_SetContentsTransferMode (0x9212)!
     */
    suspend fun switchFunctionMode(newMode: CameraMode): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected) {
            return@withContext connect(connectedIp, newMode).map { Unit }
        }
        ioMutex.withLock {
            try {
                runCatching { sendCommand(OP_CLOSE_SESSION, intArrayOf()) }
                Thread.sleep(200)
                openSessionForMode(newMode)
                activeMode = newMode
                liveViewPrimed = false
                Result.success(Unit)
            } catch (e: Exception) {
                // If socket reset during mode switch, reconnect cleanly in target mode
                disconnectInternal()
                Result.failure(e)
            }
        }
    }

    private fun openSessionForMode(mode: CameraMode) {
        val targetFunc = if (mode == CameraMode.FILE_TRANSFER) {
            FUNC_MODE_CONTENTS_TRANSFER
        } else {
            FUNC_MODE_REMOTE_CONTROL
        }

        // Try Sony SDIO_OpenSession (0x9210) with function mode first; fallback to standard 0x1002
        val sdioOpen = runCatching {
            sendCommand(OP_SONY_SDIO_OPEN_SESSION, intArrayOf(sessionId, targetFunc))
        }.getOrNull()

        if (sdioOpen == null || sdioOpen.responseCode != RESP_OK) {
            sendCommand(OP_OPEN_SESSION, intArrayOf(sessionId))
        }

        if (mode == CameraMode.REMOTE_SHOOT) {
            runCatching {
                sendCommand(OP_SONY_SDIO_CONNECT, intArrayOf(1, 0, 0))
                sendCommand(OP_SONY_SDIO_CONNECT, intArrayOf(2, 0, 0))
                sendCommand(OP_SONY_SDIO_GET_EXT_DEVICE_INFO, intArrayOf(0xC8))
                sendCommand(OP_SONY_SDIO_CONNECT, intArrayOf(3, 0, 0))
            }
        } else {
            // Tell Sony ZV-E10: "Phone selects images" -> Camera displays "Operating from the smartphone..."
            // and exposes STORAGE_MEDIA_1 (0x00010001) with ALL SD card photos & videos!
            runCatching {
                sendCommand(OP_SONY_SDIO_SET_CONTENTS_TRANSFER_MODE, intArrayOf(2, 1, 0))
            }
            Thread.sleep(300)
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        ioMutex.withLock { disconnectInternal() }
    }

    private fun disconnectInternal() {
        isConnected = false
        liveViewPrimed = false
        runCatching {
            if (cmdSocket?.isConnected == true) sendCommand(OP_CLOSE_SESSION, intArrayOf())
        }
        runCatching { cmdSocket?.close() }
        runCatching { eventSocket?.close() }
        cmdSocket = null
        eventSocket = null
        cmdIn = null
        cmdOut = null
    }

    suspend fun fetchLiveViewFrame(): LiveViewResult = withContext(Dispatchers.IO) {
        if (!isConnected || activeMode != CameraMode.REMOTE_SHOOT) {
            return@withContext LiveViewResult(null, "Not in Live Control mode")
        }
        // Step 1: Fetch raw JPEG bytes while holding ioMutex as briefly as possible.
        // Skip redundant GetObjectInfo after first primed frame -> cuts Wi-Fi round-trips in half!
        val fetchPair: Pair<ByteArray?, String?> = ioMutex.withLock {
            try {
                if (!liveViewPrimed) {
                    runCatching { sendCommand(OP_GET_OBJECT_INFO, intArrayOf(HANDLE_LIVE_VIEW)) }
                }
                var resp = sendCommand(OP_GET_OBJECT, intArrayOf(HANDLE_LIVE_VIEW))
                val firstBytes = resp.data
                if (resp.responseCode != RESP_OK || firstBytes == null || firstBytes.isEmpty()) {
                    liveViewPrimed = false
                    runCatching { sendCommand(OP_GET_OBJECT_INFO, intArrayOf(HANDLE_LIVE_VIEW)) }
                    resp = sendCommand(OP_GET_OBJECT, intArrayOf(HANDLE_LIVE_VIEW))
                }
                val bytes = resp.data
                if (resp.responseCode != RESP_OK || bytes == null || bytes.isEmpty()) {
                    Pair(null, "LV resp 0x${resp.responseCode.toString(16)} (${bytes?.size ?: 0} B)")
                } else {
                    liveViewPrimed = true
                    Pair(bytes, null)
                }
            } catch (e: Exception) {
                liveViewPrimed = false
                Pair(null, "LV err: ${e.message ?: e.javaClass.simpleName}")
            }
        }

        val frameBytes = fetchPair.first
            ?: return@withContext LiveViewResult(null, fetchPair.second ?: "Empty LV frame")

        // Step 2: Decode JPEG OFF the socket mutex on Dispatchers.Default using fast RGB_565!
        withContext(Dispatchers.Default) {
            val soiIndex = findJpegStart(frameBytes)
            if (soiIndex >= 0) {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                    inScaled = false
                }
                val bmp = BitmapFactory.decodeByteArray(
                    frameBytes, soiIndex, frameBytes.size - soiIndex, opts
                )
                if (bmp != null) {
                    LiveViewResult(bmp, "LIVE ${bmp.width}x${bmp.height}")
                } else {
                    LiveViewResult(null, "JPEG decode failed")
                }
            } else {
                LiveViewResult(null, "No JPEG SOI in ${frameBytes.size}B")
            }
        }
    }

    suspend fun capturePhotoAndDrain(): Result<CapturedShot?> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(Exception("Not connected"))
        ioMutex.withLock {
            try {
                sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(PROP_SHUTTER_HALF), shortToLE(2))
                Thread.sleep(400)
                sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(PROP_SHUTTER_FULL), shortToLE(2))
                Thread.sleep(250)
                sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(PROP_SHUTTER_FULL), shortToLE(1))
                Thread.sleep(80)
                sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(PROP_SHUTTER_HALF), shortToLE(1))

                var drainedShot: CapturedShot? = null
                for (attempt in 0 until 12) {
                    Thread.sleep(350)
                    val infoResp = runCatching {
                        sendCommand(OP_GET_OBJECT_INFO, intArrayOf(HANDLE_CAPTURED_IMAGE))
                    }.getOrNull()

                    if (infoResp != null && infoResp.responseCode == RESP_OK && infoResp.data != null && infoResp.data.size >= 54) {
                        val parsedInfo = parseObjectInfo(HANDLE_CAPTURED_IMAGE, infoResp.data)
                        val objResp = runCatching {
                            sendCommand(OP_GET_OBJECT, intArrayOf(HANDLE_CAPTURED_IMAGE))
                        }.getOrNull()

                        if (objResp != null && objResp.responseCode == RESP_OK && objResp.data != null && objResp.data.isNotEmpty()) {
                            val fname = parsedInfo?.fileName?.ifBlank { "SONY_${System.currentTimeMillis()}.JPG" }
                                ?: "SONY_${System.currentTimeMillis()}.JPG"
                            val cat = parsedInfo?.category?.takeIf { it != FileCategory.ALL } ?: FileCategory.PHOTO_JPG
                            drainedShot = CapturedShot(fname, objResp.data, cat)
                            break
                        }
                    }
                }
                Result.success(drainedShot)
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    suspend fun toggleVideoRecording(): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(Exception("Not connected"))
        ioMutex.withLock {
            try {
                sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(PROP_MOVIE_REC), shortToLE(2))
                Thread.sleep(180)
                sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(PROP_MOVIE_REC), shortToLE(1))
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    suspend fun stepCameraSetting(propCode: Int, step: Int): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(Exception("Not connected"))
        ioMutex.withLock {
            try {
                var resp = sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(propCode), shortToLE(step))
                if (resp.responseCode != RESP_OK && propCode == PROP_ISO) {
                    val pad = byteArrayOf(
                        (step and 0xFF).toByte(),
                        ((step ushr 8) and 0xFF).toByte(),
                        0, 0
                    )
                    resp = sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(propCode), pad)
                }
                // Fallback: step through the camera's own 0x9209 enum list via 0x9205
                if (resp.responseCode != RESP_OK) {
                    val enums = propEnumLists[propCode]
                    val cur = propCurrentVals[propCode]
                    val vSize = propValueSizes[propCode] ?: if (propCode == PROP_APERTURE) 2 else 4
                    if (enums != null && enums.isNotEmpty() && cur != null) {
                        val idx = enums.indexOf(cur)
                        val nextIdx = if (idx >= 0) {
                            (idx + step).coerceIn(0, enums.lastIndex)
                        } else 0
                        val targetVal = enums[nextIdx]
                        val payload = valueToLE(targetVal, vSize)
                        val setResp = sendCommandWithData(OP_SONY_SET_EXT_PROP_VALUE, intArrayOf(propCode), payload)
                        if (setResp.responseCode != RESP_OK) {
                            return@withContext Result.failure(
                                Exception("Setting locked (0x${setResp.responseCode.toString(16)})")
                            )
                        }
                    } else {
                        return@withContext Result.failure(
                            Exception("Control resp 0x${resp.responseCode.toString(16)}")
                        )
                    }
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    fun formatPropValue(propCode: Int, value: Long): String {
        return when (propCode) {
            PROP_EXPOSURE_MODE -> when (value.toInt() and 0xFFFF) {
                MODE_IAUTO -> "iAuto"
                MODE_P -> "P"
                MODE_A -> "A"
                MODE_S -> "S"
                MODE_M -> "M"
                MODE_MOVIE_M -> "Movie"
                MODE_SQ -> "S&Q"
                else -> "Mode 0x${value.toString(16)}"
            }
            PROP_ISO -> {
                val v = (value and 0xFFFFFFL).toInt()
                if (v == 0xFFFFFF || v == 0) "AUTO" else v.toString()
            }
            PROP_APERTURE -> {
                val f = value.toInt()
                if (f > 0) String.format("F%.1f", f / 100.0) else "--"
            }
            PROP_SHUTTER_SPEED -> {
                val num = ((value ushr 16) and 0xFFFFL).toInt()
                val den = (value and 0xFFFFL).toInt()
                when {
                    num <= 0 || den <= 0 -> "--"
                    den == 1 -> "${num}\""
                    num == 1 -> "1/$den"
                    else -> String.format("%.1f\"", num.toDouble() / den.toDouble())
                }
            }
            PROP_EXPOSURE_COMP -> {
                val ev = value.toShort().toInt()
                String.format("%+.1f", ev / 1000.0)
            }
            PROP_WHITE_BALANCE -> when (value.toInt()) {
                0x0002 -> "AWB"
                0x0004 -> "Daylight"
                0x8011 -> "Shade"
                0x8010 -> "Cloudy"
                0x0006 -> "Tungsten"
                0x0007 -> "Flash"
                0x8012 -> "Kelvin"
                else -> "WB"
            }
            PROP_FOCUS_MODE -> when (value.toInt()) {
                0x0001 -> "MF"
                0x0002 -> "AF-S"
                0x8004 -> "AF-C"
                0x8005 -> "AF-A"
                0x8006 -> "DMF"
                else -> "AF"
            }
            PROP_DRIVE_MODE -> when (value.toInt()) {
                0x0001 -> "Single"
                0x0002 -> "Cont. Hi"
                0x8012 -> "Cont. Lo"
                0x8015 -> "Cont. Mid"
                0x8010 -> "Cont. Hi+"
                0x8004 -> "Self 10s"
                0x8005 -> "Self 2s"
                else -> "Drive 0x${value.toString(16)}"
            }
            PROP_METERING_MODE -> when (value.toInt()) {
                0x0001 -> "Multi"
                0x0002 -> "Center"
                0x0003 -> "Spot"
                0x8003 -> "Entire Avg"
                0x8004 -> "Highlight"
                else -> "Meter"
            }
            PROP_DRO -> when (value.toInt()) {
                0x0001 -> "OFF"
                0x001F -> "DRO Auto"
                0x0011 -> "DRO Lv1"
                0x0012 -> "DRO Lv2"
                0x0013 -> "DRO Lv3"
                0x0014 -> "DRO Lv4"
                0x0015 -> "DRO Lv5"
                0x0020 -> "HDR Auto"
                else -> "DRO 0x${value.toString(16)}"
            }
            PROP_FLASH_MODE -> when (value.toInt()) {
                0x0000 -> "Off"
                0x0001 -> "Auto"
                0x0003 -> "Fill-Flash"
                0x8003 -> "Slow Sync"
                0x8032 -> "Rear Sync"
                else -> "Flash"
            }
            PROP_FLASH_COMP -> {
                val fc = value.toShort().toInt()
                String.format("%+.1f EV", fc / 1000.0)
            }
            PROP_COLOR_TEMP -> "${value.toInt()}K"
            PROP_FILE_FORMAT -> when (value.toInt()) {
                0x0002 -> "JPEG Std"
                0x0003 -> "JPEG Fine"
                0x0004 -> "JPEG X.Fine"
                0x0010 -> "RAW"
                0x0012 -> "RAW+Std"
                0x0013 -> "RAW+Fine"
                0x0014 -> "RAW+X.Fine"
                else -> "Fmt 0x${value.toString(16)}"
            }
            PROP_IMAGE_SIZE -> when (value.toInt()) {
                1 -> "L: 24M"
                2 -> "M: 12M"
                3 -> "S: 6M"
                else -> "Size $value"
            }
            PROP_ASPECT_RATIO -> when (value.toInt()) {
                1 -> "3:2"
                2 -> "16:9"
                3 -> "4:3"
                4 -> "1:1"
                else -> "Aspect $value"
            }
            PROP_PICTURE_EFFECT -> if (value.toInt() == 0x8000 || value.toInt() == 0) "Off" else "FX 0x${value.toString(16)}"
            else -> value.toString()
        }
    }

    fun getPropertyOptions(propCode: Int): List<Pair<Long, String>> {
        val list = propEnumLists[propCode] ?: return emptyList()
        return list.map { v -> v to formatPropValue(propCode, v) }
    }

    suspend fun setCameraSettingDirect(propCode: Int, targetVal: Long): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(Exception("Not connected"))
        ioMutex.withLock {
            try {
                val vSize = propValueSizes[propCode] ?: when (propCode) {
                    PROP_APERTURE, PROP_EXPOSURE_COMP, PROP_EXPOSURE_MODE, PROP_WHITE_BALANCE,
                    PROP_FOCUS_MODE, PROP_DRIVE_MODE, PROP_METERING_MODE, PROP_FLASH_MODE,
                    PROP_FLASH_COMP, PROP_DRO, PROP_COLOR_TEMP, PROP_FILE_FORMAT, PROP_PICTURE_EFFECT -> 2
                    PROP_IMAGE_SIZE, PROP_ASPECT_RATIO -> 1
                    else -> 4
                }
                val payload = valueToLE(targetVal, vSize)
                val resp = sendCommandWithData(OP_SONY_SET_EXT_PROP_VALUE, intArrayOf(propCode), payload)
                if (resp.responseCode == RESP_OK) {
                    propCurrentVals[propCode] = targetVal
                    return@withContext Result.success(Unit)
                }
                // Fallback: step delta via OP_SONY_CONTROL_DEVICE if camera prefers stepping
                val enums = propEnumLists[propCode]
                val cur = propCurrentVals[propCode]
                if (enums != null && cur != null) {
                    val curIdx = enums.indexOf(cur)
                    val targetIdx = enums.indexOf(targetVal)
                    if (curIdx >= 0 && targetIdx >= 0 && curIdx != targetIdx) {
                        val delta = (targetIdx - curIdx).coerceIn(-20, 20)
                        val stepResp = sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(propCode), shortToLE(delta))
                        if (stepResp.responseCode == RESP_OK) {
                            propCurrentVals[propCode] = targetVal
                            return@withContext Result.success(Unit)
                        }
                    }
                }
                Result.failure(Exception("Setting rejected (0x${resp.responseCode.toString(16)})"))
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    suspend fun setShootingMode(modeCode: Int): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(Exception("Not connected"))
        ioMutex.withLock {
            try {
                // ZV-E10 ExposureProgramMode (0x500E) is UINT16 (2 bytes) via 0x9205
                val vSize = propValueSizes[PROP_EXPOSURE_MODE] ?: 2
                val resp = sendCommandWithData(
                    OP_SONY_SET_EXT_PROP_VALUE,
                    intArrayOf(PROP_EXPOSURE_MODE),
                    valueToLE(modeCode.toLong() and 0xFFFFL, vSize)
                )
                if (resp.responseCode != RESP_OK) {
                    return@withContext Result.failure(
                        Exception("Mode change rejected (0x${resp.responseCode.toString(16)})")
                    )
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    suspend fun setWhiteBalance(wbCode: Int): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(Exception("Not connected"))
        ioMutex.withLock {
            try {
                sendCommandWithData(OP_SONY_SET_EXT_PROP_VALUE, intArrayOf(PROP_WHITE_BALANCE), shortToLE(wbCode))
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    suspend fun triggerControlButton(ctrlCode: Int, holdMs: Long = 180L): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected) return@withContext Result.failure(Exception("Not connected"))
        ioMutex.withLock {
            try {
                sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(ctrlCode), shortToLE(2))
                Thread.sleep(holdMs)
                sendCommandWithData(OP_SONY_CONTROL_DEVICE, intArrayOf(ctrlCode), shortToLE(1))
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    /**
     * Sony ZV-E10 Power Zoom control (SDIO_ControlDevice 0xD2DD, INT8: -7..-1 Wide, 0 Stop, +1..+7 Tele).
     */
    suspend fun setZoomOperation(speed: Int): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected || activeMode != CameraMode.REMOTE_SHOOT) {
            return@withContext Result.failure(Exception("Not in Live Control mode"))
        }
        ioMutex.withLock {
            try {
                val clamped = speed.coerceIn(-7, 7).toByte()
                sendCommandWithData(
                    OP_SONY_CONTROL_DEVICE,
                    intArrayOf(CTRL_ZOOM_OPERATION),
                    byteArrayOf(clamped)
                )
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    suspend fun pulseZoom(speed: Int, durationMs: Long): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConnected || activeMode != CameraMode.REMOTE_SHOOT) {
            return@withContext Result.failure(Exception("Not in Live Control mode"))
        }
        val clamped = speed.coerceIn(-7, 7).toByte()
        val totalMs = durationMs.coerceIn(120L, 2600L)
        try {
            // Re-send zoom command every 180 ms without holding ioMutex during sleep,
            // so Live View stays smooth AND Sony PZ lens motor stays smoothly engaged!
            var elapsed = 0L
            while (elapsed < totalMs) {
                ioMutex.withLock {
                    sendCommandWithData(
                        OP_SONY_CONTROL_DEVICE,
                        intArrayOf(CTRL_ZOOM_OPERATION),
                        byteArrayOf(clamped)
                    )
                }
                val slice = minOf(180L, totalMs - elapsed)
                kotlinx.coroutines.delay(slice)
                elapsed += slice
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(e.message ?: e.javaClass.simpleName))
        } finally {
            ioMutex.withLock {
                runCatching {
                    sendCommandWithData(
                        OP_SONY_CONTROL_DEVICE,
                        intArrayOf(CTRL_ZOOM_OPERATION),
                        byteArrayOf(0)
                    )
                }
            }
        }
    }

    suspend fun fetchThumbnail(objectHandle: Int): Bitmap? = withContext(Dispatchers.IO) {
        if (!isConnected || activeMode != CameraMode.FILE_TRANSFER) return@withContext null
        val thumbBytes: ByteArray? = ioMutex.withLock {
            runCatching {
                sendCommand(OP_GET_THUMB, intArrayOf(objectHandle)).data
            }.getOrNull()
        }
        val bytes = thumbBytes ?: return@withContext null
        withContext(Dispatchers.Default) {
            runCatching {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                    inScaled = false
                }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            }.getOrNull()
        }
    }

    suspend fun readCameraStatus(): ParsedCameraStatus? = withContext(Dispatchers.IO) {
        if (!isConnected || activeMode != CameraMode.REMOTE_SHOOT) return@withContext null
        ioMutex.withLock {
            try {
                val resp = sendCommand(OP_SONY_GET_ALL_EXT_PROP_INFO, intArrayOf())
                val data = resp.data ?: return@withContext null
                parseSonyExtProps(data)
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun parseSonyExtProps(data: ByteArray): ParsedCameraStatus {
        if (data.size < 8) return ParsedCameraStatus()
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val count = bb.int
        bb.int

        var modeStr: String? = null
        var isoStr: String? = null
        var shutterStr: String? = null
        var apertureStr: String? = null
        var wbStr: String? = null
        var evStr: String? = null
        var batteryPct: Int? = null
        var fileFmtStr: String? = null
        var imgSizeStr: String? = null
        var aspectStr: String? = null
        var focusStr: String? = null
        var driveStr: String? = null
        var meterStr: String? = null
        var droStr: String? = null
        var kelvinStr: String? = null
        var flashModeStr: String? = null
        var flashCompStr: String? = null
        var picEffectStr: String? = null
        var recState: Boolean? = null

        for (i in 0 until count.coerceAtMost(200)) {
            if (bb.remaining() < 6) break
            val propCode = bb.short.toInt() and 0xFFFF
            val dataType = bb.short.toInt() and 0xFFFF
            bb.get()
            bb.get()

            val valueSize = when (dataType) {
                0x0001, 0x0002 -> 1
                0x0003, 0x0004 -> 2
                0x0005, 0x0006 -> 4
                0x0007, 0x0008 -> 8
                else -> -1
            }
            if (valueSize <= 0 || bb.remaining() < valueSize * 2 + 1) break

            bb.position(bb.position() + valueSize)

            val currentVal: Long = when (valueSize) {
                1 -> (bb.get().toInt() and 0xFF).toLong()
                2 -> (bb.short.toInt() and 0xFFFF).toLong()
                4 -> (bb.int.toLong() and 0xFFFFFFFFL)
                8 -> bb.long
                else -> 0L
            }

            propValueSizes[propCode] = valueSize
            propCurrentVals[propCode] = currentVal

            when (propCode) {
                PROP_EXPOSURE_MODE -> {
                    modeStr = when (currentVal.toInt() and 0xFFFF) {
                        MODE_IAUTO -> "iAuto"
                        MODE_P -> "P"
                        MODE_A -> "A"
                        MODE_S -> "S"
                        MODE_M -> "M"
                        MODE_MOVIE_M -> "Movie"
                        MODE_SQ -> "S&Q"
                        else -> null
                    }
                }
                PROP_ISO -> {
                    val v = (currentVal and 0xFFFFFFL).toInt()
                    isoStr = if (v == 0xFFFFFF || v == 0) "AUTO" else v.toString()
                }
                PROP_APERTURE -> {
                    val f = currentVal.toInt()
                    if (f > 0) apertureStr = String.format("f/%.1f", f / 100.0)
                }
                PROP_SHUTTER_SPEED -> {
                    val num = ((currentVal ushr 16) and 0xFFFFL).toInt()
                    val den = (currentVal and 0xFFFFL).toInt()
                    if (num > 0 && den > 0) {
                        shutterStr = if (den == 1) "${num}s" else "$num/$den"
                    }
                }
                PROP_WHITE_BALANCE -> {
                    wbStr = when (currentVal.toInt()) {
                        0x0002 -> "AWB"
                        0x0004 -> "Daylight"
                        0x8011 -> "Shade"
                        0x8010 -> "Cloudy"
                        0x0006 -> "Tungsten"
                        0x0007 -> "Flash"
                        0x8012 -> "Kelvin"
                        else -> "WB"
                    }
                }
                PROP_EXPOSURE_COMP -> {
                    val signedEv = currentVal.toShort().toInt()
                    evStr = String.format("%+.1f EV", signedEv / 1000.0)
                }
                PROP_BATTERY -> {
                    val pct = currentVal.toInt() and 0xFF
                    if (pct in 0..100) batteryPct = pct
                }
                PROP_FILE_FORMAT -> {
                    fileFmtStr = when (currentVal.toInt()) {
                        0x0002 -> "JPEG Std"
                        0x0003 -> "JPEG Fine"
                        0x0004 -> "JPEG X.Fine"
                        0x0010 -> "RAW"
                        0x0012 -> "RAW+Std"
                        0x0013 -> "RAW+Fine"
                        0x0014 -> "RAW+X.Fine"
                        else -> "Fmt 0x${currentVal.toString(16)}"
                    }
                }
                PROP_IMAGE_SIZE -> {
                    imgSizeStr = when (currentVal.toInt()) {
                        1 -> "L: 24M"
                        2 -> "M: 12M"
                        3 -> "S: 6.0M"
                        else -> "Size ${currentVal.toInt()}"
                    }
                }
                PROP_ASPECT_RATIO -> {
                    aspectStr = when (currentVal.toInt()) {
                        1 -> "3:2"
                        2 -> "16:9"
                        3 -> "4:3"
                        4 -> "1:1"
                        else -> "Ratio ${currentVal.toInt()}"
                    }
                }
                PROP_FOCUS_MODE -> {
                    focusStr = when (currentVal.toInt()) {
                        0x0001 -> "MF"
                        0x0002 -> "AF-S"
                        0x8004 -> "AF-C"
                        0x8005 -> "AF-A"
                        0x8006 -> "DMF"
                        else -> "AF 0x${currentVal.toString(16)}"
                    }
                }
                PROP_DRIVE_MODE -> {
                    driveStr = when (currentVal.toInt()) {
                        0x0001 -> "Single"
                        0x0002 -> "Cont. Hi"
                        0x8012 -> "Cont. Lo"
                        0x8015 -> "Cont. Mid"
                        0x8004 -> "Timer 10s"
                        0x8005 -> "Timer 2s"
                        0x8003 -> "Timer 5s"
                        else -> "Drive 0x${currentVal.toString(16)}"
                    }
                }
                PROP_METERING_MODE -> {
                    meterStr = when (currentVal.toInt()) {
                        0x8001 -> "Multi"
                        0x8002 -> "Center"
                        0x8003 -> "Entire Avg"
                        0x8004 -> "Spot Std"
                        0x8005 -> "Spot Large"
                        0x8006 -> "Highlight"
                        else -> "Meter 0x${currentVal.toString(16)}"
                    }
                }
                PROP_DRO -> {
                    val v = currentVal.toInt()
                    droStr = when {
                        v == 0x0001 -> "Off"
                        v == 0x001F -> "DRO Auto"
                        v in 0x0011..0x0015 -> "DRO Lv${v - 0x0010}"
                        v == 0x0020 -> "HDR Auto"
                        else -> "DRO 0x${v.toString(16)}"
                    }
                }
                PROP_COLOR_TEMP -> {
                    val k = currentVal.toInt()
                    if (k in 2000..12000) kelvinStr = "${k}K"
                }
                PROP_FLASH_MODE -> {
                    flashModeStr = when (currentVal.toInt()) {
                        0x0000 -> "Off"
                        0x0001 -> "Auto"
                        0x0003 -> "Fill-Flash"
                        0x8003 -> "Slow Sync"
                        0x8032 -> "Rear Sync"
                        else -> "Flash 0x${currentVal.toString(16)}"
                    }
                }
                PROP_FLASH_COMP -> {
                    val fc = currentVal.toShort().toInt()
                    flashCompStr = String.format("%+.1f EV", fc / 1000.0)
                }
                PROP_PICTURE_EFFECT -> {
                    val pe = currentVal.toInt()
                    picEffectStr = if (pe == 0x8000 || pe == 0) "Off" else "FX 0x${pe.toString(16)}"
                }
                PROP_MOVIE_REC_STATE -> {
                    recState = currentVal.toInt() != 0
                }
            }

            if (!bb.hasRemaining()) break
            val formFlag = bb.get().toInt() and 0xFF
            when (formFlag) {
                1 -> {
                    val skip = valueSize * 3
                    if (bb.remaining() < skip) break
                    bb.position(bb.position() + skip)
                }
                2 -> {
                    if (bb.remaining() < 2) break
                    val enumCount = bb.short.toInt() and 0xFFFF
                    val skip = enumCount * valueSize
                    if (bb.remaining() < skip) break
                    if (enumCount in 1..200) {
                        val list = ArrayList<Long>(enumCount)
                        for (eIdx in 0 until enumCount) {
                            val ev: Long = when (valueSize) {
                                1 -> (bb.get().toInt() and 0xFF).toLong()
                                2 -> (bb.short.toInt() and 0xFFFF).toLong()
                                4 -> (bb.int.toLong() and 0xFFFFFFFFL)
                                8 -> bb.long
                                else -> 0L
                            }
                            list.add(ev)
                        }
                        propEnumLists[propCode] = list
                    } else {
                        bb.position(bb.position() + skip)
                    }
                }
            }
        }
        return ParsedCameraStatus(
            shootingMode = modeStr,
            iso = isoStr,
            shutterSpeed = shutterStr,
            aperture = apertureStr,
            whiteBalance = wbStr,
            exposureComp = evStr,
            batteryPercent = batteryPct,
            fileFormat = fileFmtStr,
            imageSize = imgSizeStr,
            aspectRatio = aspectStr,
            focusMode = focusStr,
            driveMode = driveStr,
            meteringMode = meterStr,
            droMode = droStr,
            colorTemp = kelvinStr,
            flashMode = flashModeStr,
            flashComp = flashCompStr,
            pictureEffect = picEffectStr,
            isRecording = recState
        )
    }

    /**
     * Lists ALL SD Card photos (JPG), RAW (.ARW), and Videos (.MP4) using STORAGE_MEDIA_1 (0x00010001).
     */
    suspend fun listCameraFiles(
        maxFiles: Int = Int.MAX_VALUE,
        onScanProgress: (Int) -> Unit = {},
        onBatchLoaded: (List<CameraFile>) -> Unit = {}
    ): Result<List<CameraFile>> =
        withContext(Dispatchers.IO) {
            if (!isConnected) return@withContext Result.failure(Exception("Camera is not connected"))
            ioMutex.withLock {
                try {
                    cancelScanRequested = false
                    // Ensure Contents Transfer "phone selects" mode (0x9212 [2, 1, 0]) is active
                    runCatching {
                        sendCommand(OP_SONY_SDIO_SET_CONTENTS_TRANSFER_MODE, intArrayOf(2, 1, 0))
                    }
                    Thread.sleep(200)

                    val storageResp = runCatching { sendCommand(OP_GET_STORAGE_IDS, intArrayOf()) }.getOrNull()
                    val storageIds = parseIntArray(storageResp?.data ?: ByteArray(0))
                    val targetStorage = when {
                        storageIds.contains(STORAGE_MEDIA_1) -> STORAGE_MEDIA_1
                        storageIds.isNotEmpty() -> storageIds.first()
                        else -> STORAGE_MEDIA_1
                    }

                    // PTP Spec ISO 15740: param3 = 0x00000000 fetches ALL objects across ALL folders!
                    // (0xFFFFFFFF only fetches root-level folder handles like DCIM/PRIVATE!)
                    var handlesResp = sendCommand(
                        OP_GET_OBJECT_HANDLES,
                        intArrayOf(targetStorage, 0x00000000, 0x00000000)
                    )
                    var handles = if (handlesResp.responseCode == RESP_OK) {
                        parseIntArray(handlesResp.data ?: ByteArray(0))
                    } else emptyList()

                    if (handles.isEmpty()) {
                        handlesResp = sendCommand(
                            OP_GET_OBJECT_HANDLES,
                            intArrayOf(0xFFFFFFFF.toInt(), 0x00000000, 0x00000000)
                        )
                        handles = if (handlesResp.responseCode == RESP_OK) {
                            parseIntArray(handlesResp.data ?: ByteArray(0))
                        } else emptyList()
                    }

                    if (handles.isEmpty()) {
                        handlesResp = sendCommand(
                            OP_GET_OBJECT_HANDLES,
                            intArrayOf(targetStorage, 0x00000000, 0xFFFFFFFF.toInt())
                        )
                        handles = if (handlesResp.responseCode == RESP_OK) {
                            parseIntArray(handlesResp.data ?: ByteArray(0))
                        } else emptyList()
                    }

                    if (handles.isEmpty()) {
                        return@withContext Result.failure(
                            Exception("No SD card files found (storages=${storageIds.map { "0x" + it.toString(16) }}). Ensure camera is on Smartphone Connect Wi-Fi.")
                        )
                    }

                    val result = mutableListOf<CameraFile>()
                    val folderQueue = ArrayDeque<Int>()
                    val visitedHandles = HashSet<Int>()

                    fun inspectHandles(batch: List<Int>, collectFolders: Boolean) {
                        for (handle in batch) {
                            if (cancelScanRequested || result.size >= maxFiles) break
                            if (!visitedHandles.add(handle)) continue
                            val infoResp = runCatching { sendCommand(OP_GET_OBJECT_INFO, intArrayOf(handle)) }.getOrNull()
                            val infoBytes = infoResp?.data ?: continue
                            val parsed = parseObjectInfo(handle, infoBytes) ?: continue
                            if (parsed.objectFormat == 0x3001) {
                                if (collectFolders) folderQueue.addLast(handle)
                            } else if (parsed.category != FileCategory.ALL) {
                                result.add(parsed)
                                if (result.size % 12 == 0) {
                                    onBatchLoaded(ArrayList(result))
                                    onScanProgress(result.size)
                                }
                            }
                        }
                    }

                    inspectHandles(handles.reversed(), collectFolders = true)

                    // If top-level returned only folders (e.g. DCIM / PRIVATE / M4ROOT), walk them
                    var foldersWalked = 0
                    while (!cancelScanRequested && result.size < maxFiles && folderQueue.isNotEmpty() && foldersWalked < 200) {
                        val folderHandle = folderQueue.removeFirst()
                        foldersWalked++
                        val subResp = runCatching {
                            sendCommand(OP_GET_OBJECT_HANDLES, intArrayOf(targetStorage, 0x00000000, folderHandle))
                        }.getOrNull()
                        val subHandles = if (subResp?.responseCode == RESP_OK) {
                            parseIntArray(subResp.data ?: ByteArray(0))
                        } else emptyList()
                        if (subHandles.isNotEmpty()) {
                            inspectHandles(subHandles.reversed(), collectFolders = true)
                        }
                    }

                    onBatchLoaded(ArrayList(result))
                    Result.success(result)
                } catch (e: Exception) {
                    val reason = e.message ?: e.javaClass.simpleName
                    Result.failure(Exception("SD scan error: $reason"))
                }
            }
        }

    suspend fun downloadFile(
        objectHandle: Int,
        onProgress: (Float) -> Unit = {}
    ): Result<ByteArray> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            try {
                val resp = sendCommand(OP_GET_OBJECT, intArrayOf(objectHandle), onProgress)
                val bytes = resp.data ?: throw IllegalStateException("Empty file data received")
                Result.success(bytes)
            } catch (e: Exception) {
                Result.failure(Exception(e.message ?: e.javaClass.simpleName))
            }
        }
    }

    /**
     * Streams large videos/RAW/JPG files directly from PTP/IP socket to OutputStream
     * using a fixed 64 KB buffer (~1 MB RAM total even for 1 GB+ videos).
     */
    suspend fun downloadFileToStream(
        objectHandle: Int,
        outputStream: OutputStream,
        onProgress: (Float) -> Unit = {}
    ): Result<Long> = withContext(Dispatchers.IO) {
        ioMutex.withLock {
            val sock = cmdSocket
            val prevTimeout = runCatching { sock?.soTimeout ?: 15000 }.getOrDefault(15000)
            try {
                runCatching { sock?.soTimeout = 60000 }
                val totalBytes = try {
                    sendCommandToStream(
                        OP_GET_OBJECT,
                        intArrayOf(objectHandle),
                        outputStream,
                        onProgress
                    )
                } catch (firstErr: Throwable) {
                    val msg = firstErr.message ?: ""
                    if (msg.contains("0x200f", ignoreCase = true)) {
                        // Sony PTP 0x200F (Access_Denied): re-arm Contents Transfer mode + prime handle with GetObjectInfo
                        runCatching { sendCommand(OP_SONY_SDIO_SET_CONTENTS_TRANSFER_MODE, intArrayOf(2, 1, 0)) }
                        Thread.sleep(160)
                        runCatching { sendCommand(OP_GET_OBJECT_INFO, intArrayOf(objectHandle)) }
                        sendCommandToStream(
                            OP_GET_OBJECT,
                            intArrayOf(objectHandle),
                            outputStream,
                            onProgress
                        )
                    } else {
                        throw firstErr
                    }
                }
                if (totalBytes <= 0L) {
                    throw IllegalStateException("Empty file data received")
                }
                Result.success(totalBytes)
            } catch (t: Throwable) {
                Result.failure(Exception(t.message ?: t.javaClass.simpleName))
            } finally {
                runCatching { sock?.soTimeout = prevTimeout }
            }
        }
    }

    private data class PtpResponse(val responseCode: Int, val data: ByteArray?)

    private fun sendCommand(
        opCode: Int,
        params: IntArray,
        onProgress: ((Float) -> Unit)? = null
    ): PtpResponse {
        val txId = transactionId++
        val len = 18 + params.size * 4
        val buf = ByteBuffer.allocate(len).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(len)
        buf.putInt(PKT_CMD_REQ)
        buf.putInt(1)
        buf.putShort(opCode.toShort())
        buf.putInt(txId)
        for (p in params) buf.putInt(p)

        cmdOut!!.write(buf.array())
        cmdOut!!.flush()

        return readCommandResponse(onProgress)
    }

    private fun sendCommandWithData(
        opCode: Int,
        params: IntArray,
        dataOut: ByteArray
    ): PtpResponse {
        val txId = transactionId++
        val len = 18 + params.size * 4
        val cmdBuf = ByteBuffer.allocate(len).order(ByteOrder.LITTLE_ENDIAN)
        cmdBuf.putInt(len)
        cmdBuf.putInt(PKT_CMD_REQ)
        cmdBuf.putInt(2)
        cmdBuf.putShort(opCode.toShort())
        cmdBuf.putInt(txId)
        for (p in params) cmdBuf.putInt(p)
        cmdOut!!.write(cmdBuf.array())

        val startBuf = ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
        startBuf.putInt(20)
        startBuf.putInt(PKT_START_DATA)
        startBuf.putInt(txId)
        startBuf.putLong(dataOut.size.toLong())
        cmdOut!!.write(startBuf.array())

        val endLen = 12 + dataOut.size
        val endBuf = ByteBuffer.allocate(endLen).order(ByteOrder.LITTLE_ENDIAN)
        endBuf.putInt(endLen)
        endBuf.putInt(PKT_END_DATA)
        endBuf.putInt(txId)
        endBuf.put(dataOut)
        cmdOut!!.write(endBuf.array())
        cmdOut!!.flush()

        return readCommandResponse(null)
    }

    private fun readCommandResponse(onProgress: ((Float) -> Unit)?): PtpResponse {
        var totalExpected = 0L
        val dataStream = ByteArrayOutputStream()

        while (true) {
            val (pktType, payload) = readPacket()
            val bb = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
            when (pktType) {
                PKT_START_DATA -> {
                    bb.int
                    totalExpected = bb.long
                }
                PKT_DATA -> {
                    bb.int
                    val chunk = ByteArray(payload.size - 4)
                    bb.get(chunk)
                    dataStream.write(chunk)
                    if (totalExpected > 0 && onProgress != null) {
                        onProgress((dataStream.size().toFloat() / totalExpected).coerceIn(0f, 1f))
                    }
                }
                PKT_END_DATA -> {
                    bb.int
                    if (payload.size > 4) {
                        val chunk = ByteArray(payload.size - 4)
                        bb.get(chunk)
                        dataStream.write(chunk)
                    }
                    onProgress?.invoke(1f)
                }
                PKT_CMD_RESP -> {
                    val respCode = bb.short.toInt() and 0xFFFF
                    val data = if (dataStream.size() > 0) dataStream.toByteArray() else null
                    return PtpResponse(respCode, data)
                }
            }
        }
    }

    private fun sendCommandToStream(
        opCode: Int,
        params: IntArray,
        outputStream: OutputStream,
        onProgress: ((Float) -> Unit)? = null
    ): Long {
        val txId = transactionId++
        val len = 18 + params.size * 4
        val buf = ByteBuffer.allocate(len).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(len)
        buf.putInt(PKT_CMD_REQ)
        buf.putInt(1)
        buf.putShort(opCode.toShort())
        buf.putInt(txId)
        for (p in params) buf.putInt(p)

        val out = cmdOut ?: throw IllegalStateException("Camera socket disconnected")
        out.write(buf.array())
        out.flush()

        return readCommandResponseToStream(outputStream, onProgress)
    }

    private fun readCommandResponseToStream(
        outputStream: OutputStream,
        onProgress: ((Float) -> Unit)?
    ): Long {
        val input = cmdIn ?: throw IllegalStateException("Socket closed")
        val chunkBuf = ByteArray(131072)
        var totalExpected = 0L
        var bytesWritten = 0L
        var lastProgressMs = 0L

        while (true) {
            val lengthUnsigned = readIntLE(input).toLong() and 0xFFFFFFFFL
            val pktType = readIntLE(input)
            val payloadLen = (lengthUnsigned - 8L).coerceAtLeast(0L)

            when (pktType) {
                PKT_START_DATA -> {
                    if (payloadLen > 1024L * 1024L) {
                        throw IllegalStateException("Invalid START_DATA length=$payloadLen")
                    }
                    val payload = ByteArray(payloadLen.toInt())
                    if (payload.isNotEmpty()) input.readFully(payload)
                    if (payload.size >= 12) {
                        val bb = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
                        bb.int // transactionId
                        totalExpected = bb.long
                    }
                }
                PKT_DATA, PKT_END_DATA -> {
                    if (payloadLen >= 4L) {
                        readIntLE(input) // transactionId
                        var remaining = payloadLen - 4L
                        while (remaining > 0L) {
                            val toRead = minOf(chunkBuf.size.toLong(), remaining).toInt()
                            input.readFully(chunkBuf, 0, toRead)
                            outputStream.write(chunkBuf, 0, toRead)
                            remaining -= toRead
                            bytesWritten += toRead
                            if (totalExpected > 0L && onProgress != null) {
                                val now = System.currentTimeMillis()
                                if (now - lastProgressMs >= 120L) {
                                    lastProgressMs = now
                                    val p = (bytesWritten.toDouble() / totalExpected.toDouble())
                                        .toFloat()
                                        .coerceIn(0f, 0.99f)
                                    onProgress(p)
                                }
                            }
                        }
                    } else if (payloadLen > 0L) {
                        val skipBuf = ByteArray(payloadLen.toInt())
                        input.readFully(skipBuf)
                    }
                    if (pktType == PKT_END_DATA) {
                        outputStream.flush()
                        onProgress?.invoke(1f)
                    }
                }
                PKT_CMD_RESP -> {
                    if (payloadLen > 1024L * 1024L) {
                        throw IllegalStateException("Invalid CMD_RESP length=$payloadLen")
                    }
                    val payload = ByteArray(payloadLen.toInt())
                    if (payload.isNotEmpty()) input.readFully(payload)
                    val respCode = if (payload.size >= 2) {
                        ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                    } else 0
                    outputStream.flush()
                    if (respCode != RESP_OK) {
                        throw IllegalStateException("Camera transfer error 0x${respCode.toString(16)}")
                    }
                    onProgress?.invoke(1f)
                    return bytesWritten
                }
                else -> {
                    var remaining = payloadLen
                    while (remaining > 0L) {
                        val toRead = minOf(chunkBuf.size.toLong(), remaining).toInt()
                        input.readFully(chunkBuf, 0, toRead)
                        remaining -= toRead
                    }
                }
            }
        }
    }

    private fun readPacket(): Pair<Int, ByteArray> {
        val input = cmdIn ?: throw IllegalStateException("Socket closed")
        val length = readIntLE(input)
        val type = readIntLE(input)
        val payloadLen = (length - 8).coerceAtLeast(0)
        val payload = ByteArray(payloadLen)
        if (payloadLen > 0) input.readFully(payload)
        return type to payload
    }

    private fun readIntLE(input: DataInputStream): Int {
        val b = ByteArray(4)
        input.readFully(b)
        return (b[0].toInt() and 0xFF) or
            ((b[1].toInt() and 0xFF) shl 8) or
            ((b[2].toInt() and 0xFF) shl 16) or
            ((b[3].toInt() and 0xFF) shl 24)
    }

    private fun parseIntArray(data: ByteArray): List<Int> {
        if (data.size < 4) return emptyList()
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val count = bb.int
        val list = ArrayList<Int>(count.coerceAtMost(50000))
        for (i in 0 until count) {
            if (bb.remaining() >= 4) list.add(bb.int)
        }
        return list
    }

    private fun parseObjectInfo(handle: Int, data: ByteArray): CameraFile? {
        if (data.size < 54) return null
        val bb = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        bb.int
        val format = bb.short.toInt() and 0xFFFF
        bb.short
        val compressedSize = bb.int.toLong() and 0xFFFFFFFFL
        bb.position(52)
        if (!bb.hasRemaining()) return null
        val numChars = bb.get().toInt() and 0xFF
        if (numChars <= 1 || bb.remaining() < numChars * 2) return null
        val charBytes = ByteArray(numChars * 2)
        bb.get(charBytes)
        val fileName = String(charBytes, Charsets.UTF_16LE).trimEnd('\u0000')
        var captureDateRaw = ""
        if (bb.hasRemaining()) {
            val dateChars = bb.get().toInt() and 0xFF
            if (dateChars > 1 && bb.remaining() >= dateChars * 2) {
                val dBytes = ByteArray(dateChars * 2)
                bb.get(dBytes)
                captureDateRaw = String(dBytes, Charsets.UTF_16LE).trimEnd('\u0000')
            }
        }
        val lower = fileName.lowercase()
        val category = when {
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> FileCategory.PHOTO_JPG
            lower.endsWith(".arw") -> FileCategory.RAW_ARW
            lower.endsWith(".mp4") || lower.endsWith(".mov") -> FileCategory.VIDEO_MP4
            else -> FileCategory.ALL
        }
        return CameraFile(
            objectHandle = handle,
            fileName = fileName,
            sizeBytes = compressedSize,
            objectFormat = format,
            category = category,
            captureDateRaw = captureDateRaw
        )
    }

    private fun findJpegStart(bytes: ByteArray): Int {
        val limit = (bytes.size - 2).coerceAtMost(4096)
        for (i in 0 until limit) {
            if (bytes[i] == 0xFF.toByte() && bytes[i + 1] == 0xD8.toByte() && bytes[i + 2] == 0xFF.toByte()) {
                return i
            }
        }
        return -1
    }

    private fun shortToLE(value: Int): ByteArray =
        byteArrayOf((value and 0xFF).toByte(), ((value ushr 8) and 0xFF).toByte())

    private fun valueToLE(value: Long, size: Int): ByteArray {
        val out = ByteArray(size)
        for (i in 0 until size) {
            out[i] = ((value ushr (i * 8)) and 0xFFL).toByte()
        }
        return out
    }
}
