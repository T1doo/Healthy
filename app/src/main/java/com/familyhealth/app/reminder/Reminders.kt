package com.familyhealth.app.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.familyhealth.app.MainActivity
import com.familyhealth.app.R
import com.familyhealth.app.container
import com.familyhealth.app.data.Habits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Local reminders. They run entirely on the phone (no network, no push
 * service), so they work offline and on phones without Google services.
 */
object Reminders {
    private const val CHANNEL_ID = "reminders"
    const val EXTRA_ITEM = "item"
    private const val TEST_ITEM = "test"

    private val titles = mapOf(
        "wake" to "早上好，该起床啦",
        "wash" to "该洗漱啦",
        "breakfast" to "该吃早饭啦",
        "med" to "该吃药啦",
        "weight" to "该称体重啦",
        Habits.GUT to "今天肠道通畅吗",
        "sun" to "出去晒晒太阳吧",
        "lunch" to "该吃午饭啦",
        "fruit" to "今天吃水果蔬菜了吗",
        "dinner" to "该吃晚饭啦",
        "mood" to "今天心情怎么样",
        "sleep" to "该准备睡觉啦",
        Habits.WATER to "该喝水啦",
        TEST_ITEM to "提醒测试成功",
    )

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "打卡提醒", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "起床、吃饭、喝水等到点提醒"
            enableVibration(true)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canScheduleExact(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    /** Cancels and re-creates every reminder from the current settings. */
    suspend fun rescheduleAll(context: Context) {
        val settings = context.container.settings.current()
        val now = LocalDateTime.now()
        Habits.items.forEach { cancel(context, it.id) }
        cancel(context, Habits.WATER)
        settings.activeItems.forEach { item ->
            scheduleAt(context, item.id, nextAt(settings.timeOf(item), now))
        }
        if (settings.waterEnabled) scheduleAt(context, Habits.WATER, nextWater(now))
    }

    /** Fires a sample reminder in five seconds, so the family can check it works. */
    fun scheduleTest(context: Context) {
        scheduleAt(context, TEST_ITEM, LocalDateTime.now().plusSeconds(5))
    }

    internal fun nextAt(time: LocalTime, now: LocalDateTime): LocalDateTime {
        val today = now.toLocalDate().atTime(time)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    internal fun nextWater(now: LocalDateTime): LocalDateTime {
        val slot = Habits.waterSlots.firstOrNull { now.toLocalDate().atTime(it).isAfter(now) }
        return if (slot != null) now.toLocalDate().atTime(slot)
        else now.toLocalDate().plusDays(1).atTime(Habits.waterSlots.first())
    }

    private fun pendingFor(context: Context, itemId: String): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra(EXTRA_ITEM, itemId)
        return PendingIntent.getBroadcast(
            context, itemId.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancel(context: Context, itemId: String) {
        context.getSystemService(AlarmManager::class.java).cancel(pendingFor(context, itemId))
    }

    fun scheduleAt(context: Context, itemId: String, at: LocalDateTime) {
        val am = context.getSystemService(AlarmManager::class.java)
        val millis = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = pendingFor(context, itemId)
        try {
            if (canScheduleExact(context)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
            }
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    fun show(context: Context, itemId: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val item = Habits.item(itemId)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(item?.category?.color?.toArgb() ?: 0xFF111111.toInt())
            .setContentTitle(titles[itemId] ?: "打卡提醒")
            .setContentText(
                when (itemId) {
                    Habits.WATER -> "喝一杯水，点“喝了一杯”就能记上"
                    TEST_ITEM -> "提醒能准时响，放心使用"
                    else -> item?.hint ?: ""
                },
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)

        // Items with a choice (gut, mood) open the app instead of a one-tap action.
        if (itemId != TEST_ITEM && itemId != Habits.GUT && itemId != "mood") {
            val done = PendingIntent.getBroadcast(
                context, itemId.hashCode() + 1,
                Intent(context, CheckInActionReceiver::class.java).putExtra(EXTRA_ITEM, itemId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, if (itemId == Habits.WATER) "喝了一杯" else "已完成", done)
        }
        NotificationManagerCompat.from(context).notify(itemId.hashCode(), builder.build())
    }

    fun dismiss(context: Context, itemId: String) {
        NotificationManagerCompat.from(context).cancel(itemId.hashCode())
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
        val itemId = intent.getStringExtra(Reminders.EXTRA_ITEM) ?: return
        runAsync {
            val c = context.container
            val settings = c.settings.current()
            val today = LocalDate.now()
            val now = LocalDateTime.now()
            when {
                itemId == "test" -> Reminders.show(context, itemId)
                itemId == Habits.WATER -> {
                    if (!settings.waterEnabled) return@runAsync
                    if (c.repository.waterMl(today) < settings.waterGoalMl) Reminders.show(context, itemId)
                    Reminders.scheduleAt(context, itemId, Reminders.nextWater(now))
                }
                else -> {
                    val item = settings.activeItems.firstOrNull { it.id == itemId } ?: return@runAsync
                    if (!c.repository.isDone(today, itemId)) Reminders.show(context, itemId)
                    Reminders.scheduleAt(context, itemId, Reminders.nextAt(settings.timeOf(item), now.plusMinutes(1)))
                }
            }
        }
    }
}

/** Handles the "已完成" / "喝了一杯" button on a reminder. */
class CheckInActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.getStringExtra(Reminders.EXTRA_ITEM) ?: return
        runAsync {
            val c = context.container
            val today = LocalDate.now()
            if (itemId == Habits.WATER) {
                c.repository.addWater(today, c.settings.current().cupMl)
            } else {
                c.repository.checkIn(today, itemId)
            }
            Reminders.dismiss(context, itemId)
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        runAsync { Reminders.rescheduleAll(context) }
    }
}
