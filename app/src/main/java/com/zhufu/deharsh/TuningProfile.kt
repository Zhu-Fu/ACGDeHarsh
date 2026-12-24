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
 * 依据与出处见 docs/tuning-basis.md。
 */
class TuningProfile(val level: Level, val gainsDb: FloatArray) {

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

        fun of(level: Level): TuningProfile = when (level) {
            Level.OFF -> TuningProfile(level, FloatArray(CUTOFFS.size))
            Level.LIGHTER -> TuningProfile(level, LIGHTER)
            Level.LIGHT -> TuningProfile(level, LIGHT)
            Level.MEDIUM -> TuningProfile(level, MEDIUM)
            Level.STRONG -> TuningProfile(level, BASE)
        }
    }
}
