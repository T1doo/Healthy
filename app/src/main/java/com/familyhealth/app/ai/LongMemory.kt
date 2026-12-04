package com.familyhealth.app.ai

import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.CheckIn
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.MealNote
import com.familyhealth.app.data.Memory
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * 「记得更久」: what 豚豚 remembers beyond its memory note.
 * - A habit digest per month, worked out on the phone from the records (no AI cost), kept as private
 *   `memories` rows `digest:yyyy-MM` so they sync with everything else. 豚豚 reads the last six.
 * - Recall: before answering, the phone looks through older chat with 豚豚 for talks related to the
 *   question, so 豚豚 can say "你上次说…" about something from weeks ago.
 */
object LongMemory {
    const val DIGEST = "digest"
    private const val KEEP_MONTHS = 6

    data class Digest(val month: YearMonth, val text: String)

    /** Saved monthly digests, newest first. */
    suspend fun digests(c: AppContainer): List<Digest> = c.db.sync().memories()
        .filter { it.category == DIGEST }
        .mapNotNull { m -> runCatching { Digest(YearMonth.parse(m.uid.removePrefix("$DIGEST:")), m.text) }.getOrNull() }
        .sortedByDescending { it.month }

    /**
     * Writes the digest of every finished month (up to six back) that has records but no digest yet.
     * Cheap and safe to call often.
     */
    suspend fun ensureDigests(c: AppContainer) {
        val have = digests(c).map { it.month }.toSet()
        val now = YearMonth.now()
        for (back in 1..KEEP_MONTHS) {
            val m = now.minusMonths(back.toLong())
            if (m in have) continue
            val text = summarize(c, m.atDay(1), m.atEndOfMonth()) ?: continue
            c.db.sync().putMemory(Memory(uid = "$DIGEST:$m", text = text, category = DIGEST, source = "digest"))
        }
    }

    /** The last 30 days, always fresh, plus the saved months: what goes to 豚豚 with each question. */
    suspend fun forPrompt(c: AppContainer): JSONObject {
        runCatching { ensureDigests(c) }
        val o = JSONObject()
        val today = LocalDate.now()
        summarize(c, today.minusDays(29), today)?.let { o.put("最近30天", it) }
        digests(c).take(KEEP_MONTHS).forEach { d -> o.put("${d.month.year}年${d.month.monthValue}月", d.text) }
        return o
    }

    /** One paragraph of habits between two days, or null when there are hardly any records. */
    suspend fun summarize(c: AppContainer, from: LocalDate, to: LocalDate): String? {
        val checks = c.repository.range(from, to).first()
        val days = checks.map { it.date }.distinct().size
        if (days < 3) return null
        val zone = ZoneId.systemDefault()
        fun minuteOf(ci: CheckIn) = Instant.ofEpochMilli(ci.createdAt).atZone(zone).let { it.hour * 60 + it.minute }
        fun clock(m: Int) = "%d:%02d".format((m / 60) % 24, m % 60)
        val parts = mutableListOf("有记录 $days 天")

        // Bedtime: after midnight counts as late night, not early morning.
        val beds = checks.filter { it.itemId == "sleep" }.map { minuteOf(it).let { m -> if (m < 12 * 60) m + 24 * 60 else m } }.sorted()
        if (beds.size >= 3) {
            val late = beds.count { it > 23 * 60 + 30 }
            parts += "一般 ${clock(beds[beds.size / 2])} 左右睡" + if (late > 0) "（$late 天过了 23:30）" else ""
        }
        val wakes = checks.filter { it.itemId == "wake" }.map(::minuteOf).sorted()
        if (wakes.size >= 3) parts += "${clock(wakes[wakes.size / 2])} 左右起床"

        val water = checks.filter { it.itemId == Habits.WATER }.groupBy { it.date }.mapValues { (_, v) -> v.sumOf { it.value } }
        if (water.size >= 3) {
            val goal = c.settings.current().waterGoalMl
            parts += "喝水平均每天 ${water.values.average().toInt()} ml，达标 ${water.values.count { it >= goal }} 天"
        }
        val moods = checks.filter { it.itemId == "mood" && it.value >= 0 }.groupBy { it.date }.mapValues { (_, v) -> v.last().value }
        if (moods.size >= 3) {
            val avg = moods.values.average().toInt()
            parts += "心情平均 $avg%（${Habits.moodLabel(avg)}），低落的日子 ${moods.values.count { it < 40 }} 天"
        }
        val meals = checks.filter { it.itemId in Habits.meals }
        if (meals.isNotEmpty()) {
            val foods = meals.flatMap { MealNote.decode(it.note).foods }.groupingBy { it }.eachCount()
                .entries.sortedByDescending { it.value }.take(6).joinToString("、") { it.key }
            val skipped = (0 until java.time.temporal.ChronoUnit.DAYS.between(from, to).toInt() + 1)
                .map { from.plusDays(it.toLong()).toString() }
                .filter { d -> checks.any { it.date == d } }
                .count { d -> meals.none { it.date == d && it.itemId == "breakfast" } }
            parts += "记了 ${meals.size} 顿饭" + (if (foods.isNotEmpty()) "，常吃$foods" else "") + (if (skipped >= 3) "，$skipped 天没记早饭" else "")
        }
        val gut = checks.filter { it.itemId == Habits.GUT }
        if (gut.size >= 3) {
            val dry = gut.count { it.value == 1 }
            parts += "肠道记录 ${gut.size} 次" + if (dry > 0) "，偏干 $dry 次" else ""
        }
        return parts.joinToString("；") + "。"
    }

    /* ---------- recall ---------- */

    /** Characters that carry no meaning on their own, left out of matching. */
    private val filler = "的了吗呢吧啊呀我你他她它是在有和就都也还又很太要会能去来上下个这那么什怎样今天一不没".toSet()

    private fun grams(s: String): Set<String> {
        val t = s.filter { it.isLetterOrDigit() }
        return (0 until (t.length - 1).coerceAtLeast(0)).map { t.substring(it, it + 2) }
            .filter { g -> g.any { it !in filler } && g.none { it.isDigit() } }.toSet()
    }

    /**
     * Older talks with 豚豚 that share words with [question], skipping the [skipRecent] newest messages
     * (those are sent anyway). Each line is "M月d日 你：… / 豚豚：…".
     */
    suspend fun recall(c: AppContainer, question: String, skipRecent: Int = 16, max: Int = 4): JSONArray {
        val q = grams(question)
        if (q.isEmpty()) return JSONArray()
        val all = c.db.sync().recentChat(2000)
        val older = all.dropLast(skipRecent)
        val zone = ZoneId.systemDefault()
        val hits = older.withIndex()
            .filter { (_, m) -> m.role == "user" }
            .map { (i, m) ->
                val text = com.familyhealth.app.ui.assistant.ChatPhoto.strip(m.content, "")
                Triple(i, text, grams(text).count { it in q })
            }
            .filter { it.third >= 2 || (it.third == 1 && q.size <= 2) }
            .sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenByDescending { it.first })
            .take(max)
            .sortedBy { it.first }
        return JSONArray(hits.map { (i, text, _) ->
            val d = Instant.ofEpochMilli(older[i].createdAt).atZone(zone)
            val answer = older.getOrNull(i + 1)?.takeIf { it.role == "assistant" }?.let { Reply.visible(it.content) }
            "${d.monthValue}月${d.dayOfMonth}日 你：${text.take(120)}" + (answer?.let { " / 豚豚：${it.take(140)}" } ?: "")
        })
    }
}
