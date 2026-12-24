package com.zhufu.deharsh

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** 系统音频捕获（MediaProjection）用的极简 FFT：1024 点 PCM → 64 条对数频段柱（0..1） */
object Fft {

    private const val N = 1024
    private const val BAR_COUNT = 64

    fun barsFromSamples(samples: ShortArray, sampleRate: Int): FloatArray {
        val re = FloatArray(N)
        val im = FloatArray(N)
        val n = minOf(N, samples.size)
        for (i in 0 until n) {
            val w = 0.5 - 0.5 * cos(2.0 * PI * i / (N - 1))
            re[i] = (samples[i].toFloat() / 32768f) * w.toFloat()
        }

        // bit-reversal
        var j = 0
        for (i in 1 until N) {
            var bit = N shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= N) {
            val ang = -2.0 * PI / len
            val wr = cos(ang).toFloat()
            val wi = sin(ang).toFloat()
            var i = 0
            val half = len shr 1
            while (i < N) {
                var curR = 1f
                var curI = 0f
                for (k in 0 until half) {
                    val uR = re[i + k]
                    val uI = im[i + k]
                    val vR = re[i + k + half] * curR - im[i + k + half] * curI
                    val vI = re[i + k + half] * curI + im[i + k + half] * curR
                    re[i + k] = uR + vR
                    im[i + k] = uI + vI
                    re[i + k + half] = uR - vR
                    im[i + k + half] = uI - vI
                    val nextR = curR * wr - curI * wi
                    curI = curR * wi + curI * wr
                    curR = nextR
                }
                i += len
            }
            len = len shl 1
        }

        val bars = FloatArray(BAR_COUNT)
        val binHz = sampleRate.toFloat() / N
        for (b in 0 until BAR_COUNT) {
            val lo = 20.0 * 1000.0.pow(b.toDouble() / BAR_COUNT)
            val hi = 20.0 * 1000.0.pow((b + 1).toDouble() / BAR_COUNT)
            val k0 = (lo / binHz).toInt().coerceAtLeast(1)
            var k1 = (hi / binHz).toInt().coerceAtMost(N / 2 - 1)
            if (k1 < k0) k1 = k0
            var peak = 0f
            for (k in k0..k1) {
                val mag = sqrt(re[k] * re[k] + im[k] * im[k])
                if (mag > peak) peak = mag
            }
            // Hann 窗下满幅正弦幅度约 N/4；-60 dB 映射到 0
            val db = 20f * log10((peak / (N / 4f)).coerceAtLeast(1e-6f))
            bars[b] = ((db + 60f) / 60f).coerceIn(0f, 1f)
        }
        return bars
    }
}
