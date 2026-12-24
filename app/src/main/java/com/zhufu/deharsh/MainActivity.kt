package com.zhufu.deharsh

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.audiofx.Visualizer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * V1 原型界面：显示当前播放歌曲、五档按钮（较少/少/中/多/关）、
 * 简化的频谱高亮 3.8–7.2 kHz。
 */
class MainActivity : Activity() {

    private lateinit var trackView: TextView
    private lateinit var levelView: TextView
    private lateinit var statusView: TextView
    private lateinit var engineView: TextView
    private lateinit var spectrum: SpectrumView

    private val buttons = LinkedHashMap<Level, Button>()
    private val handler = Handler(Looper.getMainLooper())
    private var visualizer: Visualizer? = null

    private val ticker = object : Runnable {
        override fun run() {
            TuningController.refresh(this@MainActivity)
            handler.postDelayed(this, 1000)
        }
    }

    private val onChange: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        TuningController.addListener(onChange)
        handler.post(ticker)
        setupVisualizer()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        TuningController.removeListener(onChange)
    }

    override fun onDestroy() {
        super.onDestroy()
        visualizer?.release()
        visualizer = null
    }

    // ---------- UI ----------

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0E1216"))
            setPadding(dp(20), dp(28), dp(20), dp(20))
        }

        root.addView(label("ACG 去刺耳调音 · 原型 V1", 22f, Color.WHITE, bold = true))
        root.addView(spacer(8))

        trackView = label("♪ 未检测到播放中的歌曲", 15f, Color.parseColor("#B8C4CC"))
        root.addView(trackView)

        levelView = label("当前档位：关", 15f, Color.parseColor("#FFB37A"))
        root.addView(levelView)

        root.addView(spacer(16))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val order = listOf(Level.LIGHTER, Level.LIGHT, Level.MEDIUM, Level.STRONG, Level.OFF)
        for (lv in order) {
            val b = Button(this).apply {
                text = lv.label
                textSize = 15f
                isAllCaps = false
                setOnClickListener { onLevelClick(lv) }
            }
            val lp = LinearLayout.LayoutParams(0, dp(56), 1f)
            lp.setMargins(dp(2), 0, dp(2), 0)
            row.addView(b, lp)
            buttons[lv] = b
        }
        root.addView(row)

        root.addView(spacer(12))

        statusView = label("通知使用权：未开启", 13f, Color.parseColor("#9AA8B2"))
        root.addView(statusView)

        root.addView(Button(this).apply {
            text = "打开「通知使用权」设置"
            textSize = 14f
            isAllCaps = false
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        })

        engineView = label("DynamicsProcessing：未挂载", 13f, Color.parseColor("#9AA8B2"))
        root.addView(engineView)

        root.addView(spacer(16))
        root.addView(label("实时频谱（橙色 = 3.8–7.2 kHz 齿音/刺耳高发区）", 13f, Color.parseColor("#9AA8B2")))

        spectrum = SpectrumView(this)
        root.addView(spectrum, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(180)))

        return root
    }

    private fun render() {
        val track = TuningController.currentTrack
        trackView.text = if (track == null) {
            "♪ 未检测到播放中的歌曲"
        } else {
            val by = if (track.artist.isBlank()) "" else " — ${track.artist}"
            "♪ ${track.title}$by"
        }
        statusView.text = if (NowPlaying.isListenerEnabled(this)) {
            "通知使用权：已开启"
        } else {
            "通知使用权：未开启（点下面按钮开启，返回后生效）"
        }
        engineView.text = TuningController.engineError
            ?: if (TuningController.engineAttached) "DynamicsProcessing：已挂载全局混音" else "DynamicsProcessing：未挂载"
        levelView.text = "当前档位：${TuningController.currentLevel.label}"

        for ((lv, b) in buttons) {
            val selected = lv == TuningController.currentLevel
            b.isSelected = selected
            b.alpha = if (selected) 1f else 0.6f
        }
    }

    private fun onLevelClick(level: Level) {
        TuningController.setLevel(this, level)
        if (TuningController.currentTrack == null) {
            val why = if (NowPlaying.isListenerEnabled(this)) {
                "当前没有正在播放的歌曲（档位仅临时生效）"
            } else {
                "先开启通知使用权，才能识别歌曲并记住档位（档位仅临时生效）"
            }
            Toast.makeText(this, why, Toast.LENGTH_SHORT).show()
        }
        if (TuningController.engineError != null) {
            Toast.makeText(this, TuningController.engineError, Toast.LENGTH_SHORT).show()
        }
    }

    // ---------- 频谱 ----------

    private fun setupVisualizer() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
            return
        }
        if (visualizer != null) return
        try {
            @Suppress("DEPRECATION")
            val v = Visualizer(0)
            val maxSize = Visualizer.getCaptureSizeRange()[1]
            v.setCaptureSize(if (maxSize >= 1024) 1024 else maxSize)
            v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(
                    visualizer: Visualizer?,
                    waveform: ByteArray?,
                    samplingRate: Int
                ) = Unit

                override fun onFftDataCapture(
                    visualizer: Visualizer?,
                    fft: ByteArray?,
                    samplingRate: Int
                ) {
                    if (fft != null) spectrum.onFft(fft, samplingRate)
                }
            }, Visualizer.getMaxCaptureRate(), false, true)
            v.setEnabled(true)
            visualizer = v
        } catch (t: Throwable) {
            engineView.text = "频谱不可用：${t.javaClass.simpleName}"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            setupVisualizer()
        }
    }

    // ---------- 小工具 ----------

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

    private fun spacer(h: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(h))
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    companion object {
        private const val REQ_RECORD_AUDIO = 1001
    }
}
