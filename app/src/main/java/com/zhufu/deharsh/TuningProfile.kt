package com.zhufu.deharsh

/**
 * V1 档位 → DynamicsProcessing PreEq 参数映射。
 *
 * PreEq 是分段 EQ：第 i 段处理「前一刀频率 ~ 本刀频率」的频段（见 CUTOFFS）。
 * 只衰减 3.2–7.6 kHz 齿音/刺耳高发区（第 6/7/8 段），7.6–12 kHz 轻微收尾，其余不动。
 * 0.2.0 起把衰减幅度调大了一档，方便真机听出差别；依据听感自己改 gainsDb 即可。
 */
class TuningProfile(val level: Level, val gainsDb: FloatArray) {

    companion object {
        /**
         * 各段的上限频率（Hz），必须单调递增。
         * 段 0: 0–80；1: 80–250；2: 250–500；3: 500–1000；4: 1000–2000；
         * 5: 2000–3200；6: 3200–4400；7: 4400–5800；8: 5800–7600；
         * 9: 7600–12000；10: 12000–20000
         */
        val CUTOFFS = floatArrayOf(
            80f, 250f, 500f, 1000f, 2000f, 3200f, 4400f, 5800f, 7600f, 12000f, 20000f
        )

        private fun gains(vararg hot: Pair<Int, Float>): FloatArray {
            val g = FloatArray(CUTOFFS.size)
            for ((band, db) in hot) g[band] = db
            return g
        }

        fun of(level: Level): TuningProfile = when (level) {
            Level.OFF -> TuningProfile(level, FloatArray(CUTOFFS.size))

            // 3.2–4.4 / 4.4–5.8 / 5.8–7.6 为齿音高发区，7.6–12k 收尾，2–3.2k 略收刺耳感（依据见 docs/tuning-basis.md）
            Level.LIGHTER -> TuningProfile(level, gains(6 to -1.5f, 7 to -2.0f, 8 to -2.0f, 9 to -1.0f))
            Level.LIGHT -> TuningProfile(level, gains(6 to -2.5f, 7 to -3.5f, 8 to -3.5f, 9 to -1.5f))
            Level.MEDIUM -> TuningProfile(level, gains(5 to -1.5f, 6 to -4.0f, 7 to -5.0f, 8 to -5.0f, 9 to -2.0f))
            Level.STRONG -> TuningProfile(level, gains(5 to -2.5f, 6 to -5.5f, 7 to -7.0f, 8 to -7.0f, 9 to -2.5f))
        }
    }
}
