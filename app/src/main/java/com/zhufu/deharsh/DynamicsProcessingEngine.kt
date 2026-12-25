package com.zhufu.deharsh

import android.media.audiofx.DynamicsProcessing
import android.util.Log

/**
 * 执行层：把一档 TuningProfile 挂到系统全局输出混音（audioSession 0）的 PreEq。
 * 不抓流、不重播；切档只改 PreEq 各段增益（常驻参数，不切播放器、不模拟点击）。
 *
 * 注意：DynamicsProcessing 挂全局混音（session 0）在 AOSP 里打了 deprecated 警告，
 * 但这是目前无 root 情况下唯一能做到「不干扰 + 无延迟」的路径；部分 ROM 可能直接拒绝，届时 attach 返回 false。
 */
class DynamicsProcessingEngine {

    private var effect: DynamicsProcessing? = null
    private var appliedLevel: Level? = null
    private var appliedGains: FloatArray? = null

    val isAttached: Boolean get() = effect != null

    @Synchronized
    fun attach(): Boolean {
        if (effect != null) return true
        return try {
            val bandCount = TuningProfile.CUTOFFS.size
            val eq = DynamicsProcessing.Eq(true, true, bandCount)
            for (i in 0 until bandCount) {
                eq.setBand(i, DynamicsProcessing.EqBand(true, TuningProfile.CUTOFFS[i], 0f))
            }
            // 曲线有正增益（31 Hz +3 dB 等），开 limiter 防削波：阈值 -1 dB，10:1
            val limiter = DynamicsProcessing.Limiter(
                true, true, 0, 1f, 60f, 10f, -1f, 0f
            )
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,                  // channelCount（系统会按实际输出通道数适配）
                true, bandCount,    // preEq 启用 + 段数
                false, 0,           // mbc 不用
                false, 0,           // postEq 不用
                true                // limiter 用来防削波
            ).setPreEqAllChannelsTo(eq).setLimiterAllChannelsTo(limiter).build()

            // priority = 0；audioSession = 0 → 挂到全局输出混音
            val dp = DynamicsProcessing(0, 0, config)
            effect = dp
            appliedLevel = null
            appliedGains = null
            val en = runCatching { dp.getEnabled() }.getOrDefault(false)
            DiagLog.log("DP", "挂载成功 session=0 bands=$bandCount enabled=$en")
            true
        } catch (t: Throwable) {
            DiagLog.log("DP", "挂载失败: ${t.javaClass.simpleName}: ${t.message}")
            Log.e(TAG, "attach failed", t)
            false
        }
    }

    /** @return 是否成功写入（档位与整条增益曲线都没变时直接返回 true） */
    @Synchronized
    fun apply(profile: TuningProfile): Boolean {
        val dp = effect ?: return false
        val sameAsApplied = appliedLevel == profile.level &&
            appliedGains != null &&
            appliedGains!!.contentEquals(profile.gainsDb)
        if (sameAsApplied) return true
        return try {
            if (profile.level == Level.OFF) {
                // 关 = 完全 bypass（关掉整个效果器）
                dp.setEnabled(false)
            } else {
                dp.setEnabled(true)
                for (i in 0 until TuningProfile.CUTOFFS.size) {
                    dp.setPreEqBandAllChannelsTo(
                        i,
                        DynamicsProcessing.EqBand(true, TuningProfile.CUTOFFS[i], profile.gainsDb[i])
                    )
                }
            }
            appliedLevel = profile.level
            appliedGains = profile.gainsDb.copyOf()
            // 读回校验：第 7 段（≈4k 频点）增益是否真的写进引擎
            val rb = runCatching { dp.getPreEqBandByChannelIndex(0, 7) }.getOrNull()
            val en = runCatching { dp.getEnabled() }.getOrDefault(false)
            val rbText = if (rb == null) "null" else String.format("%.2f", rb.gain)
            DiagLog.log(
                "DP",
                "apply=${profile.label} enabled=$en 读回band7=${rbText}dB(期望${profile.gainsDb[7]}dB)"
            )
            true
        } catch (t: Throwable) {
            DiagLog.log("DP", "apply 失败: ${t.javaClass.simpleName}: ${t.message}")
            Log.e(TAG, "apply failed", t)
            false
        }
    }

    @Synchronized
    fun release() {
        try {
            effect?.release()
        } catch (_: Throwable) {
        }
        effect = null
        appliedLevel = null
        appliedGains = null
    }

    companion object {
        private const val TAG = "DynamicsProcessingEngine"
    }
}
