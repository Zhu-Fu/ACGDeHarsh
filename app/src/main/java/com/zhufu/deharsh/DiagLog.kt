package com.zhufu.deharsh

import android.content.Context
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 测试版诊断日志：内存环形缓冲 + 可导出的文本报告。
 * 只在本机记录、不上传；报告由用户自己决定发给谁。
 */
object DiagLog {

    private const val MAX_LINES = 800

    private val ring = ArrayDeque<String>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val reportTimeFmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    // ---- 频谱诊断状态（由 MainActivity 更新） ----
    @Volatile var visualizerState: String = "未初始化"
    @Volatile var fftCallbacks: Long = 0
    @Volatile var fftSamplingRate: Int = -1        // 已换算成 Hz
    @Volatile var fftSamplingRateRaw: Int = -1     // 系统原始值（mHz）
    @Volatile var fftPeakRaw: Int = 0
    @Volatile var fftLastAt: Long = 0
    @Volatile var captureSize: Int = 0
    @Volatile var listenerResult: Int = -999
    @Volatile var enableResult: Int = -999
    @Volatile var waveCallbacks: Long = 0
    @Volatile var wavePeakRaw: Int = 0
    @Volatile var measurePeakMb: Int = -9999
    @Volatile var measureRmsMb: Int = -9999

    fun log(tag: String, msg: String) {
        val line = "${timeFmt.format(Date())} [$tag] $msg"
        synchronized(this) {
            ring.addLast(line)
            while (ring.size > MAX_LINES) ring.removeFirst()
        }
    }

    fun snapshot(): String = synchronized(this) { ring.joinToString("\n") }

    fun clear() {
        synchronized(this) { ring.clear() }
    }

    fun stateLine(context: Context): String {
        val track = TuningController.currentTrack
        val sec = if (fftLastAt == 0L) "从未" else "${(System.currentTimeMillis() - fftLastAt) / 1000} 秒前"
        return buildString {
            append("频谱: $visualizerState（FFT 回调=$fftCallbacks 次，最近: $sec，采样率=${fftSamplingRate}Hz（原始${fftSamplingRateRaw}），FFT峰值=$fftPeakRaw，size=$captureSize，listener=$listenerResult，enable=$enableResult")
            append(" | WAVE 回调=$waveCallbacks 峰值=$wavePeakRaw | 测量 peak=${measurePeakMb}mB rms=${measureRmsMb}mB）")
            append(" | 引擎: ")
            if (TuningController.engineAttached) append("已挂载") else append("未挂载")
            TuningController.engineError?.let { append("（$it）") }
            append(" | 系统音频捕获: ")
            if (SpectrumFeed.active) {
                val age = if (SpectrumFeed.lastUpdateAt == 0L) "从未" else "${(System.currentTimeMillis() - SpectrumFeed.lastUpdateAt) / 1000}秒前"
                append("运行中(sr=${SpectrumFeed.sampleRate}, 最近更新: $age)")
            } else {
                append("关")
            }
            append(" | 通知使用权: ${NowPlaying.isListenerEnabled(context)}")
            append(" | 歌曲: ${track?.title ?: "-"}")
            append(" | 档位: ${TuningController.currentLevel.label}")
            append(" | 音域特化: ${TuningController.currentFocus.label}")
        }
    }

    fun buildReport(context: Context): String {
        val app = runCatching {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            "${info.versionName} (${info.versionCode})"
        }.getOrDefault("-")
        val sb = StringBuilder()
        sb.appendLine("ACGDeHarsh 测试日志报告")
        sb.appendLine("生成时间: ${reportTimeFmt.format(Date())}")
        sb.appendLine("设备: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        sb.appendLine("系统: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) / ${Build.DISPLAY}")
        sb.appendLine("应用: $app")
        sb.appendLine()
        sb.appendLine("--- 当前状态 ---")
        sb.appendLine(stateLine(context))
        sb.appendLine()
        sb.appendLine("--- 日志（旧 → 新，最多 $MAX_LINES 行） ---")
        sb.append(snapshot())
        return sb.toString()
    }
}
