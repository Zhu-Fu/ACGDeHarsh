package com.zhufu.deharsh

import android.content.Context
import android.os.Handler
import android.os.Looper

/**
 * 进程内单例：把「读当前歌曲 → 查本地档位 → 写 DynamicsProcessing」串起来。
 * 界面定时刷新与通知使用权服务都走这里；状态变化后回调监听者。
 */
object TuningController {

    private val engine = DynamicsProcessingEngine()
    private val listeners = mutableSetOf<() -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    var currentTrack: Track? = null
        private set

    var currentLevel: Level = Level.OFF
        private set

    var engineError: String? = null
        private set

    val engineAttached: Boolean get() = engine.isAttached

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
        listener()
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    /** 重新读取正在播放的歌曲；换歌时恢复这首歌保存过的档位并应用 */
    @Synchronized
    fun refresh(context: Context) {
        val track = NowPlaying.read(context)
        if (track == null) {
            // 读不到歌曲（未授权/没在播放）→ 不调音，完全 bypass
            if (currentTrack != null || currentLevel != Level.OFF) {
                currentTrack = null
                currentLevel = Level.OFF
                apply(Level.OFF)
                notifyListeners()
            }
            return
        }
        val changed = track.key != currentTrack?.key
        currentTrack = track
        if (changed) {
            currentLevel = LevelStore.get(context, track.key)
        }
        apply(currentLevel)
        if (changed) notifyListeners()
    }

    /** 用户点五档：立刻生效，并记到当前歌曲上 */
    @Synchronized
    fun setLevel(context: Context, level: Level) {
        currentLevel = level
        currentTrack?.let { track -> LevelStore.set(context, track.key, level) }
        apply(level)
        notifyListeners()
    }

    private fun apply(level: Level) {
        if (!engine.isAttached && !engine.attach()) {
            engineError = "DynamicsProcessing 挂载失败（系统可能不允许全局音效）"
            return
        }
        if (engine.apply(TuningProfile.of(level))) {
            engineError = null
        } else {
            engineError = "DynamicsProcessing 参数写入失败"
        }
    }

    private fun notifyListeners() {
        if (listeners.isEmpty()) return
        val snapshot = listeners.toList()
        mainHandler.post { snapshot.forEach { it() } }
    }
}
