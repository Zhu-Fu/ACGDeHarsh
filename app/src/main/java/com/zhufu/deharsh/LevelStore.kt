package com.zhufu.deharsh

import android.content.Context

/** 本地保存 歌曲 → 档位（SharedPreferences，V1 不做云同步） */
object LevelStore {

    private const val PREFS_NAME = "levels"
    private const val KEY_PREFIX = "song:"
    private const val KEY_FOCUS = "focus"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(context: Context, songKey: String): Level =
        Level.fromId(prefs(context).getString(KEY_PREFIX + songKey, null))

    fun set(context: Context, songKey: String, level: Level) {
        prefs(context).edit().putString(KEY_PREFIX + songKey, level.id).apply()
    }

    /** 音域特化是全局设置（不按歌存） */
    fun getFocus(context: Context): Focus =
        Focus.fromId(prefs(context).getString(KEY_FOCUS, null))

    fun setFocus(context: Context, focus: Focus) {
        prefs(context).edit().putString(KEY_FOCUS, focus.id).apply()
    }
}
