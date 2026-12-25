package com.zhufu.deharsh

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.media.audiofx.Visualizer
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * 测试版界面：显示当前播放歌曲、五档按钮（较少/少/中/多/关）、实时频谱（高亮 3.8–7.2 kHz）、
 * 调音前后频响对比图、诊断状态行、日志报告导出。
 */
class MainActivity : Activity() {

    private lateinit var trackView: TextView
    private lateinit var levelView: TextView
    private lateinit var statusView: TextView
    private lateinit var engineView: TextView
    private lateinit var diagView: TextView
    private lateinit var waveform: WaveformView
    private lateinit var chart: ResponseChartView

    private val buttons = LinkedHashMap<Level, Button>()
    private val focusButtons = LinkedHashMap<Focus, Button>()
    private val handler = Handler(Looper.getMainLooper())
    private var visualizer: Visualizer? = null
    private var audioPermissionRequested = false

    private val ticker = object : Runnable {
        override fun run() {
            TuningController.refresh(this@MainActivity)
            if (visualizer == null &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            ) {
                setupVisualizer()
            }
            render()
            handler.postDelayed(this, 1000)
        }
    }

    private val onChange: () -> Unit = { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DiagLog.log("APP", "启动 v${appVersion()} 设备=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
        setContentView(buildUi())
    }

    override fun onResume() {
        super.onResume()
        DiagLog.log("PERM", "通知使用权=${NowPlaying.isListenerEnabled(this)} 录音权限=${checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED}")
        TuningController.addListener(onChange)
        handler.post(ticker)
        SpectrumFeed.onWave = { w -> runOnUiThread { waveform.pushFloats(w) } }
        setupVisualizer()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
        TuningController.removeListener(onChange)
        SpectrumFeed.onWave = null
    }

    override fun onDestroy() {
        super.onDestroy()
        TestTone.stop()
        visualizer?.release()
        visualizer = null
    }

    private fun appVersion(): String = runCatching {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    // ---------- UI ----------

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0E1216"))
            setPadding(dp(20), dp(24), dp(20), dp(20))
        }

        root.addView(label("ACG 去刺耳调音 · 测试版", 22f, Color.WHITE, bold = true))
        root.addView(spacer(8))

        trackView = label("♪ 未检测到播放中的歌曲", 15f, Color.parseColor("#B8C4CC"))
        root.addView(trackView)

        levelView = label("当前档位：关", 15f, Color.parseColor("#FFB37A"))
        root.addView(levelView)

        root.addView(spacer(14))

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

        root.addView(spacer(6))

        // 音域特化：增强某一音域，同时削弱另外两个（再点一次取消）
        val focusRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((f, fText) in listOf(Focus.LOW to "低频特化", Focus.MID to "中频特化", Focus.HIGH to "高频特化")) {
            val b = Button(this).apply {
                text = fText
                textSize = 14f
                isAllCaps = false
                setOnClickListener { onFocusClick(f) }
            }
            val lp = LinearLayout.LayoutParams(0, dp(48), 1f)
            lp.setMargins(dp(2), 0, dp(2), 0)
            focusRow.addView(b, lp)
            focusButtons[f] = b
        }
        root.addView(focusRow)

        root.addView(spacer(10))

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

        root.addView(spacer(14))
        root.addView(label("实时波形（圆角柱状，随声音实时变化）", 13f, Color.parseColor("#9AA8B2")))

        waveform = WaveformView(this)
        root.addView(waveform, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(170)))

        root.addView(spacer(14))
        root.addView(label("频响对比：灰色虚线 = 调音前（0 dB 平直），橙色 = 调音后（当前档位）", 13f, Color.parseColor("#9AA8B2")))

        chart = ResponseChartView(this)
        root.addView(chart, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(150)))

        root.addView(spacer(12))

        diagView = label("诊断: -", 11f, Color.parseColor("#7F8C96"))
        root.addView(diagView)

        root.addView(Button(this).apply {
            text = "导出日志报告（保存 + 分享）"
            textSize = 14f
            isAllCaps = false
            setOnClickListener { exportReport() }
        })

        root.addView(Button(this).apply {
            text = "复制诊断摘要到剪贴板"
            textSize = 14f
            isAllCaps = false
            setOnClickListener { copySummary() }
        })

        val toneRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((toneText, freq) in listOf("试听 5 kHz（2秒）" to 5000.0, "试听 1 kHz（2秒）" to 1000.0)) {
            val b = Button(this).apply {
                text = toneText
                textSize = 14f
                isAllCaps = false
                setOnClickListener {
                    if (TestTone.play(freq, 2.0)) {
                        handler.postDelayed({ TestTone.stop() }, 2300)
                        render()
                    }
                }
            }
            val lp = LinearLayout.LayoutParams(0, dp(52), 1f)
            lp.setMargins(dp(2), 0, dp(2), 0)
            toneRow.addView(b, lp)
        }
        root.addView(toneRow)

        root.addView(spacer(12))
        root.addView(label("备用频谱：系统音频捕获（MediaProjection）。Visualizer 收不到数据时用它，每次开启需同意系统录屏授权。", 12f, Color.parseColor("#7F8C96")))

        val capRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((capText, action) in listOf("开启系统音频频谱" to "start", "停止音频捕获" to "stop")) {
            val b = Button(this).apply {
                text = capText
                textSize = 14f
                isAllCaps = false
                setOnClickListener {
                    if (action == "start") startProjection() else stopProjection()
                }
            }
            val lp = LinearLayout.LayoutParams(0, dp(52), 1f)
            lp.setMargins(dp(2), 0, dp(2), 0)
            capRow.addView(b, lp)
        }
        root.addView(capRow)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0E1216"))
            addView(root)
        }
        return scroll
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
            "通知使用权：未开启（读不到歌名；开了才能按歌记住档位）"
        }
        engineView.text = TuningController.engineError
            ?: if (TuningController.engineAttached) "DynamicsProcessing：已挂载全局混音" else "DynamicsProcessing：未挂载"
        levelView.text = "当前档位：${TuningController.currentLevel.label}" +
            if (TuningController.currentFocus != Focus.NONE) " · ${TuningController.currentFocus.label}特化" else ""

        for ((lv, b) in buttons) {
            val selected = lv == TuningController.currentLevel
            b.isSelected = selected
            b.alpha = if (selected) 1f else 0.6f
        }
        for ((f, b) in focusButtons) {
            val selected = f == TuningController.currentFocus
            b.isSelected = selected
            b.alpha = if (selected) 1f else 0.6f
        }

        chart.setProfile(TuningProfile.of(TuningController.currentLevel, TuningController.currentFocus))
        diagView.text = DiagLog.stateLine(this)
    }

    private fun onLevelClick(level: Level) {
        TuningController.setLevel(this, level)
        if (TuningController.currentTrack == null) {
            val why = if (NowPlaying.isListenerEnabled(this)) {
                "当前没有正在播放的歌曲（档位临时生效）"
            } else {
                "先开启通知使用权，才能识别歌曲并记住档位（档位临时生效）"
            }
            Toast.makeText(this, why, Toast.LENGTH_SHORT).show()
        }
        if (TuningController.engineError != null) {
            Toast.makeText(this, TuningController.engineError, Toast.LENGTH_SHORT).show()
        }
        render()
    }

    private fun onFocusClick(focus: Focus) {
        val next = if (TuningController.currentFocus == focus) Focus.NONE else focus
        TuningController.setFocus(this, next)
        render()
    }

    // ---------- 系统音频捕获（备用频谱） ----------

    private fun startProjection() {
        try {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            @Suppress("DEPRECATION")
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJECTION)
        } catch (t: Throwable) {
            DiagLog.log("CAP", "请求录屏授权失败: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun stopProjection() {
        try {
            stopService(Intent(this, PlaybackCaptureService::class.java))
            DiagLog.log("CAP", "请求停止系统音频捕获")
        } catch (t: Throwable) {
            DiagLog.log("CAP", "停止失败: ${t.message}")
        }
    }

    @Deprecated("Activity 的旧 API，这边只用它拿 MediaProjection 授权结果")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PROJECTION) return
        if (resultCode == RESULT_OK && data != null) {
            DiagLog.log("CAP", "录屏授权通过，启动捕获服务")
            val i = Intent(this, PlaybackCaptureService::class.java)
                .putExtra(PlaybackCaptureService.EXTRA_RESULT_CODE, resultCode)
                .putExtra(PlaybackCaptureService.EXTRA_DATA, data)
            startForegroundService(i)
        } else {
            DiagLog.log("CAP", "录屏授权取消/拒绝 (resultCode=$resultCode)")
        }
    }

    // ---------- 日志报告 ----------

    private fun exportReport() {
        val report = DiagLog.buildReport(this)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val dir = getExternalFilesDir(null) ?: filesDir
        val file = File(dir, "ACGDeHarsh-report-$stamp.txt")
        val saved = runCatching { file.writeText(report) }.isSuccess
        DiagLog.log("REPORT", if (saved) "日志已写入 ${file.absolutePath}" else "写文件失败：${file.absolutePath}")
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "ACGDeHarsh 测试日志报告")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        try {
            startActivity(Intent.createChooser(share, "分享日志报告"))
            if (saved) Toast.makeText(this, "已保存：${file.absolutePath}", Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            Toast.makeText(this, if (saved) "已保存：${file.absolutePath}" else "导出失败：${t.message}", Toast.LENGTH_LONG).show()
        }
        render()
    }

    private fun copySummary() {
        val text = DiagLog.stateLine(this) + "\n\n" + DiagLog.snapshot().takeLast(4000)
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("ACGDeHarsh 诊断", text))
        Toast.makeText(this, "诊断摘要已复制", Toast.LENGTH_SHORT).show()
    }

    // ---------- 频谱 ----------

    private fun setupVisualizer() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (!audioPermissionRequested) {
                audioPermissionRequested = true
                DiagLog.log("VIS", "RECORD_AUDIO 未授权，请求权限")
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
            }
            return
        }
        if (visualizer != null) return
        try {
            @Suppress("DEPRECATION")
            val v = Visualizer(0)
            val size = min(1024, Visualizer.getCaptureSizeRange()[1])
            val rSize = v.setCaptureSize(size)
            DiagLog.captureSize = runCatching { v.getCaptureSize() }.getOrDefault(0)
            val rate = min(Visualizer.getMaxCaptureRate(), 10000)
            val rListener = v.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(
                    visualizer: Visualizer?,
                    waveform: ByteArray?,
                    samplingRate: Int
                ) {
                    if (waveform == null) return
                    DiagLog.waveCallbacks++
                    var peak = 0
                    for (b in waveform) {
                        val dev = abs((b.toInt() and 0xFF) - 128)
                        if (dev > peak) peak = dev
                    }
                    DiagLog.wavePeakRaw = peak
                    if (!SpectrumFeed.active) this@MainActivity.waveform.pushBytes(waveform)
                    val wn = DiagLog.waveCallbacks
                    if (wn == 1L || wn == 10L || wn % 200L == 0L) {
                        DiagLog.log(
                            "WAVE",
                            "回调#$wn size=${waveform.size} rate=${normalizeRate(samplingRate)}Hz peakDev=$peak"
                        )
                    }
                }

                override fun onFftDataCapture(
                    visualizer: Visualizer?,
                    fft: ByteArray?,
                    samplingRate: Int
                ) {
                    if (fft == null) return
                    val rateHz = normalizeRate(samplingRate)
                    DiagLog.fftCallbacks++
                    DiagLog.fftSamplingRate = rateHz
                    DiagLog.fftSamplingRateRaw = samplingRate
                    DiagLog.fftLastAt = System.currentTimeMillis()
                    var peak = 0
                    for (b in fft) {
                        val a = abs(b.toInt())
                        if (a > peak) peak = a
                    }
                    DiagLog.fftPeakRaw = peak
                    val n = DiagLog.fftCallbacks
                    if (n == 1L || n == 10L || n % 200L == 0L) {
                        DiagLog.log(
                            "FFT",
                            "回调#$n size=${fft.size} rate=${rateHz}Hz(原始$samplingRate) peak=$peak"
                        )
                    }
                    if (n % 100L == 0L && visualizer != null) {
                        runCatching {
                            val m = Visualizer.MeasurementPeakRms()
                            val rc = visualizer.getMeasurementPeakRms(m)
                            DiagLog.measurePeakMb = m.mPeak
                            DiagLog.measureRmsMb = m.mRms
                            if (n % 400L == 0L) {
                                DiagLog.log("VIS", "measure rc=$rc peak=${m.mPeak}mB rms=${m.mRms}mB")
                            }
                        }
                    }
                }
            }, rate, true, true)
            DiagLog.listenerResult = rListener
            val rMode = runCatching { v.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS) }.getOrDefault(-1)
            DiagLog.log("VIS", "setDataCaptureListener=$rListener setMeasurementMode=$rMode")
            val rEnable = v.setEnabled(true)
            DiagLog.enableResult = rEnable
            DiagLog.visualizerState = "已启用"
            visualizer = v
            DiagLog.log(
                "VIS",
                "初始化 OK size=$size setSize=$rSize capSize=${DiagLog.captureSize} listener=$rListener(rate=$rate) enable=$rEnable sampleRate=${runCatching { v.getSamplingRate() }.getOrDefault(-1)}"
            )
        } catch (t: Throwable) {
            DiagLog.visualizerState = "初始化失败: ${t.javaClass.simpleName}"
            DiagLog.log("VIS", "初始化失败: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO) {
            audioPermissionRequested = false
            val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
            DiagLog.log("VIS", "RECORD_AUDIO 授权结果=$granted")
            if (granted) setupVisualizer()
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

    /** Visualizer 的采样率单位是 mHz（48000000 = 48000 Hz），个别机型直接给 Hz，这里统一成 Hz */
    private fun normalizeRate(rate: Int): Int = if (rate >= 100000) rate / 1000 else rate

    companion object {
        private const val REQ_RECORD_AUDIO = 1001
        private const val REQ_PROJECTION = 1002
    }
}
