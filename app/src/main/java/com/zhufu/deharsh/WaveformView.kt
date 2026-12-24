package com.zhufu.deharsh

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * 实时波形图（时域示波器式）：最近 2048 个采样点从左到右滚动。
 * 数据来源：Visualizer 的 8-bit 波形回调，或系统音频捕获（MediaProjection）的 PCM。
 */
class WaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val ring = FloatArray(RING_SIZE)
    private var writePos = 0

    private val bg = Paint().apply { color = Color.parseColor("#11171D") }
    private val mid = Paint().apply { color = Color.parseColor("#22313A"); strokeWidth = 1f }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6A3D")
        strokeWidth = 2.5f * resources.displayMetrics.density
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bg)
        canvas.drawLine(0f, h / 2f, w, h / 2f, mid)

        path.reset()
        val step = w / RING_SIZE
        var x = 0f
        for (i in 0 until RING_SIZE) {
            val v = ring[(writePos + i) % RING_SIZE]
            val y = h / 2f - v * (h / 2f) * 0.95f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            x += step
        }
        canvas.drawPath(path, linePaint)
    }

    companion object {
        private const val RING_SIZE = 2048
    }
}
