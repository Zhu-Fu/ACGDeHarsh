package com.zhufu.deharsh

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * 简单实时频谱：64 条对数频段柱，3.8–7.2 kHz 齿音/刺耳高发区的柱子画成橙色。
 * 只读旁路，不参与档位判断。
 */
class SpectrumView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val bars = FloatArray(BAR_COUNT)
    private var sampleRate = 48000

    private val bgPaint = Paint().apply { color = Color.parseColor("#11171D") }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#7FA7BD") }
    private val hotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF6A3D") }

    /** 喂入 Visualizer.onFftDataCapture 的 fft 数据 */
    fun onFft(fft: ByteArray, rate: Int) {
        if (rate > 0) sampleRate = rate
        val n = fft.size / 2
        if (n < 2) return
        val binHz = sampleRate.toFloat() / fft.size
        for (b in 0 until BAR_COUNT) {
            val lo = freqAt(b)
            val hi = freqAt(b + 1)
            val k0 = (lo / binHz).toInt().coerceAtLeast(1)
            var k1 = (hi / binHz).toInt().coerceAtMost(n - 1)
            if (k1 < k0) k1 = k0
            var peak = 0f
            var k = k0
            while (k <= k1) {
                val mag = hypot(fft[2 * k].toFloat(), fft[2 * k + 1].toFloat())
                if (mag > peak) peak = mag
                k++
            }
            val db = 20f * log10((peak / 127f).coerceAtLeast(1e-4f))
            val v = ((db + 72f) / 72f).coerceIn(0f, 1f)
            bars[b] = max(v, bars[b] * 0.74f) // 回落平滑
        }
        invalidate()
    }

    /** 由系统音频捕获（MediaProjection）直接喂 64 条 0..1 的柱状值 */
    fun showExternalBars(values: FloatArray) {
        for (i in bars.indices) {
            bars[i] = if (i < values.size) values[i] else 0f
        }
        invalidate()
    }

    /** 第 b 条柱的起始频率（20 Hz ~ 20 kHz 对数分布） */
    private fun freqAt(b: Int): Float =
        (20.0 * 1000.0.pow(b.toDouble() / BAR_COUNT)).toFloat()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bgPaint)

        val barW = w / BAR_COUNT
        for (b in 0 until BAR_COUNT) {
            val lo = freqAt(b)
            val hi = freqAt(b + 1)
            val hot = hi >= 3800f && lo <= 7200f
            val v = bars[b]
            if (v <= 0.001f) continue
            val bh = v * (h - 4f)
            val left = b * barW + 1f
            val right = (b + 1) * barW - 1f
            canvas.drawRect(left, h - bh, right, h, if (hot) hotPaint else barPaint)
        }
    }

    companion object {
        private const val BAR_COUNT = 64
    }
}
