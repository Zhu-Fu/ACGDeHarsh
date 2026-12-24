package com.zhufu.deharsh

/** 系统音频捕获（MediaProjection）→ 实时波形的数据通道；PlaybackCaptureService 写，MainActivity 读 */
object SpectrumFeed {
    @Volatile var active: Boolean = false
    @Volatile var sampleRate: Int = 0
    @Volatile var lastUpdateAt: Long = 0
    /** 最新一帧 PCM，-1..1 */
    @Volatile var wave: FloatArray = FloatArray(1024)
    /** 可选回调（在采集线程调用，接收方自行切回主线程） */
    @Volatile var onWave: ((FloatArray) -> Unit)? = null
}
