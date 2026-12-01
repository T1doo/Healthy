package com.familyhealth.app.reminder

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.familyhealth.app.MainActivity
import com.familyhealth.app.R
import com.familyhealth.app.container
import com.familyhealth.app.ui.assistant.Insights
import java.time.LocalDateTime
import java.time.LocalTime

/** The helper's daily summaries: one in the morning, one in the evening, each with its own time. */
object Briefing {
    private const val PREFS = "assistant"
    const val MORNING = "brief:m"
    const val EVENING = "brief:e"
    const val EXTRA_OPEN = "open"

    data class Config(val morningOn: Boolean, val morning: LocalTime, val eveningOn: Boolean, val evening: LocalTime)

    fun config(context: Context): Config {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Config(
            p.getBoolean("m_on", true), LocalTime.of(0, 0).plusMinutes(p.getInt("m_at", 8 * 60).toLong()),
            p.getBoolean("e_on", true), LocalTime.of(0, 0).plusMinutes(p.getInt("e_at", 21 * 60).toLong()),
        )
    }

    fun save(context: Context, c: Config) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("m_on", c.morningOn).putInt("m_at", c.morning.hour * 60 + c.morning.minute)
            .putBoolean("e_on", c.eveningOn).putInt("e_at", c.evening.hour * 60 + c.evening.minute)
            .apply()
    }

    /** Next run of each enabled summary, keyed for [Reminders.scheduleAt]. */
    fun nextRuns(context: Context, now: LocalDateTime): List<Pair<String, LocalDateTime>> {
        val c = config(context)
        fun next(t: LocalTime): LocalDateTime {
            val at = now.toLocalDate().atTime(t)
            return if (at.isAfter(now)) at else at.plusDays(1)
        }
        return listOfNotNull(
            if (c.morningOn) MORNING to next(c.morning) else null,
            if (c.eveningOn) EVENING to next(c.evening) else null,
        )
    }

    suspend fun show(context: Context, key: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val (title, text) = Insights.load(context.container).briefing(morning = key == MORNING)
        val open = PendingIntent.getActivity(
            context, key.hashCode(),
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN, "assistant")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, "reminders")
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFA855F7.toInt())
            .setContentTitle(title)
            .setLargeIcon(runCatching {
                val src = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.tuntun_bust)
                android.graphics.Bitmap.createScaledBitmap(src, 192, 192, true)
            }.getOrNull())
            .setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "问问豚豚", open)
            .build()
        NotificationManagerCompat.from(context).notify(key.hashCode(), n)
    }
}
