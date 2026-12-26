package com.zhufu.deharsh

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.exp
import kotlin.math.ln

/**
 * 调音前后频响对比图（静态曲线，按当前档位改）：
 * - 灰色虚线 = 调音前（0 dB 平直）
 * - 蓝色实线 = 调音后（当前档位 PreEq 各段增益）
 * - 半透明蓝区 = 3.8–7.2 kHz 齿音/刺耳高发区
 * X 轴：20 Hz–20 kHz 对数；Y 轴：+4 dB（上）到 −6 dB（下）。
 */
class ResponseChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var level: Level = Level.OFF
    private var gains: FloatArray = FloatArray(TuningProfile.CUTOFFS.size)

    private val bg = Paint().apply { color = Color.parseColor("#F7FAFF") }
    private val zone = Paint().apply { color = Color.parseColor("#142F7BE8") }
    private val grid = Paint().apply { color = Color.parseColor("#D9E7F7"); strokeWidth = 1f }
    private val before = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#8FA3BC")
        strokeWidth = 2f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(dp(7f), dp(5f)), 0f)
    }
    private val after = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2F7BE8")
        strokeWidth = 3f
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val axisText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6B7F99")
        textSize = dp(10f)
    }

    private val logMin = ln(20.0)
    private val logMax = ln(20000.0)

    fun setProfile(profile: TuningProfile) {
        if (profile.level == level && profile.gainsDb.contentEquals(gains)) return
        level = profile.level
        gains = profile.gainsDb
        invalidate()
    }

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    private fun xFor(freq: Float, w: Float): Float =
        ((ln(freq.toDouble()) - logMin) / (logMax - logMin)).toFloat() * w

    /** dB → y：+7 dB 在顶部，−8 dB 在底部（含音域特化的叠加增益） */
    private fun yFor(db: Float, h: Float): Float {
        val top = 7f
        val bottom = -8f
        val t = (top - db) / (top - bottom)
        return t.coerceIn(0f, 1f) * h
    }

    private fun gainAt(freq: Float): Float {
        for (i in TuningProfile.CUTOFFS.indices) {
            if (freq <= TuningProfile.CUTOFFS[i]) return gains.getOrElse(i) { 0f }
        }
        return gains.lastOrNull() ?: 0f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bg)

        // 齿音/刺耳高发区
        canvas.drawRect(xFor(3800f, w), 0f, xFor(7200f, w), h, zone)

        // 频率刻度网格
        for (f in floatArrayOf(100f, 1000f, 10000f)) {
            val x = xFor(f, w)
            canvas.drawLine(x, 0f, x, h, grid)
        }

        // 调音前：0 dB 平直线
        val y0 = yFor(0f, h)
        canvas.drawLine(0f, y0, w, y0, before)

        // 调音后：当前档位增益阶梯曲线
        val path = Path()
        var x = 0f
        var first = true
        while (x <= w) {
            val ratio = (x / w).toDouble()
            val freq = exp(logMin + ratio * (logMax - logMin)).toFloat()
            val y = yFor(gainAt(freq), h)
            if (first) {
                path.moveTo(x, y)
                first = false
            } else {
                path.lineTo(x, y)
            }
            x += 2f
        }
        canvas.drawPath(path, after)

        // 频率刻度文字
        canvas.drawText("100", xFor(100f, w) + dp(3f), h - dp(3f), axisText)
        canvas.drawText("1k", xFor(1000f, w) + dp(3f), h - dp(3f), axisText)
        canvas.drawText("10k", xFor(10000f, w) + dp(3f), h - dp(3f), axisText)
    }
}
