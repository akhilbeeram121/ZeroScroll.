package com.akhil.instalight.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.akhil.instalight.MainActivity
import com.akhil.instalight.R
import com.akhil.instalight.SocialLiteApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Battery-optimized foreground timer service while Restricted Mode is locked.
 * Uses Android's native Notification Chronometer countdown so SystemUI animates
 * the remaining time at zero CPU/wake cost, waking only every 30s (or at exact expiry).
 */
class StrictFocusForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "sociallite_restricted_timer"
        private const val CHANNEL_COMPLETE_ID = "sociallite_timer_complete"
        private const val NOTIFICATION_ID = 1001
        private const val COMPLETE_NOTIFICATION_ID = 1002
        private const val MAX_CHECK_INTERVAL_MS = 30_000L
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initialNotification = buildActiveNotification(endWallMs = null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                initialNotification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, initialNotification)
        }

        if (timerJob == null || timerJob?.isActive != true) {
            startCountdownLoop()
        }
        return START_STICKY
    }

    private fun startCountdownLoop() {
        val app = application as SocialLiteApplication
        val repo = app.preferencesRepository
        val notificationManager = getSystemService(NotificationManager::class.java)
        var lastPostedEndWallMs = 0L

        timerJob = serviceScope.launch {
            while (isActive) {
                val config = repo.getConfigSnapshot()
                val nowWall = System.currentTimeMillis()
                val nowElapsed = SystemClock.elapsedRealtime()
                val remaining = config.remainingMs(nowWall, nowElapsed)

                if (!config.isRestrictedLocked || remaining <= 0L) {
                    val unlocked = repo.completeRestrictedModeIfExpired(nowWall, nowElapsed)
                    if (unlocked) {
                        showCompletionNotification(notificationManager)
                    }
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    break
                }

                val targetEndWallMs = nowWall + remaining
                // Only push a notification update when initial or drifted > 5s (SystemUI ticks chronometer natively)
                if (kotlin.math.abs(targetEndWallMs - lastPostedEndWallMs) > 5_000L) {
                    lastPostedEndWallMs = targetEndWallMs
                    notificationManager.notify(
                        NOTIFICATION_ID,
                        buildActiveNotification(endWallMs = targetEndWallMs)
                    )
                }

                repo.updateHeartbeatElapsed(nowElapsed)
                delay(remaining.coerceIn(1_000L, MAX_CHECK_INTERVAL_MS))
            }
        }
    }

    private fun buildActiveNotification(endWallMs: Long?): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("ZeroScroll. Restricted Mode")
            .setContentText("YouTube Shorts & Instagram Reels locked")
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)

        if (endWallMs != null) {
            builder
                .setWhen(endWallMs)
                .setShowWhen(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }

        return builder.build()
    }

    private fun showCompletionNotification(notificationManager: NotificationManager) {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_COMPLETE_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Restricted Mode Completed")
            .setContentText("Your focus timer finished. Features are back to normal.")
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        notificationManager.notify(COMPLETE_NOTIFICATION_ID, notification)
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val activeChannel = NotificationChannel(
                CHANNEL_ID,
                "Restricted Mode Timer",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows remaining lock time while Restricted Mode is active."
                setShowBadge(false)
            }
            val completeChannel = NotificationChannel(
                CHANNEL_COMPLETE_ID,
                "Timer Completion Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies when your Restricted Mode timer completes."
            }
            manager.createNotificationChannel(activeChannel)
            manager.createNotificationChannel(completeChannel)
        }
    }

    override fun onDestroy() {
        timerJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }
}
