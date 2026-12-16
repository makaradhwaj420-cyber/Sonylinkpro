package com.thelensstory.sonylinkpro.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Zero-latency synthesized mechanical camera gear dial "tik-tik-tik" sound.
 * Uses Android AudioTrack MODE_STATIC (14 ms metallic click impulse, 100% offline).
 */
class MechanicalTickSound {
    private var track: AudioTrack? = null

    init {
        runCatching {
            val sampleRate = 44100
            val numSamples = (sampleRate * 0.014).toInt() // 14 ms crisp mechanical click
            val pcm = ShortArray(numSamples)
            for (i in 0 until numSamples) {
                val t = i.toDouble() / sampleRate.toDouble()
                val env = exp(-t * 320.0)
                val click = (
                    0.55 * sin(2.0 * PI * 2600.0 * t) +
                    0.35 * sin(2.0 * PI * 5400.0 * t) +
                    0.10 * sin(2.0 * PI * 900.0 * t)
                ) * env
                pcm[i] = (click * Short.MAX_VALUE * 0.85).toInt().coerceIn(-32767, 32767).toShort()
            }

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val t = AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(fmt)
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            t.write(pcm, 0, pcm.size)
            track = t
        }
    }

    fun playTick() {
        runCatching {
            val t = track ?: return
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) {
                t.stop()
            }
            t.reloadStaticData()
            t.play()
        }
    }

    fun release() {
        runCatching {
            track?.stop()
            track?.release()
        }
        track = null
    }
}
