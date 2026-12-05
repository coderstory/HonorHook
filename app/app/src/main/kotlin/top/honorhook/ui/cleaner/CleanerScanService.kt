package top.honorhook.ui.cleaner

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import top.honorhook.R

/**
 * 扫描期间的前台服务。
 *
 * 设备自带的 HnFreezerController 会在 app 退到后台几秒后冻结进程（2026-12-03 实测：
 * 面板切走再回来才 `unfreeze forced ... reason=SPEEDUP`），冻结期间 find 的管道不再被读，
 * 整轮扫描停摆并最终超时。前台服务把进程钉在 foreground-service 状态，freezer 不碰它。
 *
 * 只保活，不持有任何扫描逻辑（扫描在 [CleanerRuntime] 的进程级 scope 里）。
 */
class CleanerScanService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannel(this)
        startForeground(NOTIFICATION_ID, buildNotification(this))
        return START_NOT_STICKY
    }

    companion object {
        private const val CHANNEL_ID = "cleaner_scan"
        private const val NOTIFICATION_ID = 0x0C1E
        private const val TITLE = "正在扫描垃圾文件"
        private const val TEXT = "遍历 /data 与 /cache，约 1~3 分钟；可切走，扫完回来即可"

        fun start(context: Context) {
            val app = context.applicationContext
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    app.startForegroundService(Intent(app, CleanerScanService::class.java))
                } else {
                    app.startService(Intent(app, CleanerScanService::class.java))
                }
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext
            runCatching { app.stopService(Intent(app, CleanerScanService::class.java)) }
        }

        private fun ensureChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    nm.createNotificationChannel(
                        NotificationChannel(CHANNEL_ID, "垃圾清理扫描", NotificationManager.IMPORTANCE_LOW)
                    )
                }
            }
        }

        private fun buildNotification(context: Context): Notification =
            Notification.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(TITLE)
                .setContentText(TEXT)
                .setOngoing(true)
                .setShowWhen(false)
                .setCategory(Notification.CATEGORY_SERVICE)
                .build()
    }
}
