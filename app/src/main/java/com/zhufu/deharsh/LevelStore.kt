package com.zhufu.deharsh

import android.content.Context

/** 本地保存 歌曲 → 档位（SharedPreferences，V1 不做云同步） */
object LevelStore {

    private const val PREFS_NAME = "levels"
    private const val KEY_PREFIX = "song:"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun get(context: Context, songKey: String): Level =
        Level.fromId(prefs(context).getString(KEY_PREFIX + songKey, null))

    fun set(context: Context, songKey: String, level: Level) {
        prefs(context).edit().putString(KEY_PREFIX + songKey, level.id).apply()
    }
}
