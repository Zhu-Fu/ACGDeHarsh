package com.zhufu.deharsh

/**
 * 五档。关 = 完全 bypass；较少 = 最轻力度（仍在调）。
 * 顺序与方案文档一致：较少 / 少 / 中 / 多 / 关。
 */
enum class Level(val id: String, val label: String) {
    OFF("off", "关"),
    LIGHTER("lighter", "较少"),
    LIGHT("light", "少"),
    MEDIUM("medium", "中"),
    STRONG("strong", "多");

    companion object {
        fun fromIdOrNull(id: String?): Level? = values().firstOrNull { it.id == id }

        fun fromId(id: String?): Level = fromIdOrNull(id) ?: OFF
    }
}
