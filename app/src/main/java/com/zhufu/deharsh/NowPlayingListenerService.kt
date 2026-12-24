package com.zhufu.deharsh

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * 通知使用权服务：V1 里它本身不做通知解析，只是让本应用有权读取活跃 MediaSession；
 * 通知变化（多半是媒体控制通知）时触发一次刷新：读歌名 → 恢复该歌曲保存的档位。
 */
class NowPlayingListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        TuningController.refresh(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        TuningController.refresh(applicationContext)
    }
}
