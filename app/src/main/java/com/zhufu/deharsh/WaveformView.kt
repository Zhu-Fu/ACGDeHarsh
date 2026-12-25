package com.zhufu.deharsh

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * 实时波形图（圆角柱状、镜像、渐变）——样式参考 SheTieJun/AudioWaveView（MIT License）的
 * 「仿喜马拉雅」圆角柱状波形绘制方式（drawRoundRect 以中线为中心、高度不足时退化成圆点），
 * 这里重写为实时滚动版本：最近 2048 个采样点按 RMS 归一分 96 列显示。
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val ring = FloatArray(RING_SIZE)
    private var writePos = 0
    private val cols = FloatArray(COLS)
    private val rect = RectF()

    private val bg = Paint().apply { color = Color.parseColor("#11171D") }
    private val mid = Paint().apply { color = Color.parseColor("#1E2932"); strokeWidth = 1f }
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF7A45")
    }
    private val barRectPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Visualizer 的 8-bit 无符号 PCM（0..255，中心 128） */
    fun pushBytes(bytes: ByteArray) {
        for (b in bytes) {
            ring[writePos] = (((b.toInt() and 0xFF) - 128) / 128f).coerceIn(-1f, 1f)
            writePos = (writePos + 1) % RING_SIZE
        }
        invalidate()
    }

    /** PCM float（-1..1） */
    fun pushFloats(samples: FloatArray) {
        for (s in samples) {
            ring[writePos] = s.coerceIn(-1f, 1f)
            writePos = (writePos + 1) % RING_SIZE
        }
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        barPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                Color.parseColor("#FFC38A"),
                Color.parseColor("#FF6A3D"),
                Color.parseColor("#FF6A3D"),
                Color.parseColor("#FFC38A")
            ),
            floatArrayOf(0f, 0.45f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bg)
        canvas.drawLine(0f, h / 2f, w, h / 2f, mid)

        // 把 2048 个采样点分成 COLS 段，每段算 RMS（显示顺序：旧 → 新）
        val perCol = RING_SIZE / COLS
        var maxRms = 0f
        for (c in 0 until COLS) {
            var sum = 0f
            val start = c * perCol
            for (j in 0 until perCol) {
                val v = ring[(writePos + start + j) % RING_SIZE]
                sum += v * v
            }
            val rms = kotlin.math.sqrt(sum / perCol)
            cols[c] = rms
            if (rms > maxRms) maxRms = rms
        }
        if (maxRms < 1e-4f) return

        // 归一到 0..1，柱子带一点平滑回落
        val colW = w / COLS
        val gap = colW * 0.30f
        val radius = (colW - gap) / 2f
        val halfH = h / 2f
        for (c in 0 until COLS) {
            val amp = (cols[c] / maxRms).coerceIn(0f, 1f)
            val barHalf = max(radius * 0.5f, amp * halfH * 0.92f)
            val left = c * colW + gap / 2f
            val right = (c + 1) * colW - gap / 2f
            if (barHalf <= radius) {
                canvas.drawCircle((left + right) / 2f, halfH, radius, barPaint)
            } else {
                rect.set(left, halfH - barHalf, right, halfH + barHalf)
                canvas.drawRoundRect(rect, radius, radius, barPaint)
            }
        }
    }

    companion object {
        private const val RING_SIZE = 2048
        private const val COLS = 96
    }
}
