package com.familyhealth.app.reminder

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.familyhealth.app.R

/**
 * Rings a ring-mode reminder like an alarm clock.
 *
 * The sound is played here on the alarm stream instead of through the notification channel,
 * because some phones (OPPO/ColorOS among them) mute a new app's channel sounds and skip
 * full-screen intents. Playing it ourselves rings whatever the notification settings are.
 */
class RingService : Service() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private var current: Alert? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        val alert = intent?.let(::alertFrom) ?: run { stopSelf(); return START_NOT_STICKY }
        current = alert

        val n = notification(alert)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, n)
            }
        } catch (e: Exception) {
            // Not allowed to run in the foreground right now: fall back to a loud notification.
            Reminders.show(this, alert.copy(ring = false))
            stopSelf()
            return START_NOT_STICKY
        }

        wakeLock?.release()
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "healthy:ring")
            .apply { acquire(RING_MILLIS + 10_000L) }

        startSound(alert.ringtone)
        startVibration()
        openScreen(alert)

        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            // Nobody answered: stop ringing and leave a plain reminder behind.
            current?.let { Reminders.show(this, it.copy(ring = false)) }
            stopEverything()
        }, RING_MILLIS)
        return START_NOT_STICKY
    }

    /** Opens the ringing page directly; works when the app is open or may draw over other apps. */
    private fun openScreen(alert: Alert) {
        runCatching { startActivity(AlarmActivity.intent(this, alert)) }
    }

    private fun startSound(ringtone: String?) {
        stopSound()
        val candidates = listOfNotNull(
            ringtone?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            Settings.System.DEFAULT_NOTIFICATION_URI,
        )
        for (uri in candidates) {
            val mp = MediaPlayer()
            val ok = runCatching {
                mp.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                mp.setDataSource(this, uri)
                mp.isLooping = true
                mp.prepare()
                mp.start()
            }.isSuccess
            if (ok) { player = mp; return }
            mp.release()
        }
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= 31) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }
        vibrator = v
        val pattern = longArrayOf(0, 700, 500, 700, 1200)
        runCatching {
            v?.vibrate(
                VibrationEffect.createWaveform(pattern, 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
        }
    }

    private fun stopSound() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    private fun stopEverything() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        runCatching { vibrator?.cancel() }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        current = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopSound()
        runCatching { vibrator?.cancel() }
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun notification(alert: Alert): Notification {
        createChannel(this)
        val screen = PendingIntent.getActivity(
            this, alert.key.hashCode(), AlarmActivity.intent(this, alert),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(alert.color)
            .setContentTitle(alert.title)
            .setContentText(alert.text.ifBlank { "正在响铃" })
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
        alert.doneLabel?.let { b.addAction(0, it, Reminders.actionIntent(this, alert.key, Reminders.ACTION_DONE)) }
        b.addAction(0, "稍后 10 分钟", Reminders.actionIntent(this, alert.key, Reminders.ACTION_SNOOZE))
        b.addAction(0, "关闭", Reminders.actionIntent(this, alert.key, Reminders.ACTION_STOP))
        return b.build()
    }

    companion object {
        private const val CHANNEL_ID = "ringing"
        private const val NOTIFICATION_ID = 0x5249
        private const val RING_MILLIS = 3 * 60_000L
        private const val ACTION_STOP = "com.familyhealth.app.STOP_RING"

        fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val ch = NotificationChannel(CHANNEL_ID, "正在响铃", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "响铃提醒响起时显示，铃声由应用自己播放"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(ch)
        }

        fun start(context: Context, alert: Alert) {
            val intent = Intent(context, RingService::class.java)
                .putExtra(Reminders.EXTRA_KEY, alert.key)
                .putExtra("title", alert.title)
                .putExtra("text", alert.text)
                .putExtra("color", alert.color)
                .putExtra("ringtone", alert.ringtone)
                .putExtra("done", alert.doneLabel)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Reminders.show(context, alert.copy(ring = false))
                runCatching { context.startActivity(AlarmActivity.intent(context, alert)) }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, RingService::class.java).setAction(ACTION_STOP))
            }
        }

        private fun alertFrom(i: Intent): Alert? {
            val key = i.getStringExtra(Reminders.EXTRA_KEY) ?: return null
            return Alert(
                key = key,
                title = i.getStringExtra("title").orEmpty(),
                text = i.getStringExtra("text").orEmpty(),
                color = i.getIntExtra("color", 0xFF111111.toInt()),
                ring = true,
                ringtone = i.getStringExtra("ringtone"),
                doneLabel = i.getStringExtra("done"),
            )
        }
    }
}
