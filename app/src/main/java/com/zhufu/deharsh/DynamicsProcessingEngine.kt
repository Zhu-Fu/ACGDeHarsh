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
    private var applied: Level? = null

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
            val config = DynamicsProcessing.Config.Builder(
                DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                2,                  // channelCount（系统会按实际输出通道数适配）
                true, bandCount,    // preEq 启用 + 段数
                false, 0,           // mbc 不用
                false, 0,           // postEq 不用
                false               // limiter 不用
            ).setPreEqAllChannelsTo(eq).build()

            // priority = 0；audioSession = 0 → 挂到全局输出混音
            effect = DynamicsProcessing(0, 0, config)
            applied = null
            true
        } catch (t: Throwable) {
            Log.e(TAG, "attach failed", t)
            false
        }
    }

    /** @return 是否成功写入（同档位重复调用直接返回 true） */
    @Synchronized
    fun apply(profile: TuningProfile): Boolean {
        val dp = effect ?: return false
        if (applied == profile.level) return true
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
            applied = profile.level
            true
        } catch (t: Throwable) {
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
        applied = null
    }

    companion object {
        private const val TAG = "DynamicsProcessingEngine"
    }
}
