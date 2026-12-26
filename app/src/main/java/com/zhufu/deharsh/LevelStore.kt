package com.zhufu.deharsh

import android.content.Context

/** 本地保存 歌曲 → 档位（SharedPreferences，V1 不做云同步） */
object LevelStore {

    private const val PREFS_NAME = "levels"
    private const val KEY_PREFIX = "song:"
    private const val KEY_FOCUS = "focus"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 没记过这首歌时返回 null（区别于明确记为「关」） */
    fun getOrNull(context: Context, songKey: String): Level? {
        val id = prefs(context).getString(KEY_PREFIX + songKey, null) ?: return null
        return Level.fromIdOrNull(id)
    }

    fun get(context: Context, songKey: String): Level =
        getOrNull(context, songKey) ?: Level.OFF

    fun set(context: Context, songKey: String, level: Level) {
        prefs(context).edit().putString(KEY_PREFIX + songKey, level.id).apply()
    }

    /** 所有已记住的 歌曲 → 档位（用于导出） */
    fun all(context: Context): Map<String, Level> {
        val out = LinkedHashMap<String, Level>()
        for ((k, v) in prefs(context).all) {
            if (!k.startsWith(KEY_PREFIX)) continue
            val level = Level.fromIdOrNull(v as? String) ?: continue
            out[k.removePrefix(KEY_PREFIX)] = level
        }
        return out
    }

    fun songCount(context: Context): Int =
        prefs(context).all.keys.count { it.startsWith(KEY_PREFIX) }

    /** 清空所有「歌曲 → 档位」记忆，保留音域特化等其它设置 */
    fun clearSongs(context: Context) {
        val p = prefs(context)
        val editor = p.edit()
        p.all.keys.filter { it.startsWith(KEY_PREFIX) }.forEach { editor.remove(it) }
        editor.apply()
    }

    /** 音域特化是全局设置（不按歌存） */
    fun getFocus(context: Context): Focus =
        Focus.fromId(prefs(context).getString(KEY_FOCUS, null))

    fun setFocus(context: Context, focus: Focus) {
        prefs(context).edit().putString(KEY_FOCUS, focus.id).apply()
    }
}
