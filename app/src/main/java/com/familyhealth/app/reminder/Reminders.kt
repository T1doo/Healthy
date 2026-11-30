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

    /** One channel per ring sound, since a channel's sound can't change after it is made. */
    private fun ringChannel(context: Context, ringtone: String?): String {
        val nm = context.getSystemService(NotificationManager::class.java)
        val id = "ring_" + (ringtone?.hashCode()?.toUInt()?.toString(16) ?: "default")
        if (nm.getNotificationChannel(id) == null) {
            val sound: Uri = ringtone?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val channel = NotificationChannel(id, "响铃提醒", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "像闹钟一样响铃，直到你处理"
                setSound(
                    sound,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 400, 600, 400, 600)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            nm.createNotificationChannel(channel)
        }
        return id
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    fun canFullScreen(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }

    /** Cancels every reminder made last time and plans them again from the current items. */
    suspend fun rescheduleAll(context: Context) {
        val c = context.container
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getStringSet("keys", emptySet()).orEmpty().forEach { cancel(context, it) }
        val now = LocalDateTime.now()
        val planned = mutableSetOf<String>()

        c.plan.habitList().filter { it.enabled && it.remind != Remind.OFF }.forEach { h ->
            if (h.isWater) {
                scheduleAt(context, Habits.WATER, nextWater(now)); planned += Habits.WATER
            } else {
                h.timeList.forEachIndexed { slot, time ->
                    val at = nextFor(h, time, now) ?: return@forEachIndexed
                    val key = "h:${h.id}:$slot"
                    scheduleAt(context, key, at); planned += key
                }
            }
        }
        c.plan.upcomingReminders(now.toLocalDate()).take(200).forEach { e ->
            val at = entryTime(e) ?: return@forEach
            if (at.isAfter(now)) {
                val key = "e:${e.id}"
                scheduleAt(context, key, at); planned += key
            }
        }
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

    fun nextWater(now: LocalDateTime): LocalDateTime {
        val slot = Habits.waterSlots.firstOrNull { now.toLocalDate().atTime(it).isAfter(now) }
        return if (slot != null) now.toLocalDate().atTime(slot)
        else now.toLocalDate().plusDays(1).atTime(Habits.waterSlots.first())
    }

    /** Fires a sample reminder in five seconds, so the family can check it works. */
    fun scheduleTest(context: Context, ring: Boolean = false) {
        scheduleAt(context, if (ring) "test:ring" else "test", LocalDateTime.now().plusSeconds(5))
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

    fun scheduleAt(context: Context, key: String, at: LocalDateTime) {
        val am = context.getSystemService(AlarmManager::class.java)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = pendingFor(context, key)
        try {
            if (canScheduleExact(context)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    fun snooze(context: Context, key: String) {
        val base = key.removePrefix("z:")
        scheduleAt(context, "z:$base", LocalDateTime.now().plusMinutes(SNOOZE_MINUTES))
    }

    /** Works out what a key's reminder should say, or null if nothing is due any more. */
    suspend fun alertFor(context: Context, key: String): Alert? {
        val c = context.container
        val today = LocalDate.now()
        val base = key.removePrefix("z:")
        return when {
            base.startsWith("test") -> Alert(
                base, "提醒测试成功", if (base == "test:ring") "响铃提醒能正常工作" else "提醒能准时到，放心使用",
                0xFF111111.toInt(), ring = base == "test:ring", ringtone = null, doneLabel = null,
            )
            base == Habits.WATER -> {
                val s = c.settings.current()
                val water = c.plan.habit(Habits.WATER)
                if (water?.enabled != true || c.repository.waterMl(today) >= s.waterGoalMl) null
                else Alert(base, "该喝水啦", "喝一杯水，点“喝了一杯”就能记上", Category.Water.color.toArgb(), water.remind == Remind.RING, water.ringtone, "喝了一杯")
            }
            base.startsWith("h:") -> {
                val id = base.split(":").getOrNull(1) ?: return null
                val h = c.plan.habit(id) ?: return null
                if (!h.enabled || !h.dueOn(today) || c.repository.countOn(today, h.id) >= h.target) return null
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val id = alert.key.hashCode()
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val channel = if (alert.ring) ringChannel(context, alert.ringtone) else CHANNEL_ID
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(alert.color)
            .setContentTitle(alert.title)
            .setContentText(alert.text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)

        alert.doneLabel?.let { builder.addAction(0, it, actionIntent(context, alert.key, ACTION_DONE)) }
        if (alert.ring) {
            val ringScreen = PendingIntent.getActivity(
                context, id,
                AlarmActivity.intent(context, alert),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setFullScreenIntent(ringScreen, true)
                .setContentIntent(ringScreen)
                .setOngoing(true)
                .setTimeoutAfter(3 * 60_000L)
                .addAction(0, "稍后 10 分钟", actionIntent(context, alert.key, ACTION_SNOOZE))
                .addAction(0, "关闭", actionIntent(context, alert.key, ACTION_STOP))
        } else {
            builder.setCategory(NotificationCompat.CATEGORY_REMINDER)
        }
        val n = builder.build()
        // Ring mode repeats its sound until someone answers it.
        if (alert.ring) n.flags = n.flags or Notification.FLAG_INSISTENT
        NotificationManagerCompat.from(context).notify(id, n)
    }

    private fun actionIntent(context: Context, key: String, action: String): PendingIntent =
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
    }

    /** The buttons on a reminder and on the ringing screen all end up here. */
    suspend fun handle(context: Context, key: String, action: String) {
        val c = context.container
        val today = LocalDate.now()
        val base = key.removePrefix("z:")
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

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
            Reminders.alertFor(context, key)?.let { Reminders.show(context, it) }
            // Repeating reminders plan their next time straight away.
            val now = LocalDateTime.now().plusMinutes(1)
            val base = key.removePrefix("z:")
            if (key.startsWith("z:")) return@runAsync
            when {
                base == Habits.WATER -> Reminders.scheduleAt(context, base, Reminders.nextWater(now))
                base.startsWith("h:") -> {
                    val parts = base.split(":")
                    val h = context.container.plan.habit(parts[1]) ?: return@runAsync
                    val time = h.timeList.getOrNull(parts[2].toIntOrNull() ?: -1) ?: return@runAsync
                    Reminders.nextFor(h, time, now)?.let { Reminders.scheduleAt(context, base, it) }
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
        runAsync { Reminders.rescheduleAll(context) }
    }
}
