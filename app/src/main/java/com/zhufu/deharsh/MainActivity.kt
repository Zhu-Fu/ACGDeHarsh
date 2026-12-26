package com.zhufu.deharsh

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.audiofx.Visualizer
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * AutoEQ（原 ACGDeHarsh / 曲风免调）界面：三个页签。
 * - 调音：当前歌曲、五档力度、音域特化、实时波形、频响对比（只留最核心的调音内容）
 * - 设置：全局设置（默认档位 / 按歌记忆 / 图表开关）、权限与状态、工具与诊断
 * - 关于：软件说明、作者与开源、调音来源、隐私
 */
class MainActivity : Activity() {

    private lateinit var trackView: TextView
    private lateinit var levelView: TextView
    private lateinit var levelHintView: TextView
    private lateinit var statusView: TextView
    private lateinit var engineView: TextView
    private lateinit var diagView: TextView
    private lateinit var songCountView: TextView
    private lateinit var waveform: WaveformView
    private lateinit var chart: ResponseChartView
    private lateinit var waveformCard: LinearLayout
    private lateinit var chartCard: LinearLayout

    private val buttons = LinkedHashMap<Level, Button>()
    private val focusButtons = LinkedHashMap<Focus, Button>()
    private val defaultButtons = LinkedHashMap<Level, Button>()
    private val pages = arrayOfNulls<ScrollView>(PAGE_COUNT)
    private val tabs = arrayOfNulls<TextView>(PAGE_COUNT)

    private val handler = Handler(Looper.getMainLooper())
    private var visualizer: Visualizer? = null
    private var audioPermissionRequested = false
    private var rememberSwitch: Switch? = null
    private var waveformSwitch: Switch? = null
    private var chartSwitch: Switch? = null
    private var syncingSwitches = false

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

    // ---------- 界面骨架 ----------

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C_BG)
        }
        root.addView(buildHeader())

        val content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        pages[PAGE_TUNING] = wrapScroll(buildTuningPage())
        pages[PAGE_SETTINGS] = wrapScroll(buildSettingsPage())
        pages[PAGE_ABOUT] = wrapScroll(buildAboutPage())
        for (p in pages) content.addView(p, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))
        root.addView(content)

        root.addView(buildTabBar())
        switchPage(PAGE_TUNING)
        return root
    }

    private fun buildHeader(): View {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C_SURFACE)
            setPadding(dp(20), dp(16), dp(20), dp(12))
        }
        header.addView(label(getString(R.string.app_name), 24f, C_PRIMARY_DARK, bold = true))
        header.addView(label("全曲风一键调音，不必逐首调 EQ", 12f, C_MUTED).apply {
            setPadding(0, dp(2), 0, 0)
        })
        return header
    }

    private fun buildTabBar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(C_SURFACE)
            setPadding(dp(10), dp(8), dp(10), dp(10))
            elevation = dp(8).toFloat()
        }
        val names = listOf("调音", "设置", "关于")
        for (i in names.indices) {
            val tab = TextView(this).apply {
                text = names[i]
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { switchPage(i) }
            }
            bar.addView(tab, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            })
            tabs[i] = tab
        }
        return bar
    }

    private fun switchPage(index: Int) {
        for (i in pages.indices) {
            pages[i]?.visibility = if (i == index) View.VISIBLE else View.GONE
        }
        for (i in tabs.indices) {
            val selected = i == index
            tabs[i]?.apply {
                setTextColor(if (selected) C_PRIMARY else C_MUTED)
                typeface = if (selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                background = if (selected) {
                    GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(C_PRIMARY_SOFT)
                    }
                } else {
                    null
                }
            }
        }
        render()
    }

    private fun wrapScroll(page: View): ScrollView = ScrollView(this).apply {
        isFillViewport = true
        setBackgroundColor(C_BG)
        addView(page)
        visibility = View.GONE
    }

    // ---------- 调音页 ----------

    private fun buildTuningPage(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }

        // 当前播放
        val nowCard = card()
        nowCard.addView(label("正在播放", 12f, C_MUTED))
        trackView = label("♪ 未检测到播放中的歌曲", 17f, C_TEXT, bold = true).apply {
            setPadding(0, dp(4), 0, 0)
        }
        nowCard.addView(trackView)
        levelView = label("当前档位：关", 14f, C_PRIMARY, bold = true).apply {
            setPadding(0, dp(6), 0, 0)
        }
        nowCard.addView(levelView)
        page.addView(nowCard)

        // 调音力度 + 音域特化
        val levelCard = card()
        levelCard.addView(sectionTitle("调音力度"))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (lv in listOf(Level.LIGHTER, Level.LIGHT, Level.MEDIUM, Level.STRONG, Level.OFF)) {
            val b = clickableButton(lv.label, 15f) { onLevelClick(lv) }
            val lp = LinearLayout.LayoutParams(0, dp(50), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            row.addView(b, lp)
            buttons[lv] = b
        }
        levelCard.addView(row)
        levelHintView = label("", 12f, C_MUTED).apply { setPadding(0, dp(8), 0, 0) }
        levelCard.addView(levelHintView)

        levelCard.addView(divider())

        levelCard.addView(sectionTitle("音域特化（全局）"))
        val focusRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((f, fText) in listOf(Focus.LOW to "低频", Focus.MID to "中频", Focus.HIGH to "高频")) {
            val b = clickableButton(fText, 14f) { onFocusClick(f) }
            val lp = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            focusRow.addView(b, lp)
            focusButtons[f] = b
        }
        levelCard.addView(focusRow)
        levelCard.addView(label("再点一次取消；档位为「关」时点它会自动切到「中」。", 12f, C_MUTED).apply {
            setPadding(0, dp(8), 0, 0)
        })
        engineView = label("DynamicsProcessing：未挂载", 12f, C_MUTED).apply {
            setPadding(0, dp(10), 0, 0)
        }
        levelCard.addView(engineView)
        page.addView(levelCard)

        // 实时波形
        waveformCard = card()
        waveformCard.addView(sectionTitle("实时波形"))
        waveformCard.addView(label("随系统声音实时变化", 12f, C_MUTED).apply {
            setPadding(0, dp(2), 0, dp(8))
        })
        waveform = WaveformView(this)
        waveformCard.addView(waveform, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(150)
        ))
        page.addView(waveformCard)

        // 频响对比
        chartCard = card()
        chartCard.addView(sectionTitle("频响对比"))
        chartCard.addView(label("灰虚线 = 调音前 · 蓝实线 = 调音后 · 淡蓝区 = 3.8–7.2 kHz 齿音区", 11f, C_MUTED).apply {
            setPadding(0, dp(2), 0, dp(8))
        })
        chart = ResponseChartView(this)
        chartCard.addView(chart, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(140)
        ))
        page.addView(chartCard)

        return page
    }

    // ---------- 设置页 ----------

    private fun buildSettingsPage(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }

        // 全局设置
        val global = card()
        global.addView(sectionTitle("全局设置"))
        global.addView(label("默认档位（新歌或未记住时使用）", 13f, C_TEXT).apply {
            setPadding(0, dp(10), 0, dp(6))
        })
        val defRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (lv in listOf(Level.LIGHTER, Level.LIGHT, Level.MEDIUM, Level.STRONG, Level.OFF)) {
            val b = clickableButton(lv.label, 14f) {
                GlobalSettings.setDefaultLevel(this, lv)
                TuningController.reloadSettings(this)
                render()
            }
            val lp = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            defRow.addView(b, lp)
            defaultButtons[lv] = b
        }
        global.addView(defRow)

        global.addView(settingSwitch(
            "按歌记住每首的档位",
            "开启：每首歌各记各的；关闭：所有歌统一用默认档位",
            GlobalSettings.rememberPerSong(this),
            onSwitch = { rememberSwitch = it }
        ) { checked ->
            GlobalSettings.setRememberPerSong(this, checked)
            TuningController.reloadSettings(this)
            render()
        })
        global.addView(settingSwitch(
            "显示实时波形",
            "关闭后「调音」页不显示波形图",
            GlobalSettings.showWaveform(this),
            onSwitch = { waveformSwitch = it }
        ) { checked ->
            GlobalSettings.setShowWaveform(this, checked)
            render()
        })
        global.addView(settingSwitch(
            "显示频响对比图",
            "关闭后「调音」页不显示调音前后曲线",
            GlobalSettings.showChart(this),
            onSwitch = { chartSwitch = it }
        ) { checked ->
            GlobalSettings.setShowChart(this, checked)
            render()
        })
        songCountView = label("已记住 0 首歌的档位", 12f, C_MUTED).apply {
            setPadding(0, dp(10), 0, 0)
        }
        global.addView(songCountView)
        global.addView(wideButton("导出歌曲记忆（JSON）") { exportMemory() })
        global.addView(wideButton("导入歌曲记忆（JSON）") { pickMemoryFile() })
        global.addView(caption("JSON 包含每首歌的档位、默认档位与音域特化；导入会覆盖同歌曲的旧档位。"))
        global.addView(wideButton("清空歌曲记忆") {
            val n = LevelStore.songCount(this)
            LevelStore.clearSongs(this)
            Toast.makeText(this, "已清空 $n 首歌的档位记忆", Toast.LENGTH_SHORT).show()
            render()
        })
        page.addView(global)

        // 权限与运行状态
        val perm = card()
        perm.addView(sectionTitle("权限与运行状态"))
        statusView = label("通知使用权：未开启", 13f, C_MUTED).apply {
            setPadding(0, dp(8), 0, 0)
        }
        perm.addView(statusView)
        perm.addView(wideButton("打开「通知使用权」设置") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        perm.addView(caption("通知使用权只用于读取当前播放歌曲的歌名、歌手；开启后才能按歌记忆自动切档。"))
        perm.addView(label("备用波形：系统音频捕获（MediaProjection）", 13f, C_TEXT, bold = true).apply {
            setPadding(0, dp(12), 0, 0)
        })
        perm.addView(caption("Visualizer 收不到声音时，用它捕获系统播放的音频来画波形。每次开启需同意系统授权；只用于显示，不存文件、不上传。"))
        val capRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        for ((capText, action) in listOf("开启系统音频波形" to "start", "停止音频捕获" to "stop")) {
            val b = clickableButton(capText, 13f) {
                if (action == "start") startProjection() else stopProjection()
            }
            val lp = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            capRow.addView(b, lp)
        }
        perm.addView(capRow)
        page.addView(perm)

        // 工具与诊断
        val tools = card()
        tools.addView(sectionTitle("工具与诊断"))
        val toneRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        for ((toneText, freq) in listOf("试听 5 kHz（2 秒）" to 5000.0, "试听 1 kHz（2 秒）" to 1000.0)) {
            val b = clickableButton(toneText, 13f) {
                if (TestTone.play(freq, 2.0)) {
                    handler.postDelayed({ TestTone.stop() }, 2300)
                    render()
                }
            }
            val lp = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }
            toneRow.addView(b, lp)
        }
        tools.addView(toneRow)
        diagView = label("诊断: -", 11f, C_MUTED).apply {
            setPadding(0, dp(10), 0, 0)
            setLineSpacing(0f, 1.2f)
        }
        tools.addView(diagView)
        tools.addView(wideButton("导出日志报告（保存 + 分享）") { exportReport() })
        tools.addView(wideButton("复制诊断摘要到剪贴板") { copySummary() })
        page.addView(tools)

        return page
    }

    // ---------- 关于页 ----------

    private fun buildAboutPage(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }

        val intro = card()
        intro.addView(label(getString(R.string.app_name), 22f, C_PRIMARY_DARK, bold = true))
        intro.addView(label("版本 ${appVersion()}", 12f, C_MUTED).apply {
            setPadding(0, dp(4), 0, 0)
        })
        intro.addView(bodyText("为曲风太多、懒得逐首调 EQ 的人做的全曲风调音器。一次选档，整条 10 段曲线一起变；同一首歌再次播放会自动恢复。"))
        page.addView(intro)

        val author = card()
        author.addView(sectionTitle("作者与开源"))
        author.addView(bodyText("界面 / 代码作者：人类 CA 与 AI 贝法\n许可证：AGPL-3.0-or-later"))
        author.addView(autoLinkText("仓库：https://github.com/Zhu-Fu/ACGDeHarsh"))
        author.addView(wideButton("打开项目仓库") { openUrl("https://github.com/Zhu-Fu/ACGDeHarsh") })
        page.addView(author)

        val src = card()
        src.addView(sectionTitle("调音来源"))
        src.addView(bodyText("基座曲线：杰理 SDK 蓝牙音箱 10 段均衡器 Pop 预置（31/62/125/250/500/1k/2k/4k/8k/16k Hz）。"))
        src.addView(bodyText("去齿音修正：4 kHz −3 dB、8 kHz −1 dB、16 kHz +1 dB（参照 vivo/iQOO 官方频段说明与社区「4–6 kHz 往下拉」的共识）。"))
        src.addView(bodyText("五档力度：基座曲线按 30% / 50% / 70% / 100% 缩放，「关」为完全旁路；同时启用 Limiter（−1 dB，10:1）防削波。"))
        src.addView(bodyText("音域特化：目标音域 +3 dB，其余两个音域 −3 dB，叠加在五档曲线之上。"))
        src.addView(label("参考来源", 13f, C_TEXT, bold = true).apply {
            setPadding(0, dp(10), 0, 0)
        })
        src.addView(autoLinkText(
            "· 杰理 SDK 10 段 EQ 文档：https://doc.zh-jieli.com/SDKWiki/master/Jieli-Tech/Android-JL_Bluetooth/audio-processing/eq-control.html\n" +
                "· vivo / iQOO 均衡器说明：https://vivo.com.cn/service/questions/all?categoryId=156&questionId=2132\n" +
                "· 一加社区《十段均衡器的设置和参数》：https://bbs.oneplus.com/thread/660117\n" +
                "· 漫步者社区参数 EQ：https://bbs-pc.edifier.com/post/48694"
        ))
        src.addView(wideButton("查看完整调音依据") {
            openUrl("https://github.com/Zhu-Fu/ACGDeHarsh/blob/main/docs/tuning-basis.md")
        })
        page.addView(src)

        val privacy = card()
        privacy.addView(sectionTitle("隐私"))
        privacy.addView(bodyText("档位与设置只保存在本机，不联网、不上传。\n通知使用权只读取当前播放歌曲的 歌名 / 歌手 / mediaId。\n录音权限只用于 Visualizer 波形；系统音频捕获只用于备用波形，不录音、不存文件。\n导出的歌曲记忆只在点击导出时生成，交给系统分享；导入只读取你选择的 JSON 文件。"))
        page.addView(privacy)

        page.addView(label("本软件按「原样」提供，不附带任何担保。", 11f, C_MUTED).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })

        return page
    }

    // ---------- 刷新 ----------

    private fun render() {
        val track = TuningController.currentTrack
        trackView.text = if (track == null) {
            "♪ 未检测到播放中的歌曲"
        } else {
            val by = if (track.artist.isBlank()) "" else " — ${track.artist}"
            "♪ ${track.title}$by"
        }
        val remember = GlobalSettings.rememberPerSong(this)
        levelView.text = "当前档位：${TuningController.currentLevel.label}" +
            if (TuningController.currentFocus != Focus.NONE) " · ${TuningController.currentFocus.label}特化" else ""
        levelHintView.text = if (remember) {
            "点一下立即生效；同一首歌下次播放会自动恢复该档位"
        } else {
            "点一下立即生效；按歌记忆已关闭，换歌后会回到默认档位"
        }
        statusView.text = if (NowPlaying.isListenerEnabled(this)) {
            "通知使用权：已开启"
        } else {
            "通知使用权：未开启（读不到歌名；开了才能按歌记住档位）"
        }
        val err = TuningController.engineError
        engineView.text = err ?: if (TuningController.engineAttached) {
            "DynamicsProcessing：已挂载全局混音"
        } else {
            "DynamicsProcessing：未挂载"
        }
        engineView.setTextColor(
            when {
                err != null -> C_ERROR
                TuningController.engineAttached -> C_PRIMARY
                else -> C_MUTED
            }
        )

        for ((lv, b) in buttons) stylePill(b, lv == TuningController.currentLevel)
        for ((f, b) in focusButtons) stylePill(b, f == TuningController.currentFocus)
        val def = GlobalSettings.defaultLevel(this)
        for ((lv, b) in defaultButtons) stylePill(b, lv == def)

        syncingSwitches = true
        rememberSwitch?.isChecked = GlobalSettings.rememberPerSong(this)
        waveformSwitch?.isChecked = GlobalSettings.showWaveform(this)
        chartSwitch?.isChecked = GlobalSettings.showChart(this)
        syncingSwitches = false

        waveformCard.visibility = if (GlobalSettings.showWaveform(this)) View.VISIBLE else View.GONE
        chartCard.visibility = if (GlobalSettings.showChart(this)) View.VISIBLE else View.GONE
        songCountView.text = "已记住 ${LevelStore.songCount(this)} 首歌的档位"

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

    // ---------- 系统音频捕获（备用波形） ----------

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

    @Deprecated("Activity 的旧 API，这边只用它拿 MediaProjection 授权结果和导入文件")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_IMPORT) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) {
                importMemory(uri)
            } else {
                DiagLog.log("IMPORT", "取消选择导入文件 (resultCode=$resultCode)")
            }
            return
        }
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

    // ---------- 歌曲记忆导入导出 ----------

    private fun exportMemory() {
        val songs = LevelStore.all(this)
        val root = JSONObject()
        root.put("app", "AutoEQ")
        root.put("version", appVersion())
        root.put("exportedAt", SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date()))
        root.put("defaultLevel", GlobalSettings.defaultLevel(this).id)
        root.put("rememberPerSong", GlobalSettings.rememberPerSong(this))
        root.put("focus", LevelStore.getFocus(this).id)
        val arr = JSONArray()
        for ((key, level) in songs.toSortedMap()) {
            val item = JSONObject()
            item.put("key", key)
            item.put("level", level.id)
            item.put("label", level.label)
            arr.put(item)
        }
        root.put("songs", arr)
        val text = root.toString(2)

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val dir = getExternalFilesDir(null) ?: filesDir
        val file = File(dir, "autoeq-memory-$stamp.json")
        val saved = runCatching { file.writeText(text) }.isSuccess
        DiagLog.log(
            "EXPORT",
            if (saved) "歌曲记忆已导出（${songs.size} 首）：${file.absolutePath}"
            else "歌曲记忆导出写文件失败：${file.absolutePath}"
        )
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "AutoEQ 歌曲记忆导出")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        try {
            startActivity(Intent.createChooser(share, "分享歌曲记忆"))
            if (saved) {
                Toast.makeText(this, "已导出 ${songs.size} 首：${file.name}", Toast.LENGTH_LONG).show()
            } else {
                Toast.makeText(this, "写文件失败，已改为分享文本", Toast.LENGTH_LONG).show()
            }
        } catch (t: Throwable) {
            Toast.makeText(
                this,
                if (saved) "已保存：${file.absolutePath}" else "导出失败：${t.message}",
                Toast.LENGTH_LONG
            ).show()
        }
        render()
    }

    private fun pickMemoryFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_IMPORT)
        } catch (t: Throwable) {
            DiagLog.log("IMPORT", "打开文件选择器失败: ${t.javaClass.simpleName}: ${t.message}")
            Toast.makeText(this, "无法打开文件选择器：${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun importMemory(uri: Uri) {
        val text = runCatching {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        if (text.isNullOrBlank()) {
            DiagLog.log("IMPORT", "读取失败或文件为空: $uri")
            Toast.makeText(this, "读取失败或文件为空", Toast.LENGTH_SHORT).show()
            return
        }
        val root = runCatching { JSONObject(text) }.getOrNull()
        if (root == null) {
            DiagLog.log("IMPORT", "不是有效的 JSON: $uri")
            Toast.makeText(this, "不是有效的 JSON 文件", Toast.LENGTH_SHORT).show()
            return
        }
        val songsJson = root.optJSONArray("songs")
        if (songsJson == null) {
            DiagLog.log("IMPORT", "JSON 缺少 songs 数组: $uri")
            Toast.makeText(this, "不是 AutoEQ 导出的歌曲记忆文件（缺少 songs）", Toast.LENGTH_SHORT).show()
            return
        }
        val entries = LinkedHashMap<String, Level>()
        var skipped = 0
        for (i in 0 until songsJson.length()) {
            val item = songsJson.optJSONObject(i)
            val key = if (item != null && item.has("key") && !item.isNull("key")) {
                item.optString("key")
            } else {
                null
            }
            val level = if (item != null && item.has("level") && !item.isNull("level")) {
                Level.fromIdOrNull(item.optString("level"))
            } else {
                null
            }
            if (key.isNullOrBlank() || level == null) {
                skipped++
                continue
            }
            entries[key] = level
        }
        val default = if (root.has("defaultLevel") && !root.isNull("defaultLevel")) {
            Level.fromIdOrNull(root.optString("defaultLevel"))
        } else {
            null
        }
        val remember = if (root.has("rememberPerSong") && !root.isNull("rememberPerSong")) {
            root.optBoolean("rememberPerSong")
        } else {
            null
        }
        val focus = if (root.has("focus") && !root.isNull("focus")) {
            Focus.fromIdOrNull(root.optString("focus"))
        } else {
            null
        }

        val message = buildString {
            append("可导入 ${entries.size} 首歌曲的档位")
            if (skipped > 0) append("（跳过 $skipped 条无效记录）")
            append("。\n\n同歌曲的旧档位会被覆盖，其他歌曲保留。\n")
            if (default != null) append("默认档位：${default.label}\n")
            if (remember != null) append("按歌记忆：${if (remember) "开启" else "关闭"}\n")
            if (focus != null) append("音域特化：${focus.label}\n")
            if (default == null && remember == null && focus == null) {
                append("文件未包含全局设置，只导入歌曲档位。\n")
            }
        }
        AlertDialog.Builder(this)
            .setTitle("导入歌曲记忆")
            .setMessage(message.trim())
            .setNegativeButton("取消", null)
            .setPositiveButton("导入") { _, _ ->
                for ((key, level) in entries) LevelStore.set(this, key, level)
                default?.let { GlobalSettings.setDefaultLevel(this, it) }
                remember?.let { GlobalSettings.setRememberPerSong(this, it) }
                focus?.let { LevelStore.setFocus(this, it) }
                TuningController.reloadFromStore(this)
                DiagLog.log(
                    "IMPORT",
                    "导入完成：${entries.size} 首，跳过 $skipped，默认档位=${default?.label ?: "-"}，按歌记忆=${remember ?: "-"}，音域特化=${focus?.label ?: "-"}"
                )
                Toast.makeText(this, "已导入 ${entries.size} 首歌曲的档位", Toast.LENGTH_SHORT).show()
                render()
            }
            .show()
    }

    // ---------- 日志报告 ----------

    private fun exportReport() {
        val report = DiagLog.buildReport(this)
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val dir = getExternalFilesDir(null) ?: filesDir
        val file = File(dir, "autoeq-report-$stamp.txt")
        val saved = runCatching { file.writeText(report) }.isSuccess
        DiagLog.log("REPORT", if (saved) "日志已写入 ${file.absolutePath}" else "写文件失败：${file.absolutePath}")
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "AutoEQ 测试日志报告")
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
        cm?.setPrimaryClip(ClipData.newPlainText("AutoEQ 诊断", text))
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

    // ---------- 界面小部件 ----------

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(C_SURFACE)
            setStroke(dp(1), C_STROKE)
        }
        setPadding(dp(16), dp(14), dp(16), dp(14))
        elevation = dp(1).toFloat()
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) }
    }

    private fun sectionTitle(text: String): TextView =
        label(text, 14f, C_PRIMARY_DARK, bold = true)

    private fun divider(): View = View(this).apply {
        setBackgroundColor(C_STROKE)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
        ).apply {
            topMargin = dp(14)
            bottomMargin = dp(12)
        }
    }

    private fun clickableButton(text: String, size: Float, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            textSize = size
            isAllCaps = false
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(C_SURFACE)
                setStroke(dp(1), C_STROKE)
            }
            setTextColor(C_PRIMARY_DARK)
            setOnClickListener { onClick() }
        }

    private fun wideButton(text: String, onClick: () -> Unit): Button =
        clickableButton(text, 14f, onClick).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(46)
            ).apply { topMargin = dp(8) }
        }

    private fun stylePill(b: Button, selected: Boolean) {
        b.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            if (selected) {
                setColor(C_PRIMARY)
                setStroke(dp(1), C_PRIMARY)
            } else {
                setColor(C_SURFACE)
                setStroke(dp(1), C_STROKE)
            }
        }
        b.setTextColor(if (selected) Color.WHITE else C_PRIMARY_DARK)
        b.isSelected = selected
    }

    private fun settingSwitch(
        title: String,
        desc: String,
        checked: Boolean,
        onSwitch: (Switch) -> Unit = {},
        onChange: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(label(title, 14f, C_TEXT))
        col.addView(label(desc, 11f, C_MUTED).apply { setPadding(0, dp(2), 0, 0) })
        row.addView(col, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val sw = Switch(this).apply {
            isChecked = checked
            thumbTintList = ColorStateList(
                states, intArrayOf(C_PRIMARY, Color.parseColor("#9DB2CC"))
            )
            trackTintList = ColorStateList(
                states, intArrayOf(Color.parseColor("#9EC3F0"), Color.parseColor("#DCE7F5"))
            )
            setOnCheckedChangeListener { _, isChecked ->
                if (!syncingSwitches) onChange(isChecked)
            }
        }
        onSwitch(sw)
        row.addView(sw)
        return row
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (t: Throwable) {
            Toast.makeText(this, "打不开链接：${t.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

    private fun caption(text: String): TextView = label(text, 12f, C_MUTED).apply {
        setLineSpacing(0f, 1.2f)
        setPadding(0, dp(6), 0, 0)
    }

    private fun bodyText(text: String): TextView = label(text, 13f, C_TEXT).apply {
        setLineSpacing(0f, 1.25f)
        setPadding(0, dp(8), 0, 0)
    }

    private fun autoLinkText(text: String, size: Float = 12f, color: Int = C_MUTED): TextView =
        label("", size, color).apply {
            autoLinkMask = Linkify.WEB_URLS
            this.text = text
            setLineSpacing(0f, 1.25f)
            setPadding(0, dp(6), 0, 0)
            setLinkTextColor(C_PRIMARY)
            movementMethod = LinkMovementMethod.getInstance()
        }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    /** Visualizer 的采样率单位是 mHz（48000000 = 48000 Hz），个别机型直接给 Hz，这里统一成 Hz */
    private fun normalizeRate(rate: Int): Int = if (rate >= 100000) rate / 1000 else rate

    companion object {
        private const val REQ_RECORD_AUDIO = 1001
        private const val REQ_PROJECTION = 1002
        private const val REQ_IMPORT = 1003
        private const val PAGE_COUNT = 3
        private const val PAGE_TUNING = 0
        private const val PAGE_SETTINGS = 1
        private const val PAGE_ABOUT = 2

        // 蓝白主色
        private val C_BG = Color.parseColor("#F2F7FD")
        private val C_SURFACE = Color.parseColor("#FFFFFF")
        private val C_PRIMARY = Color.parseColor("#1F6FEB")
        private val C_PRIMARY_DARK = Color.parseColor("#0D3B7A")
        private val C_PRIMARY_SOFT = Color.parseColor("#E3EFFC")
        private val C_STROKE = Color.parseColor("#D3E2F5")
        private val C_TEXT = Color.parseColor("#16294A")
        private val C_MUTED = Color.parseColor("#66788F")
        private val C_ERROR = Color.parseColor("#B3261E")
    }
}
