package com.zhufu.deharsh

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import kotlin.math.abs

/**
 * 用 MediaProjection 的「音频播放捕获」（AudioPlaybackCapture）画频谱。
 * 仅用于频谱显示：不录音到文件、不上传。
 * 启动需要用户在系统弹窗里同意录屏/投放，并需要前台服务（Android 14+ 强制）。
 */
class PlaybackCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var recorder: AudioRecord? = null
    private var worker: Thread? = null
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            DiagLog.log("CAP", "系统音频捕获需要 Android 10+（当前 API ${Build.VERSION.SDK_INT}）")
            stopSelf()
            return START_NOT_STICKY
        }
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_DATA)
        if (resultCode == 0 || data == null) {
            DiagLog.log("CAP", "缺少 MediaProjection 授权数据，退出")
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            startForegroundSafely()
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(resultCode, data)
            projection = mp
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    DiagLog.log("CAP", "MediaProjection 被系统停止")
                    stopCapture()
                    stopSelf()
                }
            }, Handler(Looper.getMainLooper()))

            val cfg = AudioPlaybackCaptureConfiguration.Builder(mp)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .build()
            val fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val rec = AudioRecord.Builder()
                .setAudioFormat(fmt)
                .setBufferSizeInBytes(maxOf(minBuf * 2, 4096))
                .setAudioPlaybackCaptureConfig(cfg)
                .build()
            recorder = rec
            rec.startRecording()
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                DiagLog.log("CAP", "AudioRecord 未进入录音态 (state=${rec.state})")
                stopCapture()
                stopSelf()
                return START_NOT_STICKY
            }
            running = true
            SpectrumFeed.active = true
            SpectrumFeed.sampleRate = SAMPLE_RATE
            worker = Thread({ loop(rec) }, "acg-capture-fft").apply {
                isDaemon = true
                start()
            }
            DiagLog.log("CAP", "系统音频捕获已启动 sr=$SAMPLE_RATE state=${rec.state}")
        } catch (t: Throwable) {
            DiagLog.log("CAP", "启动失败: ${t.javaClass.simpleName}: ${t.message}")
            stopCapture()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun loop(rec: AudioRecord) {
        val buf = ShortArray(1024)
        var blocks = 0
        var peakAll = 0
        while (running) {
            val read = try {
                rec.read(buf, 0, buf.size)
            } catch (t: Throwable) {
                DiagLog.log("CAP", "read 异常: ${t.javaClass.simpleName}: ${t.message}")
                break
            }
            if (read < 0) {
                DiagLog.log("CAP", "read 返回错误 $read")
                break
            }
            if (read == 0) continue
            var peak = 0
            for (i in 0 until read) {
                val a = abs(buf[i].toInt())
                if (a > peak) peak = a
            }
            if (peak > peakAll) peakAll = peak
            val wave = FloatArray(buf.size)
            for (i in 0 until read) wave[i] = buf[i] / 32768f
            SpectrumFeed.wave = wave
            SpectrumFeed.lastUpdateAt = System.currentTimeMillis()
            SpectrumFeed.onWave?.invoke(wave)
            blocks++
            if (blocks == 1 || blocks % 200 == 0) {
                DiagLog.log("CAP", "读数块#$blocks 峰值=$peakAll")
            }
        }
        DiagLog.log("CAP", "读取循环退出 blocks=$blocks")
    }

    private fun startForegroundSafely() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "系统音频频谱捕获", NotificationManager.IMPORTANCE_LOW)
        )
        val notif: Notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("AutoEQ")
            .setContentText("正在捕获系统音频画频谱（仅用于显示）")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun stopCapture() {
        running = false
        SpectrumFeed.active = false
        try {
            recorder?.stop()
        } catch (_: Throwable) {
        }
        try {
            recorder?.release()
        } catch (_: Throwable) {
        }
        recorder = null
        try {
            projection?.stop()
        } catch (_: Throwable) {
        }
        projection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.zhufu.deharsh.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_DATA = "data"
        private const val CHANNEL_ID = "capture"
        private const val NOTIF_ID = 42
        private const val SAMPLE_RATE = 44100
    }
}
