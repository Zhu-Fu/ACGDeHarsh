package com.zhufu.deharsh

/**
 * 音域特化：增强某一音域（低频 / 中频 / 高频），同时削弱另外两个音域。
 * 叠加在五档全频段曲线之上；档位为「关」(bypass) 时不生效。
 */
enum class Focus(val id: String, val label: String) {
    NONE("none", "无"),
    LOW("low", "低频"),
    MID("mid", "中频"),
    HIGH("high", "高频");

    companion object {
        fun fromIdOrNull(id: String?): Focus? = values().firstOrNull { it.id == id }

        fun fromId(id: String?): Focus = fromIdOrNull(id) ?: NONE
    }
}
