package com.zhufu.deharsh

import android.content.Context

/**
 * 全局设置（跨歌曲生效）：默认档位、是否按歌记忆、波形/频响图显示开关。
 * 与 LevelStore（每首歌的档位）分库存放，互不干扰。
 */
object GlobalSettings {

    private const val PREFS_NAME = "settings"
    private const val KEY_DEFAULT_LEVEL = "default_level"
    private const val KEY_REMEMBER_PER_SONG = "remember_per_song"
    private const val KEY_SHOW_WAVEFORM = "show_waveform"
    private const val KEY_SHOW_CHART = "show_chart"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 新歌 / 未记住时使用的档位；默认「关」 */
    fun defaultLevel(context: Context): Level =
        Level.fromId(prefs(context).getString(KEY_DEFAULT_LEVEL, null))

    fun setDefaultLevel(context: Context, level: Level) {
        prefs(context).edit().putString(KEY_DEFAULT_LEVEL, level.id).apply()
    }

    /** 是否按歌曲记忆档位；关闭后所有歌曲统一用默认档位 */
    fun rememberPerSong(context: Context): Boolean =
        prefs(context).getBoolean(KEY_REMEMBER_PER_SONG, true)

    fun setRememberPerSong(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_REMEMBER_PER_SONG, value).apply()
    }

    /** 「调音」页是否显示实时波形图 */
    fun showWaveform(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_WAVEFORM, true)

    fun setShowWaveform(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_WAVEFORM, value).apply()
    }

    /** 「调音」页是否显示频响对比图 */
    fun showChart(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SHOW_CHART, true)

    fun setShowChart(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_SHOW_CHART, value).apply()
    }
}
