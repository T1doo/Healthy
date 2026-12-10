package com.familyhealth.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.familyhealth.app.MainActivity
import com.familyhealth.app.R
import com.familyhealth.app.cloud.FamilyState
import com.familyhealth.app.container
import com.familyhealth.app.reminder.PhoneBrand
import com.familyhealth.app.reminder.openAppSettings

/**
 * Keeps 豚豚 connected to the family while the phone is in a pocket, like WeChat does.
 *
 * Phones sold in mainland China have no working Google push, and Xiaomi / OPPO push only serves
 * apps listed in their stores by a company account. So instead the app keeps one small foreground
 * service (type remoteMessaging) alive while the user is in a family. The service itself does no
 * work: it only keeps the process around, so [com.familyhealth.app.ui.family.ChatWatch] and
 * [com.familyhealth.app.ui.family.CheerWatch] keep their live socket and can notify at once.
 * The system restarts it after a kill (START_STICKY) and [com.familyhealth.app.reminder.BootReceiver]
 * starts it after a reboot.
 */
object FamilyLink {
    private const val PREFS = "family-link"
    const val CHANNEL = "family-link"
    const val NOTIFY_ID = 4141

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The user's switch in 权限检查; on by default. */
    fun enabled(c: Context) = prefs(c).getBoolean("on", true)
    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("on", on).apply()
        sync(c)
    }

    /** Whether the one-time "息屏也能收到家人消息" card in the family tab was handled. */
    fun introDone(c: Context) = prefs(c).getBoolean("intro", false)
    fun markIntroDone(c: Context) = prefs(c).edit().putBoolean("intro", true).apply()

    /** Whether the phone already lets 豚豚 run without battery limits (Xiaomi 省电策略「无限制」 sets this too). */
    fun unrestricted(c: Context): Boolean =
        c.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(c.packageName) == true

    /** Starts or stops the service to match the switch and whether the user is in a family. */
    fun sync(c: Context) {
        val app = c.applicationContext
        // Right after a reboot the family isn't loaded yet; go by what we knew last time.
        val inFamily = when (app.container.cloud.family.value) {
            is FamilyState.In -> true.also { prefs(app).edit().putBoolean("in_family", true).apply() }
            FamilyState.None -> false.also { prefs(app).edit().putBoolean("in_family", false).apply() }
            // Signed out also reads as Unknown: stop then.
            FamilyState.Unknown -> app.container.cloud.session.value != null && prefs(app).getBoolean("in_family", false)
        }
        val intent = Intent(app, FamilyLinkService::class.java)
        if (enabled(app) && inFamily) {
            // Android 12+ refuses to start a foreground service from the background; the next app open or reboot retries.
            runCatching { ContextCompat.startForegroundService(app, intent) }
            scheduleWatchdog(app)
        } else {
            app.stopService(intent)
            cancelWatchdog(app)
        }
    }

    /** Asks the chat and cheer watchers to look for anything new right now (a safety net if the socket died). */
    val pokes = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private const val WATCHDOG_MIN = 15L

    private fun watchdogIntent(c: Context) = PendingIntent.getBroadcast(
        c, NOTIFY_ID, Intent(c, FamilyLinkWatchdog::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /**
     * Every 15 minutes, even in deep sleep: restarts the service if the phone stopped it (an exact alarm
     * may start a foreground service from the background) and checks for missed messages.
     */
    fun scheduleWatchdog(c: Context) {
        val am = c.getSystemService(android.app.AlarmManager::class.java) ?: return
        val at = System.currentTimeMillis() + WATCHDOG_MIN * 60_000
        runCatching {
            if (com.familyhealth.app.reminder.Reminders.canScheduleExact(c)) {
                am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, watchdogIntent(c))
            } else {
                am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, watchdogIntent(c))
            }
        }
    }

    private fun cancelWatchdog(c: Context) {
        c.getSystemService(android.app.AlarmManager::class.java)?.cancel(watchdogIntent(c))
    }

    fun createChannel(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "保持接收家人消息", NotificationManager.IMPORTANCE_MIN).apply {
                description = "让豚豚在后台和息屏时也能马上收到家人的消息。可以把这条通知折叠或隐藏，不影响收消息。"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            },
        )
    }

    /** Opens the screen where this phone brand lets the user turn on 自启动 / 后台运行, falling back to app info. */
    fun openAutostart(c: Context) {
        val tries = when (PhoneBrand.current()) {
            PhoneBrand.Xiaomi -> listOf(
                Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")),
            )
            PhoneBrand.Oppo -> listOf(
                Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity")),
                Intent().setComponent(ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity")),
                Intent().setComponent(ComponentName("com.oplus.safecenter", "com.oplus.safecenter.startupapp.view.StartupAppListActivity")),
            )
            PhoneBrand.Vivo -> listOf(
                Intent().setComponent(ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity")),
            )
            PhoneBrand.Huawei -> listOf(
                Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity")),
            )
            else -> emptyList()
        }
        if (!launchFirst(c, tries)) openAppSettings(c)
    }

    /** Opens the battery screen for 豚豚 (Xiaomi 省电策略, others the app's battery page), falling back to app info. */
    fun openBattery(c: Context) {
        val pkg = c.packageName
        val tries = buildList {
            if (PhoneBrand.current() == PhoneBrand.Xiaomi) add(
                Intent("miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY")
                    .putExtra("package_name", pkg).putExtra("package_label", "豚豚"),
            )
            // The list of apps under 电池优化; no extra permission needed to open it.
            add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
        if (PhoneBrand.current() == PhoneBrand.Oppo || !launchFirst(c, tries)) {
            // ColorOS keeps 耗电管理 on the app info page.
            openAppSettings(c)
        }
    }

    private fun launchFirst(c: Context, intents: List<Intent>): Boolean = intents.any { i ->
        runCatching { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
    }

    internal fun buildNotification(c: Context) = NotificationCompat.Builder(c, CHANNEL)
        .setSmallIcon(R.drawable.ic_notification)
        .setColor(0xFF5DBB63.toInt())
        .setContentTitle("豚豚在帮你接收家人消息")
        .setContentText("家人发消息、打卡、给你加油，都会马上告诉你")
        .setOngoing(true)
        .setShowWhen(false)
        .setSilent(true)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setCategory(NotificationCompat.CATEGORY_SERVICE)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        .setContentIntent(
            PendingIntent.getActivity(
                c, NOTIFY_ID,
                Intent(c, MainActivity::class.java).putExtra(com.familyhealth.app.reminder.Briefing.EXTRA_OPEN, "settings/permissions")
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
        .build()
}

/** The 15-minute safety net from [FamilyLink.scheduleWatchdog]. */
class FamilyLinkWatchdog : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        FamilyLink.sync(context)
        FamilyLink.pokes.tryEmit(Unit)
        // Give the watchers a moment to fetch and notify before the phone sleeps again.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ pending.finish() }, 8_000)
    }
}

class FamilyLinkService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Keeps the CPU from sleeping while the service runs. Without it, with the screen off the socket's
     * 25-second heartbeat stops firing, the server drops the connection after a minute and messages wait
     * until something else wakes the phone. The CPU is idle almost all the time, so the cost is small.
     */
    private var wake: PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        wake = getSystemService(PowerManager::class.java)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tuntun:family-link")
            ?.apply { setReferenceCounted(false); acquire() }
    }

    override fun onDestroy() {
        wake?.takeIf { it.isHeld }?.release()
        wake = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        FamilyLink.createChannel(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0
        val started = runCatching {
            ServiceCompat.startForeground(this, FamilyLink.NOTIFY_ID, FamilyLink.buildNotification(this), type)
        }.isSuccess
        if (!started) { stopSelf(); return START_NOT_STICKY }
        // Restarted by the system after a kill: stop again if the user left the family or turned it off meanwhile.
        if (!FamilyLink.enabled(this)) { stopSelf(); return START_NOT_STICKY }
        return START_STICKY
    }
}
