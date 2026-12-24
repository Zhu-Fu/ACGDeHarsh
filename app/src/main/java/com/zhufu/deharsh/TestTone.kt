package com.zhufu.deharsh

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 测试版自带的正弦测试音：用来验证
 * 1) 「中 / 多」档位对 5 kHz 有没有可听闻的衰减；
 * 2) Visualizer（全局会话）能不能收到本应用播放的音频数据。
 */
object TestTone {

    private var track: AudioTrack? = null

    fun play(freqHz: Double, seconds: Double = 2.0): Boolean {
        stop()
        return try {
            val sr = 48000
            val n = (sr * seconds).toInt()
            val buf = ShortArray(n)
            val amp = 0.25 * Short.MAX_VALUE
            for (i in 0 until n) {
                buf[i] = (amp * sin(2.0 * PI * freqHz * i / sr)).roundToInt().toShort()
            }
            val t = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(buf.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            t.write(buf, 0, buf.size)
            t.play()
            track = t
            DiagLog.log("TONE", "播放 ${freqHz.toInt()} Hz ${seconds}s（session=${t.audioSessionId}）")
            true
        } catch (t: Throwable) {
            DiagLog.log("TONE", "播放失败: ${t.javaClass.simpleName}: ${t.message}")
            false
        }
    }

    fun stop() {
        val t = track ?: return
        track = null
        runCatching { if (t.playState == AudioTrack.PLAYSTATE_PLAYING) t.stop() }
        runCatching { t.release() }
    }
}
