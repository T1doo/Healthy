package com.familyhealth.app.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.familyhealth.app.MainActivity
import com.familyhealth.app.R
import com.familyhealth.app.container
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.Remind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** What a reminder says and how loudly. */
data class Alert(
    val key: String,
    val title: String,
    val text: String,
    val color: Int,
    val ring: Boolean,
    val ringtone: String?,
    val doneLabel: String?,
)

/**
 * Local reminders for check-in items, water, events and to-dos. They run entirely on the
 * phone, so they work offline and without Google services.
 *
 * Keys: `h:<habitId>:<slot>`, `e:<entryId>`, `water`, `test`, and `z:<key>` for a snooze.
 */
object Reminders {
    private const val CHANNEL_ID = "reminders"
    const val EXTRA_KEY = "key"
    const val EXTRA_ACTION = "action"
    const val ACTION_DONE = "done"
    const val ACTION_SNOOZE = "snooze"
    const val ACTION_STOP = "stop"
    private const val PREFS = "reminders"
    private const val SNOOZE_MINUTES = 10L

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "打卡提醒", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "到点通知提醒"
            enableVibration(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    fun canFullScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }

    /** One re-plan at a time: two running together could each cancel only half of the old alarms. */
    private val planLock = kotlinx.coroutines.sync.Mutex()

    /** Cancels every reminder made last time and plans them again from the current items. */
    suspend fun rescheduleAll(context: Context) = planLock.withLock { replan(context) }

    private suspend fun replan(context: Context) {
        val c = context.container
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getStringSet("keys", emptySet()).orEmpty().forEach { cancel(context, it) }
        val now = LocalDateTime.now()
        val planned = mutableSetOf<String>()

        val settings = c.settings.current()
        if (!settings.remindersOn) {
            // The master switch is off: nothing is planned until it is turned back on.
            prefs.edit().putStringSet("keys", emptySet()).apply()
            return
        }

        c.plan.habitList().filter { it.enabled && it.remind != Remind.OFF }.forEach { h ->
            if (h.usesInterval) {
                val at = nextSlot(h, now, settings) ?: return@forEach
                val key = intervalKey(h)
                scheduleAt(context, key, at, h.remind == Remind.RING); planned += key
            } else {
                h.timeList.forEachIndexed { slot, time ->
                    val at = nextFor(h, time, now) ?: return@forEachIndexed
                    val key = "h:${h.id}:$slot"
                    scheduleAt(context, key, at, h.remind == Remind.RING); planned += key
                }
            }
        }
        c.plan.upcomingReminders(now.toLocalDate()).take(200).forEach { e ->
            val at = entryTime(e) ?: return@forEach
            if (at.isAfter(now)) {
                val key = "e:${e.id}"
                scheduleAt(context, key, at, e.remind == Remind.RING); planned += key
            }
        }
        Briefing.nextRuns(context, now).forEach { (key, at) -> scheduleAt(context, key, at); planned += key }
        Care.nextRuns(context, now).forEach { (key, at) -> scheduleAt(context, key, at); planned += key }
        prefs.edit().putStringSet("keys", planned).apply()
    }

    fun entryTime(e: Entry): LocalDateTime? {
        val d = e.localDate ?: return null
        val t = e.time ?: return null
        return d.atTime(t).minusMinutes(e.lead.toLong())
    }

    /** Next time [time] falls on a day the item is due, within a week. */
    fun nextFor(h: Habit, time: LocalTime, now: LocalDateTime): LocalDateTime? {
        for (i in 0..7) {
            val d = now.toLocalDate().plusDays(i.toLong())
            val at = d.atTime(time)
            if (at.isAfter(now) && h.dueOn(d)) return at
        }
        return null
    }

    /** Key of an every-N-minutes reminder; water keeps its old key. */
    fun intervalKey(h: Habit) = if (h.isWater) Habits.WATER else "h:${h.id}:i"

    /** Next every-N-minutes time on a due day, skipping quiet hours unless the item rings. */
    fun nextSlot(h: Habit, now: LocalDateTime, settings: com.familyhealth.app.data.Settings): LocalDateTime? {
        val ring = h.remind == Remind.RING
        for (i in 0..7) {
            val d = now.toLocalDate().plusDays(i.toLong())
            if (!h.dueOn(d)) continue
            val t = h.reminderTimes.firstOrNull { t ->
                d.atTime(t).isAfter(now) && (ring || !settings.isQuiet(t.hour * 60 + t.minute))
            }
            if (t != null) return d.atTime(t)
        }
        return null
    }

    /** Fires a sample reminder in five seconds, so the family can check it works. */
    fun scheduleTest(context: Context, ring: Boolean = false) {
        scheduleAt(context, if (ring) "test:ring" else "test", LocalDateTime.now().plusSeconds(5), alarm = ring)
    }

    private fun pendingFor(context: Context, key: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_KEY, key)
        return PendingIntent.getBroadcast(
            context, key.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancel(context: Context, key: String) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingFor(context, key))
    }

    /**
     * Plans one reminder. Ring-mode ones go in as alarm clocks, which phones keep exactly on
     * time even in deep battery saving, and which let the ringing service start in the background.
     */
    fun scheduleAt(context: Context, key: String, at: LocalDateTime, alarm: Boolean = false) {
        val am = context.getSystemService(AlarmManager::class.java)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = pendingFor(context, key)
        try {
            if (alarm && canScheduleExact(context)) {
                val show = PendingIntent.getActivity(
                    context, 1, Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(millis, show), pi)
            } else if (canScheduleExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    fun snooze(context: Context, key: String) {
        val base = key.removePrefix("z:")
        scheduleAt(context, "z:$base", LocalDateTime.now().plusMinutes(SNOOZE_MINUTES), alarm = true)
    }

    /** Works out what a key's reminder should say, or null if nothing is due any more. */
    suspend fun alertFor(context: Context, key: String): Alert? {
        val c = context.container
        val today = LocalDate.now()
        val base = key.removePrefix("z:")
        val settings = c.settings.current()
        val nowMin = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
        if (!base.startsWith("test") && !settings.remindersOn) return null
        return when {
            base.startsWith("test") -> Alert(
                base, "提醒测试成功", if (base == "test:ring") "响铃提醒能正常工作" else "提醒能准时到，放心使用",
                0xFF111111.toInt(), ring = base == "test:ring", ringtone = null, doneLabel = null,
            )
            base == Habits.WATER -> {
                val s = c.settings.current()
                val water = c.plan.habit(Habits.WATER)
                if (water?.enabled != true || water.remind == Remind.OFF || c.repository.waterMl(today) >= s.waterGoalMl) null
                else if (water.remind != Remind.RING && settings.isQuiet(nowMin)) null
                else Alert(base, "该喝水啦", "喝一杯水，点“喝了一杯”就能记上", Category.Water.color.toArgb(), water.remind == Remind.RING, water.ringtone, "喝了一杯")
            }
            base.startsWith("h:") -> {
                val id = base.split(":").getOrNull(1) ?: return null
                val h = c.plan.habit(id) ?: return null
                if (!h.enabled || h.remind == Remind.OFF || !h.dueOn(today) || c.repository.countOn(today, h.id) >= h.target) return null
                if (h.remind != Remind.RING && settings.isQuiet(nowMin)) return null
                val count = c.repository.countOn(today, h.id)
                Alert(
                    base,
                    title = Habits.reminderTitle(h),
                    text = if (h.target > 1) "今天已完成 $count / ${h.target} 次" else h.prompt.ifEmpty { "点“已完成”就能打卡" },
                    color = h.category.color.toArgb(),
                    ring = h.remind == Remind.RING,
                    ringtone = h.ringtone,
                    doneLabel = if (h.detail in com.familyhealth.app.data.Detail.asks) null else "已完成",
                )
            }
            base.startsWith("e:") -> {
                val e = c.plan.entry(base.removePrefix("e:").toLongOrNull() ?: return null) ?: return null
                if (e.done) return null
                val kind = if (e.kind == Entry.TODO) "待办" else "日程"
                val whenText = e.time?.let { "%d:%02d".format(it.hour, it.minute) }.orEmpty()
                Alert(
                    base, e.title, listOf(kind, whenText, e.body).filter { it.isNotBlank() }.joinToString(" · "),
                    (if (e.kind == Entry.TODO) Category.Meal else Category.Water).color.toArgb(),
                    e.remind == Remind.RING, null, if (e.kind == Entry.TODO) "完成" else "知道了",
                )
            }
            else -> null
        }
    }

    fun show(context: Context, alert: Alert) {
        // Ringing plays its own sound, so it still rings when notifications are switched off.
        if (alert.ring) { RingService.start(context, alert); return }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val id = alert.key.hashCode()
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(alert.color)
            .setContentTitle(alert.title)
            .setContentText(alert.text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
        alert.doneLabel?.let { builder.addAction(0, it, actionIntent(context, alert.key, ACTION_DONE)) }
        // Busy right now (lying down, hands full): bring it back a little later.
        if (!alert.key.startsWith("test")) builder.addAction(0, "${SNOOZE_MINUTES}分钟后提醒", actionIntent(context, alert.key, ACTION_SNOOZE))
        NotificationManagerCompat.from(context).notify(id, builder.build())
    }

    fun actionIntent(context: Context, key: String, action: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, (key + action).hashCode(),
            Intent(context, CheckInActionReceiver::class.java).putExtra(EXTRA_KEY, key).putExtra(EXTRA_ACTION, action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun dismiss(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel(key.removePrefix("z:").hashCode())
    }

    /** Clears any reminder showing for a check-in item, whichever slot raised it. */
    fun dismissHabit(context: Context, habitId: String) {
        if (habitId == Habits.WATER) { dismiss(context, Habits.WATER); return }
        for (slot in 0 until 12) dismiss(context, "h:$habitId:$slot")
        dismiss(context, "h:$habitId:i")
    }

    /** The buttons on a reminder and on the ringing screen all end up here. */
    suspend fun handle(context: Context, key: String, action: String) {
        val c = context.container
        val today = LocalDate.now()
        val base = key.removePrefix("z:")
        RingService.stop(context)
        when (action) {
            ACTION_DONE -> when {
                base == Habits.WATER -> c.repository.addWater(today, c.settings.current().cupMl)
                base.startsWith("h:") -> {
                    val h = c.plan.habit(base.split(":")[1])
                    if (h != null) {
                        if (h.target > 1) c.repository.addOne(today, h.id) else c.repository.checkIn(today, h.id)
                    }
                }
                base.startsWith("e:") -> {
                    val e = c.plan.entry(base.removePrefix("e:").toLongOrNull() ?: -1)
                    if (e?.kind == Entry.TODO) c.plan.setDone(e.id, true)
                }
            }
            ACTION_SNOOZE -> snooze(context, base)
        }
        dismiss(context, base)
    }
}

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + com.familyhealth.app.backgroundErrors)

/** Runs [block] off the main thread while keeping the receiver alive. */
private fun BroadcastReceiver.runAsync(block: suspend () -> Unit) {
    val pending = goAsync()
    receiverScope.launch {
        try {
            block()
        } finally {
            pending.finish()
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(Reminders.EXTRA_KEY) ?: return
        runAsync {
            if (key.startsWith(Care.KEY_PREFIX)) {
                Care.Slot.entries.firstOrNull { Care.KEY_PREFIX + it.name == key }?.let { Care.run(context, it) }
                Care.nextRuns(context, LocalDateTime.now().plusMinutes(1)).firstOrNull { it.first == key }
                    ?.let { (k, at) -> Reminders.scheduleAt(context, k, at) }
                return@runAsync
            }
            if (key.startsWith("brief:")) {
                Briefing.show(context, key)
                Briefing.nextRuns(context, LocalDateTime.now().plusMinutes(1)).firstOrNull { it.first == key }
                    ?.let { (k, at) -> Reminders.scheduleAt(context, k, at) }
                return@runAsync
            }
            Reminders.alertFor(context, key)?.let { Reminders.show(context, it) }
            // Repeating reminders plan their next time straight away.
            val now = LocalDateTime.now().plusMinutes(1)
            val base = key.removePrefix("z:")
            if (key.startsWith("z:")) return@runAsync
            when {
                base == Habits.WATER || (base.startsWith("h:") && base.endsWith(":i")) -> {
                    val id = if (base == Habits.WATER) Habits.WATER else base.split(":")[1]
                    val h = context.container.plan.habit(id) ?: return@runAsync
                    if (!h.enabled || h.remind == Remind.OFF || !h.usesInterval) return@runAsync
                    Reminders.nextSlot(h, now, context.container.settings.current())
                        ?.let { Reminders.scheduleAt(context, base, it, h.remind == Remind.RING) }
                }
                base.startsWith("h:") -> {
                    val parts = base.split(":")
                    val h = context.container.plan.habit(parts[1]) ?: return@runAsync
                    val time = h.timeList.getOrNull(parts[2].toIntOrNull() ?: -1) ?: return@runAsync
                    Reminders.nextFor(h, time, now)?.let { Reminders.scheduleAt(context, base, it, h.remind == Remind.RING) }
                }
            }
        }
    }
}

/** Handles the buttons on a reminder: done, snooze, stop. */
class CheckInActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(Reminders.EXTRA_KEY) ?: return
        val action = intent.getStringExtra(Reminders.EXTRA_ACTION) ?: Reminders.ACTION_DONE
        runAsync { Reminders.handle(context, key, action) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Rejoin the family right after a reboot or app update, before the user opens 豚豚.
        com.familyhealth.app.push.FamilyLink.sync(context)
        runAsync { Reminders.rescheduleAll(context) }
    }
}
