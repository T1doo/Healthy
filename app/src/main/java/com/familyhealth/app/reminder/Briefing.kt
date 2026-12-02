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
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * 豚豚's scheduled summaries: a morning plan, an evening review and a Sunday weekly report.
 * Signed in, 豚豚's AI writes them from the person's records and memory; otherwise, or when the
 * AI is slow or unreachable, a short summary is built on the phone. Each one also lands in the
 * chat with 豚豚, so it can be read again and asked about.
 */
object Briefing {
    private const val PREFS = "assistant"
    const val MORNING = "brief:m"
    const val EVENING = "brief:e"
    const val WEEKLY = "brief:w"
    const val EXTRA_OPEN = "open"

    data class Config(
        val morningOn: Boolean, val morning: LocalTime,
        val eveningOn: Boolean, val evening: LocalTime,
        val weeklyOn: Boolean = true, val weekly: LocalTime = LocalTime.of(20, 0),
    )

    private fun at(p: android.content.SharedPreferences, key: String, def: Int) =
        LocalTime.of(0, 0).plusMinutes(p.getInt(key, def).toLong())

    fun config(context: Context): Config {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Config(
            p.getBoolean("m_on", true), at(p, "m_at", 8 * 60),
            p.getBoolean("e_on", true), at(p, "e_at", 21 * 60),
            p.getBoolean("w_on", true), at(p, "w_at", 20 * 60),
        )
    }

    fun save(context: Context, c: Config) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("m_on", c.morningOn).putInt("m_at", c.morning.hour * 60 + c.morning.minute)
            .putBoolean("e_on", c.eveningOn).putInt("e_at", c.evening.hour * 60 + c.evening.minute)
            .putBoolean("w_on", c.weeklyOn).putInt("w_at", c.weekly.hour * 60 + c.weekly.minute)
            .apply()
    }

    /** Next run of each enabled summary, keyed for [Reminders.scheduleAt]. */
    fun nextRuns(context: Context, now: LocalDateTime): List<Pair<String, LocalDateTime>> {
        val c = config(context)
        fun next(t: LocalTime): LocalDateTime {
            val at = now.toLocalDate().atTime(t)
            return if (at.isAfter(now)) at else at.plusDays(1)
        }
        fun nextSunday(t: LocalTime): LocalDateTime {
            var at = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY)).atTime(t)
            if (!at.isAfter(now)) at = at.plusWeeks(1)
            return at
        }
        return listOfNotNull(
            if (c.morningOn) MORNING to next(c.morning) else null,
            if (c.eveningOn) EVENING to next(c.evening) else null,
            if (c.weeklyOn) WEEKLY to nextSunday(c.weekly) else null,
        )
    }

    /** Writes the summary for [key]: 豚豚's AI when it answers in time, else the phone's own summary. */
    suspend fun write(c: com.familyhealth.app.AppContainer, key: String): Pair<String, String> {
        val insights = Insights.load(c)
        val mode = when (key) { MORNING -> "morning"; WEEKLY -> "weekly"; else -> "evening" }
        if (c.cloud.session.value != null) {
            val ai = kotlinx.coroutines.withTimeoutOrNull(9_000) {
                runCatching {
                    c.cloud.assistant(
                        org.json.JSONObject().put("mode", mode).put("context", insights.context())
                            .put("profile", com.familyhealth.app.ai.Memories.forPrompt(c)),
                    ).optString("reply")
                }.getOrNull()
            }?.let { com.familyhealth.app.ai.Reply.visible(it).trim() }
            if (!ai.isNullOrBlank()) {
                val lines = ai.lines().map { it.trim() }.filter { it.isNotEmpty() }
                if (key == WEEKLY) return "本周健康周报" to lines.joinToString("\n")
                if (lines.size >= 2) return lines.first().trim('#', '*', ' ') to lines.drop(1).joinToString("\n")
            }
        }
        if (key == WEEKLY) return "本周健康周报" to insights.answer(Insights.Topic.Week)
        return insights.briefing(morning = key == MORNING)
    }

    suspend fun show(context: Context, key: String) {
        val c = context.container
        val (title, text) = write(c, key)
        // Keep it in the chat with 豚豚 too, so it can be read again and asked about.
        c.db.sync().putMessage(com.familyhealth.app.data.AssistantMessage(role = "assistant", content = "$title\n$text"))
        if (key == WEEKLY) c.scope.launch { com.familyhealth.app.ai.Memories.weekly(c, insights = Insights.load(c)) }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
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
