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
    private var focusLoaded = false

    var currentTrack: Track? = null
        private set

    var currentLevel: Level = Level.OFF
        private set

    /** 音域特化（低/中/高），全局保存 */
    var currentFocus: Focus = Focus.NONE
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
        if (!focusLoaded) {
            currentFocus = LevelStore.getFocus(context)
            focusLoaded = true
        }
        val track = NowPlaying.read(context)
        if (track == null) {
            // 读不到歌曲（没给通知使用权 / 当前没在播放）：
            // 不要动档位！否则用户刚点的档位会在 1 秒内被重置成「关」。
            if (currentTrack != null) {
                currentTrack = null
                DiagLog.log("TRACK", "失去播放信息（保持档位=${currentLevel.label} 特化=${currentFocus.label}）")
                notifyListeners()
            }
            return
        }
        if (track.key != currentTrack?.key) {
            currentTrack = track
            val saved = LevelStore.get(context, track.key)
            currentLevel = saved
            DiagLog.log("TRACK", "切歌: ${track.title} — ${track.artist} key=${track.key.take(8)} → 本地档位=${saved.label} 特化=${currentFocus.label}")
            apply(currentLevel)
            notifyListeners()
        }
    }

    /** 用户点五档：立刻生效，并记到当前歌曲上（没识别到歌曲时只临时生效） */
    @Synchronized
    fun setLevel(context: Context, level: Level) {
        currentLevel = level
        val track = currentTrack
        if (track != null) {
            LevelStore.set(context, track.key, level)
            DiagLog.log("LEVEL", "手动设为 ${level.label}（已记到歌曲「${track.title}」）")
        } else {
            DiagLog.log("LEVEL", "手动设为 ${level.label}（未识别到歌曲，临时生效不保存）")
        }
        apply(level)
        notifyListeners()
    }

    /** 用户点音域特化（低/中/高，再点一次取消）。档位为关时先切到中档，否则听不到。 */
    @Synchronized
    fun setFocus(context: Context, focus: Focus) {
        currentFocus = focus
        LevelStore.setFocus(context, focus)
        if (focus != Focus.NONE && currentLevel == Level.OFF) {
            currentLevel = Level.MEDIUM
            currentTrack?.let { LevelStore.set(context, it.key, Level.MEDIUM) }
            DiagLog.log("FOCUS", "音域特化=${focus.label}：档位为关，自动切到 中")
        } else {
            DiagLog.log("FOCUS", "音域特化=${focus.label}")
        }
        apply(currentLevel)
        notifyListeners()
    }

    private fun apply(level: Level) {
        if (!engine.isAttached && !engine.attach()) {
            engineError = "DynamicsProcessing 挂载失败（系统可能不允许全局音效）"
            return
        }
        if (engine.apply(TuningProfile.of(level, currentFocus))) {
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
