package com.zhufu.deharsh

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import java.security.MessageDigest

/** 当前播放曲目（V1：只读 MediaSession 元数据，不抓音频流） */
data class Track(val key: String, val title: String, val artist: String)

object NowPlaying {

    /** 通知使用权是否已授予（用于读取活跃 MediaSession） */
    fun isListenerEnabled(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return nm.isNotificationListenerAccessGranted(
            ComponentName(context, NowPlayingListenerService::class.java)
        )
    }

    fun read(context: Context): Track? {
        val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return null
        val component = ComponentName(context, NowPlayingListenerService::class.java)
        val sessions: List<MediaController> = try {
            msm.getActiveSessions(component)
        } catch (_: SecurityException) {
            return null
        }
        for (controller in sessions) {
            val md = controller.metadata ?: continue
            val title = md.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
            if (title.isEmpty()) continue
            val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)?.trim().orEmpty()
            val mediaId = md.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)?.trim().orEmpty()
            // 优先用播放器给的 mediaId（同一首歌稳定）；没有就退回 歌名|歌手
            val rawKey = mediaId.ifEmpty { "$title|$artist" }
            return Track(sha1(rawKey), title, artist)
        }
        return null
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
