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
import com.familyhealth.app.AppContainer
import com.familyhealth.app.MainActivity
import com.familyhealth.app.R
import com.familyhealth.app.container
import com.familyhealth.app.data.AssistantMessage
import com.familyhealth.app.data.Habits
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * 主动关心: a few times a day the phone looks at the person's own records, and only when something is
 * off (too little water by mid-afternoon, a very late night, lunch not eaten, low mood two days in a row)
 * 豚豚 says one gentle sentence. At most [MAX_PER_DAY] a day, never in quiet hours, never the same thing
 * two days running, and one switch turns it all off. The words come from 豚豚's AI when it answers in
 * time, else from the phone.
 */
object Care {
    private const val PREFS = "care"
    const val KEY_PREFIX = "care:"
    private const val MAX_PER_DAY = 2

    /** When the phone takes a look, and what it looks for then. */
    enum class Slot(val at: LocalTime) {
        Morning(LocalTime.of(9, 30)),
        Lunch(LocalTime.of(13, 30)),
        Water(LocalTime.of(15, 30)),
        Evening(LocalTime.of(20, 30)),
    }

    data class Reason(val kind: String, val why: String, val title: String, val text: String)

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isOn(c: Context) = prefs(c).getBoolean("on", true)
    fun setOn(c: Context, on: Boolean) = prefs(c).edit().putBoolean("on", on).apply()

    fun nextRuns(context: Context, now: LocalDateTime): List<Pair<String, LocalDateTime>> {
        if (!isOn(context)) return emptyList()
        return Slot.entries.map { s ->
            val at = now.toLocalDate().atTime(s.at)
            KEY_PREFIX + s.name to if (at.isAfter(now)) at else at.plusDays(1)
        }
    }

    /** What, if anything, is worth a word at [slot]. Pure reading of the records; sends nothing. */
    suspend fun check(c: AppContainer, slot: Slot, today: LocalDate = LocalDate.now()): Reason? {
        val habits = c.plan.habitList().filter { it.enabled }
        val ids = habits.map { it.id }.toSet()
        val checks = c.repository.range(today.minusDays(2), today).first()
        val name = c.settings.current().name.ifBlank { "" }
        val zone = ZoneId.systemDefault()
        return when (slot) {
            Slot.Morning -> {
                if ("sleep" !in ids) return null
                // Last night's 睡觉 check-in: yesterday evening, or after midnight (recorded on either day).
                val bed = checks.filter { it.itemId == "sleep" }
                    .map { Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDateTime() }
                    .filter { it.isAfter(today.minusDays(1).atTime(18, 0)) && it.isBefore(today.atTime(6, 0)) }
                    .maxOrNull() ?: return null
                val late = bed.toLocalDate() == today || bed.toLocalTime() >= LocalTime.of(23, 45)
                if (!late) return null
                val t = "%d:%02d".format(bed.hour, bed.minute)
                Reason(
                    "sleep", "昨晚 $t 才睡",
                    "昨晚睡得有点晚",
                    "昨晚 $t 才睡，今天午后可以眯 20 分钟补补觉，今晚早点上床哦。",
                )
            }
            Slot.Lunch -> {
                if ("lunch" !in ids) return null
                val h = habits.first { it.id == "lunch" }
                if (!h.dueOn(today) || checks.any { it.date == today.toString() && it.itemId == "lunch" }) return null
                Reason("lunch", "到 13:30 还没记午饭", "午饭吃了吗", "${name.ifEmpty { "你" }}，到这会儿还没记午饭。按时吃饭身体才恢复得快，吃完跟我说一声就记上啦。")
            }
            Slot.Water -> {
                if (Habits.WATER !in ids) return null
                val goal = c.settings.current().waterGoalMl
                val ml = c.repository.waterMl(today)
                if (ml >= goal * 0.35) return null
                Reason(
                    "water", "下午 3 点半只喝了 $ml ml（目标 $goal ml）",
                    "今天喝水有点少",
                    "到现在才喝了 $ml ml，离 $goal ml 还差不少。先倒一杯温水放手边吧 💧",
                )
            }
            Slot.Evening -> {
                if ("mood" !in ids) return null
                val moods = (1 downTo 0).map { d ->
                    checks.lastOrNull { it.date == today.minusDays(d.toLong()).toString() && it.itemId == "mood" && it.value >= 0 }?.value
                }
                if (moods.any { it == null || it >= 40 }) return null
                Reason(
                    "mood", "连续两天心情偏低（${moods.joinToString("、") { "$it%" }}）",
                    "豚豚想抱抱你",
                    "这两天心情都不太好。要不要跟家人打个电话，或者跟我说说？说出来会好受一点。",
                )
            }
        }
    }

    /** Runs at a slot: checks the records and, if allowed today, shows 豚豚's note. */
    suspend fun run(context: Context, slot: Slot) {
        val c = context.container
        if (!isOn(context)) return
        val settings = c.settings.current()
        if (!settings.remindersOn) return
        val now = LocalDateTime.now()
        if (settings.isQuiet(now.hour * 60 + now.minute)) return
        val p = prefs(context)
        val today = now.toLocalDate().toString()
        val sentToday = if (p.getString("day", "") == today) p.getInt("count", 0) else 0
        if (sentToday >= MAX_PER_DAY) return
        val reason = check(c, slot) ?: return
        // Not the same worry two days running.
        val lastDay = p.getString("last:${reason.kind}", null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (lastDay != null && !lastDay.isBefore(now.toLocalDate().minusDays(1))) return

        val (title, text) = words(c, reason)
        p.edit().putString("day", today).putInt("count", sentToday + 1).putString("last:${reason.kind}", today).apply()
        c.db.sync().putMessage(AssistantMessage(role = "assistant", content = "$title\n$text"))
        notify(context, slot, title, text)
    }

    private suspend fun words(c: AppContainer, r: Reason): Pair<String, String> {
        if (c.cloud.session.value == null) return r.title to r.text
        val ai = kotlinx.coroutines.withTimeoutOrNull(8_000) {
            runCatching {
                val insights = com.familyhealth.app.ui.assistant.Insights.load(c)
                c.cloud.assistant(
                    org.json.JSONObject().put("mode", "care").put("reason", r.why)
                        .put("context", insights.context())
                        .put("profile", com.familyhealth.app.ai.Memories.forPrompt(c)),
                ).optString("reply")
            }.getOrNull()
        }?.let { com.familyhealth.app.ai.Reply.visible(it).trim() }
        val lines = ai?.lines()?.map { it.trim().trim('#', '*', ' ') }?.filter { it.isNotEmpty() }.orEmpty()
        return if (lines.size >= 2) lines.first().take(20) to lines.drop(1).joinToString("\n").take(120) else r.title to r.text
    }

    internal fun notify(context: Context, slot: Slot, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context, (KEY_PREFIX + slot.name).hashCode(),
            Intent(context, MainActivity::class.java)
                .putExtra(Briefing.EXTRA_OPEN, "assistant")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(context, "reminders")
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF34C759.toInt())
            .setContentTitle(title)
            .setLargeIcon(runCatching {
                val src = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.tuntun_bust)
                android.graphics.Bitmap.createScaledBitmap(src, 192, 192, true)
            }.getOrNull())
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(0, "跟豚豚聊聊", open)
            .build()
        NotificationManagerCompat.from(context).notify((KEY_PREFIX + slot.name).hashCode(), n)
    }
}
