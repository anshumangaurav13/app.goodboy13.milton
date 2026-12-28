package app.goodboy13.milton.core.timelapse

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
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.goodboy13.milton.MainActivity
import java.util.concurrent.atomic.AtomicReference

/**
 * Foreground service that keeps the process alive while exporting a timelapse MP4 in the background
 * (e.g., when the user minimizes the app or switches tasks).
 */
class TimelapseExportService : Service() {

    companion object {
        private const val TAG = "TimelapseExportService"
        private const val CHANNEL_ID = "timelapse_export"
        private const val NOTIFICATION_ID = 4201
        private const val RESULT_NOTIFICATION_ID = 4202
        private const val PROGRESS_THROTTLE_MS = 250L

        const val ACTION_START = "app.goodboy13.milton.action.TIMELAPSE_EXPORT_START"
        const val ACTION_CANCEL = "app.goodboy13.milton.action.TIMELAPSE_EXPORT_CANCEL"
        const val EXTRA_TITLE = "extra_title"

        @Volatile
        private var activeInstance: TimelapseExportService? = null

        @Volatile
        private var lastProgressUpdateMs: Long = 0L

        @Volatile
        private var currentTitle: String = "Timelapse"

        private val cancelCallback = AtomicReference<(() -> Unit)?>(null)

        fun setCancelHandler(handler: (() -> Unit)?) {
            cancelCallback.set(handler)
        }

        fun start(context: Context, title: String) {
            currentTitle = title.ifBlank { "Timelapse" }
            lastProgressUpdateMs = 0L
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, TimelapseExportService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, currentTitle)
            }
            try {
                ContextCompat.startForegroundService(appCtx, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start foreground export service", e)
            }
        }

        fun updateProgress(current: Int, total: Int) {
            val svc = activeInstance ?: return
            val now = SystemClock.elapsedRealtime()
            if (current < total && now - lastProgressUpdateMs < PROGRESS_THROTTLE_MS) {
                return
            }
            lastProgressUpdateMs = now
            svc.notifyProgress(current, total)
        }

        fun finish(context: Context, success: Boolean, message: String) {
            val appCtx = context.applicationContext
            ensureNotificationChannel(appCtx)
            val svc = activeInstance
            if (svc != null) {
                svc.stopForegroundCompat()
                svc.stopSelf()
            } else {
                try {
                    appCtx.stopService(Intent(appCtx, TimelapseExportService::class.java))
                } catch (_: Exception) {
                }
            }
            if (message.isNotBlank()) {
                postResultNotification(appCtx, success, message)
            }
        }

        private fun ensureNotificationChannel(context: Context) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val existing = mgr.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Timelapse Export",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Progress notifications for background timelapse MP4 exports"
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(channel)
            }
        }

        private fun postResultNotification(context: Context, success: Boolean, message: String) {
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_save)
                .setContentTitle(if (success) "Timelapse exported" else "Timelapse export failed")
                .setContentText(message)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
            try {
                mgr.notify(RESULT_NOTIFICATION_ID, notification)
            } catch (e: SecurityException) {
                Log.w(TAG, "POST_NOTIFICATIONS denied; skipping result notification", e)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        ensureNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                cancelCallback.get()?.invoke()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }?.let {
                    currentTitle = it
                }
                val notification = buildProgressNotification(current = 0, total = 0)
                try {
                    if (Build.VERSION.SDK_INT >= 35) {
                        // Bypass ServiceCompat 1.15.0 Api34Impl mask (0x40000FFF), which strips MEDIA_PROCESSING (0x2000).
                        startForeground(
                            NOTIFICATION_ID,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                        )
                    } else {
                        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, 0)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "startForeground failed", e)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Foreground service timeout reached; cancelling export cleanly")
        cancelCallback.get()?.invoke()
        stopForegroundCompat()
        stopSelf()
    }

    override fun onDestroy() {
        if (activeInstance === this) {
            activeInstance = null
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notifyProgress(current: Int, total: Int) {
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        try {
            mgr.notify(NOTIFICATION_ID, buildProgressNotification(current, total))
        } catch (_: SecurityException) {
        }
    }

    private fun buildProgressNotification(current: Int, total: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = Intent(this, TimelapseExportService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPending = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val indeterminate = total <= 0
        val text = if (indeterminate) {
            "Preparing $currentTitle…"
        } else {
            "Exporting $currentTitle ($current/$total)"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Exporting timelapse")
            .setContentText(text)
            .setProgress(total.coerceAtLeast(1), current.coerceIn(0, total.coerceAtLeast(1)), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPending)
            .build()
    }

    private fun stopForegroundCompat() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }
}
