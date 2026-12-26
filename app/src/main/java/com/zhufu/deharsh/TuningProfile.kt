package com.zhufu.deharsh

/**
 * 全频段调音（0.5.0 起）。
 *
 * 频段结构照搬业界/厂商通用的 10 段均衡器频点（31 / 62 / 125 / 250 / 500 / 1k / 2k / 4k / 8k / 16k Hz），
 * CUTOFFS 取相邻频点的几何中点，让每个 PreEq 段正好以对应频点为中心。
 *
 * 基础曲线 = 杰理 SDK 出厂预置 Pop（流行）预设 + 去齿音共识修正：
 *   Pop 原有:  31:+3, 62:+1, 125:0, 250:-2, 500:-4, 1k:-4, 2k:-2, 4k:0, 8k:+1, 16k:+2
 *   去刺耳修正: 4k 0 → -3（4–6k 往下拉）, 8k +1 → -1（8k 别过亮）, 16k +2 → +1（留一点空气感）
 *   得到基座:  +3, +1, 0, -2, -4, -4, -2, -3, -1, +1
 * 五档就是这条基座按 30% / 50% / 70% / 100% 缩放（关 = bypass）。
 *
 * 0.5.1 起支持「音域特化」Focus：在五档曲线之上，把某一音域（低/中/高）的频段 +3 dB、
 * 另外两个音域的频段 −3 dB（低 = 31–250Hz，中 = 500–2k，高 = 4k–16k）。
 * 依据与出处见 docs/tuning-basis.md。
 */
class TuningProfile(val level: Level, val gainsDb: FloatArray, val focus: Focus = Focus.NONE) {

    val label: String
        get() = if (focus == Focus.NONE) level.label else "${level.label}·${focus.label}特化"

    companion object {
        /**
         * 10 段截止频率（Hz）= 相邻频点几何中点：
         * 44(≈31) 88(≈62) 177(≈125) 354(≈250) 707(≈500) 1414(≈1k) 2828(≈2k) 5657(≈4k) 11314(≈8k) 20000(≈16k)
         */
        val CUTOFFS = floatArrayOf(
            44f, 88f, 177f, 354f, 707f, 1414f, 2828f, 5657f, 11314f, 20000f
        )

        private val BASE = floatArrayOf(
            // 31   62  125  250  500   1k   2k   4k   8k  16k
            3f, 1f, 0f, -2f, -4f, -4f, -2f, -3f, -1f, 1f
        )

        private val LIGHTER = floatArrayOf(1f, 0.5f, 0f, -0.5f, -1f, -1f, -0.5f, -1f, -0.5f, 0.5f)
        private val LIGHT = floatArrayOf(1.5f, 0.5f, 0f, -1f, -2f, -2f, -1f, -1.5f, -0.5f, 0.5f)
        private val MEDIUM = floatArrayOf(2f, 1f, 0f, -1.5f, -3f, -3f, -1.5f, -2f, -1f, 1f)

        /** 音域分组（下标对应 CUTOFFS）：低 31–250、中 500–2k、高 4k–16k */
        private const val LOW_END = 3
        private const val MID_START = 4
        private const val MID_END = 6

        const val FOCUS_BOOST_DB = 3f
        const val FOCUS_CUT_DB = -3f

        fun of(level: Level, focus: Focus = Focus.NONE): TuningProfile {
            val base = when (level) {
                Level.OFF -> FloatArray(CUTOFFS.size)
                Level.LIGHTER -> LIGHTER
                Level.LIGHT -> LIGHT
                Level.MEDIUM -> MEDIUM
                Level.STRONG -> BASE
            }
            if (level == Level.OFF || focus == Focus.NONE) {
                return TuningProfile(level, base.copyOf(), focus)
            }
            val out = base.copyOf()
            for (i in out.indices) {
                val target = when (focus) {
                    Focus.LOW -> i <= LOW_END
                    Focus.MID -> i in MID_START..MID_END
                    Focus.HIGH -> i > MID_END
                    Focus.NONE -> false
                }
                out[i] += if (target) FOCUS_BOOST_DB else FOCUS_CUT_DB
            }
            return TuningProfile(level, out, focus)
        }
    }
}
