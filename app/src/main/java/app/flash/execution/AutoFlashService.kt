package app.flash.execution

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import app.flash.MainActivity
import app.flash.R

/**
 * Foreground service with a persistent "Flash scanning · Auto ON" notification. It keeps the
 * process alive so the scan loop and Auto Flash keep running while the app is not in front.
 * Android 14+ foreground service type: dataSync. The notification has a Stop action that stops
 * the service cleanly. Trade notifications are posted by [notifyTrade].
 */
class AutoFlashService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel()
        val notif = buildScanNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_SCAN) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_SCAN, "Auto Flash", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Auto Flash scanning status"
                }
            )
        }
        if (nm.getNotificationChannel(CHANNEL_TRADE) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_TRADE, "Executed trades", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Auto Flash trade results"
                }
            )
        }
    }

    private fun buildScanNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, AutoFlashService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_SCAN)
            .setSmallIcon(R.drawable.ic_flash_mark)
            .setContentTitle("Flash scanning · Auto ON")
            .setContentText("Watching enabled chains for green deals")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .build()
    }

    companion object {
        const val CHANNEL_SCAN = "flash_auto_scan"
        const val CHANNEL_TRADE = "flash_auto_trades"
        const val CHANNEL_STAR = "flash_starred_green"
        private const val STAR_NOTIF_ID = 1003
        const val NOTIF_ID = 1001
        const val ACTION_STOP = "app.flash.action.STOP_AUTO"
        private const val TRADE_NOTIF_ID = 1002

        fun start(context: Context) {
            val intent = Intent(context, AutoFlashService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AutoFlashService::class.java))
        }

        /** C4: local notification when a starred deal turns green. */
        fun notifyStarred(context: Context, text: String) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL_STAR) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_STAR, "Starred deals", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "A starred deal turned green"
                    }
                )
            }
            val open = PendingIntent.getActivity(
                context, 3, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_STAR)
                .setSmallIcon(R.drawable.ic_flash_mark)
                .setContentTitle("Starred deal is green")
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            runCatching { nm.notify(STAR_NOTIF_ID, notif) }
        }

        /** Posts one notification per executed trade, e.g. "+$2.81 on Base". */
        fun notifyTrade(context: Context, text: String) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL_TRADE) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_TRADE, "Executed trades", NotificationManager.IMPORTANCE_DEFAULT)
                )
            }
            val open = PendingIntent.getActivity(
                context, 2, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, CHANNEL_TRADE)
                .setSmallIcon(R.drawable.ic_flash_mark)
                .setContentTitle("Flash")
                .setContentText(text)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build()
            runCatching { nm.notify(TRADE_NOTIF_ID, notif) }
        }
    }
}
