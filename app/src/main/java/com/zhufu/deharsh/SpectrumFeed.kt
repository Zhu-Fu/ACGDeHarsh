package com.zhufu.deharsh

/** 系统音频捕获（MediaProjection）→ 频谱的数据通道；PlaybackCaptureService 写，MainActivity 读 */
object SpectrumFeed {
    @Volatile var active: Boolean = false
    @Volatile var sampleRate: Int = 0
    @Volatile var lastUpdateAt: Long = 0
    @Volatile var bars: FloatArray = FloatArray(64)
}
