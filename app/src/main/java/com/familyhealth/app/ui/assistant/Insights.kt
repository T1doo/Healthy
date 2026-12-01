package com.familyhealth.app.ui.assistant

import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.CheckIn
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.Settings
import com.familyhealth.app.ui.tasksFor
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.LocalTime

/**
 * The helper's answers, worked out on the phone from the person's own records. This is the
 * stand-in until a real AI model is connected; the questions and the chat page stay the same.
 */
class Insights private constructor(
    private val habits: List<Habit>,
    private val checks: List<CheckIn>,
    private val settings: Settings,
    private val today: LocalDate,
    private val entries: List<com.familyhealth.app.data.Entry> = emptyList(),
    private val openTodos: List<com.familyhealth.app.data.Entry> = emptyList(),
) {
    enum class Topic(val label: String) {
        Today("今天怎么样"),
        Week("这周回顾"),
        Water("喝水情况"),
        Mood("最近心情"),
        Advice("给我点建议"),
    }

    companion object {
        suspend fun load(c: AppContainer): Insights {
            val today = LocalDate.now()
            return Insights(
                c.plan.habitList(),
                c.repository.range(today.minusDays(13), today).first(),
                c.settings.current(),
                today,
                c.plan.entries(today.minusDays(6), today.plusDays(7)).first(),
                c.plan.openTodoList(),
            )
        }

        /** Picks a topic from free text; null when the question is outside what the helper knows. */
        fun route(text: String): Topic? = when {
            listOf("水", "喝").any { it in text } -> Topic.Water
            listOf("心情", "情绪", "开心", "难过", "累").any { it in text } -> Topic.Mood
            listOf("周", "最近", "回顾", "总结").any { it in text } -> Topic.Week
            listOf("建议", "怎么办", "改善", "注意").any { it in text } -> Topic.Advice
            listOf("今天", "今日", "进度", "还有").any { it in text } -> Topic.Today
            else -> null
        }
    }

    private val name get() = settings.name.ifBlank { "你" }
    private fun day(d: LocalDate) = checks.filter { it.date == d.toString() }
    private fun waterOn(d: LocalDate) = day(d).filter { it.itemId == Habits.WATER }.sumOf { it.value }
    private val tracksWater: Boolean get() = habits.any { it.isWater && it.enabled }
    private val moodHabit: Habit? get() = habits.firstOrNull { it.detail == Detail.MOOD && it.enabled }

    fun greeting(): String {
        val h = LocalTime.now().hour
        val hello = when (h) {
            in 5..10 -> "早上好"
            in 11..13 -> "中午好"
            in 14..17 -> "下午好"
            in 18..22 -> "晚上好"
            else -> "夜深了"
        }
        val tasks = tasksFor(habits, day(today), today)
        val done = tasks.count { it.done }
        val line = when {
            tasks.isEmpty() -> "今天没有安排打卡项目，可以去「我的 → 打卡项目」加几个。"
            done == tasks.size -> "今天的 ${tasks.size} 项都完成了，太棒了！"
            done == 0 -> "今天有 ${tasks.size} 项打卡，我们一项一项来。"
            else -> "今天已经完成 $done / ${tasks.size} 项，继续加油。"
        }
        val late = if (h >= 23 || h < 5) "\n这么晚了，早点休息对身体最好。" else ""
        return "$hello，$name！$line$late\n想看什么，点下面的问题就好。"
    }

    fun answer(topic: Topic): String = when (topic) {
        Topic.Today -> todayText()
        Topic.Week -> weekText()
        Topic.Water -> waterText()
        Topic.Mood -> moodText()
        Topic.Advice -> adviceText()
    }

    private fun todayText(): String {
        val tasks = tasksFor(habits, day(today), today)
        if (tasks.isEmpty()) return "今天没有安排打卡项目。"
        val done = tasks.filter { it.done }
        val left = tasks.filterNot { it.done }
        val sb = StringBuilder("今天完成了 ${done.size} / ${tasks.size} 项")
        sb.append(if (left.isEmpty()) "，全部搞定 🎉" else "。")
        if (left.isNotEmpty()) sb.append("\n还差：").append(left.joinToString("、") { it.habit.name })
        if (tracksWater) {
            val ml = waterOn(today)
            sb.append("\n喝水 $ml / ${settings.waterGoalMl} ml")
            if (ml < settings.waterGoalMl) sb.append("，还差约 ${((settings.waterGoalMl - ml) + settings.cupMl - 1) / settings.cupMl} 杯")
        }
        val notes = done.mapNotNull { t -> t.latest?.note?.takeIf { it.isNotBlank() && t.habit.detail == Detail.NONE }?.let { "${t.habit.name}：$it" } }
        if (notes.isNotEmpty()) sb.append("\n\n你今天记下的：\n").append(notes.joinToString("\n"))
        return sb.toString()
    }

    /** Completion per item over the last 7 days, counting only days each was due. */
    private fun weekRates(): List<Pair<Habit, Float>> {
        val days = (0..6).map { today.minusDays(it.toLong()) }
        return habits.filter { it.enabled && !it.isWater }.mapNotNull { h ->
            val due = days.filter { h.dueOn(it) }
            if (due.isEmpty()) return@mapNotNull null
            val hit = due.count { d -> day(d).count { it.itemId == h.id } >= h.target }
            h to hit.toFloat() / due.size
        }
    }

    private fun weekText(): String {
        val rates = weekRates()
        if (rates.isEmpty()) return "这周还没有可以回顾的打卡项目。"
        val avg = rates.map { it.second }.average()
        val best = rates.maxBy { it.second }
        val worst = rates.minBy { it.second }
        val fullDays = (0..6).map { today.minusDays(it.toLong()) }.count { d ->
            val t = tasksFor(habits, day(d), d)
            t.isNotEmpty() && t.all { it.done }
        }
        val sb = StringBuilder("最近 7 天整体完成率 ${(avg * 100).toInt()}%")
        sb.append(if (fullDays > 0) "，其中 $fullDays 天全部完成。" else "。")
        sb.append("\n做得最好：${best.first.name}（${(best.second * 100).toInt()}%）")
        if (worst.first.id != best.first.id && worst.second < 1f) {
            sb.append("\n最容易漏：${worst.first.name}（${(worst.second * 100).toInt()}%）")
        }
        sb.append("\n\n")
        rates.sortedByDescending { it.second }.forEach { (h, r) -> sb.append(bar(r)).append(" ").append(h.name).append("\n") }
        return sb.toString().trimEnd()
    }

    private fun bar(r: Float): String {
        val n = (r * 5).toInt().coerceIn(0, 5)
        return "●".repeat(n) + "○".repeat(5 - n)
    }

    private fun waterText(): String {
        if (!tracksWater) return "你还没打开喝水打卡，可以在「我的 → 打卡项目」里打开。"
        val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val amounts = days.map { waterOn(it) }
        val goal = settings.waterGoalMl
        val reached = amounts.count { it >= goal }
        val avg = amounts.average().toInt()
        val sb = StringBuilder("最近 7 天平均每天喝 $avg ml，目标 $goal ml，达标 $reached 天。\n\n")
        days.zip(amounts).forEach { (d, ml) ->
            sb.append(if (d == today) "今天" else "${d.monthValue}/${d.dayOfMonth}").append("  ").append(bar(ml.toFloat() / goal)).append("  $ml ml\n")
        }
        sb.append(
            when {
                reached >= 5 -> "\n喝水习惯很好，继续保持 💧"
                avg < goal / 2 -> "\n喝得偏少了。可以起床先喝一杯，每顿饭前再喝一杯，很容易就够了。"
                else -> "\n差一点点就达标了，下午犯困的时候来一杯水试试。"
            },
        )
        return sb.toString()
    }

    private fun moodText(): String {
        val h = moodHabit ?: return "你还没打开心情打卡，打开后我就能帮你看心情的变化。"
        val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val values = days.mapNotNull { d -> day(d).lastOrNull { it.itemId == h.id }?.value?.takeIf { it >= 0 } }
        if (values.isEmpty()) return "这周还没有记录心情，记几天之后我就能看出变化啦。"
        val avg = values.average().toInt()
        val firstHalf = values.take(values.size / 2).ifEmpty { values }.average()
        val secondHalf = values.drop(values.size / 2).average()
        val trend = when {
            secondHalf - firstHalf > 8 -> "最近几天心情在变好 🌤"
            firstHalf - secondHalf > 8 -> "最近几天心情有点往下走"
            else -> "心情比较平稳"
        }
        val sb = StringBuilder("这周记录了 ${values.size} 天心情，平均 $avg%（${Habits.moodLabel(avg)}），$trend。")
        if (avg < 45) sb.append("\n\n如果最近压力大，晒晒太阳、出去走一走，或者在家庭群里和家人聊聊天，都会有帮助。")
        if (values.any { it > 100 }) sb.append("\n\n有几天心情爆表了，真为你开心 ✨")
        return sb.toString()
    }

    private fun adviceText(): String {
        val tips = mutableListOf<String>()
        val rates = weekRates()
        rates.filter { it.second < 0.6f }.minByOrNull { it.second }?.let { (h, r) ->
            tips += "「${h.name}」这周只完成了 ${(r * 100).toInt()}%。可以把它的提醒改成响铃，或者换一个更顺手的时间。"
        }
        if (tracksWater) {
            val avg = (0..6).map { waterOn(today.minusDays(it.toLong())) }.average()
            if (avg < settings.waterGoalMl * 0.8) tips += "喝水平均每天 ${avg.toInt()} ml，比目标少。把水杯放在看得见的地方会好很多。"
        }
        moodHabit?.let { h ->
            val v = (0..6).mapNotNull { d -> day(today.minusDays(d.toLong())).lastOrNull { it.itemId == h.id }?.value?.takeIf { it >= 0 } }
            if (v.isNotEmpty() && v.average() < 45) tips += "心情这周偏低，记得照顾好自己，多和家人说说话。"
        }
        val lateNight = checks.filter { LocalDate.parse(it.date) >= today.minusDays(6) }
            .count { java.time.Instant.ofEpochMilli(it.createdAt).atZone(java.time.ZoneId.systemDefault()).hour in 0..4 }
        if (lateNight >= 2) tips += "这周有几次凌晨还在打卡，尽量 11 点前睡觉，第二天精神会好很多。"
        if (tips.isEmpty()) return "这周各方面都挺好的！保持现在的节奏就很棒，也可以试着加一个新的小目标，比如每天走 6000 步。"
        return "根据你最近的记录，我有几个小建议：\n\n" + tips.mapIndexed { i, t -> "${i + 1}. $t" }.joinToString("\n\n")
    }

    /* ---------- for the AI model and the daily summary ---------- */

    private fun todoLine(e: com.familyhealth.app.data.Entry): String {
        val d = e.localDate
        val day = when {
            d == null -> "不定日期"
            d == today -> "今天"
            d == today.plusDays(1) -> "明天"
            d.isBefore(today) -> "已逾期(${d.monthValue}/${d.dayOfMonth})"
            else -> "${d.monthValue}/${d.dayOfMonth}"
        }
        val t = e.time?.let { " %d:%02d".format(it.hour, it.minute) }.orEmpty()
        return "${e.title}（$day$t${if (e.important) "，重要" else ""}）"
    }

    /** Recent records as JSON for the AI model; built on the phone so only this goes to the server. */
    fun context(): org.json.JSONObject {
        val days = org.json.JSONArray()
        (6 downTo 0).forEach { i ->
            val d = today.minusDays(i.toLong())
            val tasks = tasksFor(habits, day(d), d)
            val o = org.json.JSONObject()
                .put("date", d.toString())
                .put("done", org.json.JSONArray(tasks.filter { it.done }.map { it.habit.name }))
                .put("missed", org.json.JSONArray(tasks.filterNot { it.done }.map { it.habit.name }))
            if (tracksWater) o.put("water_ml", waterOn(d))
            moodHabit?.let { h -> day(d).lastOrNull { it.itemId == h.id && it.value >= 0 }?.let { o.put("mood_percent", it.value) } }
            val notes = tasks.mapNotNull { t -> com.familyhealth.app.ui.answerOf(t)?.let { "${t.habit.name}：$it" } } +
                entries.filter { it.kind == com.familyhealth.app.data.Entry.NOTE && it.localDate == d }.map { "${it.tag}：${it.body.ifEmpty { it.title }}" }
            if (notes.isNotEmpty()) o.put("notes", org.json.JSONArray(notes.map { it.take(120) }))
            days.put(o)
        }
        val events = entries.filter { it.kind == com.familyhealth.app.data.Entry.EVENT && (it.localDate ?: today) >= today }
            .map { "${it.title}（${it.localDate}${it.time?.let { t -> " %d:%02d".format(t.hour, t.minute) }.orEmpty()}）" }
        return org.json.JSONObject()
            .put("name", settings.name)
            .put("now", java.time.LocalDateTime.now().withNano(0).toString())
            .put("water_goal_ml", settings.waterGoalMl)
            .put("days", days)
            .put("open_todos", org.json.JSONArray(openTodos.take(30).map(::todoLine)))
            .put("upcoming_events", org.json.JSONArray(events.take(15)))
    }

    /** The daily summary notification: plans first in the morning, a review in the evening. */
    fun briefing(morning: Boolean): Pair<String, String> {
        val todayTodos = openTodos.filter { it.localDate == null || it.localDate!! <= today }
        val overdue = openTodos.count { it.localDate?.isBefore(today) == true }
        val tasks = tasksFor(habits, day(today), today)
        val done = tasks.count { it.done }
        val events = entries.filter { it.kind == com.familyhealth.app.data.Entry.EVENT && it.localDate == (if (morning) today else today.plusDays(1)) }
        val lines = mutableListOf<String>()
        if (morning) {
            lines += if (tasks.isEmpty()) "今天没有打卡项目" else "今天要打卡 ${tasks.size} 项"
            if (events.isNotEmpty()) lines += "日程：" + events.joinToString("、") { (it.time?.let { t -> "%d:%02d ".format(t.hour, t.minute) } ?: "") + it.title }
        } else {
            lines += if (tasks.isEmpty()) "今天没有打卡项目" else "今天打卡完成 $done/${tasks.size}" + if (done == tasks.size) "，太棒了" else ""
            if (tracksWater) lines += "喝水 ${waterOn(today)} / ${settings.waterGoalMl} ml"
            if (events.isNotEmpty()) lines += "明天：" + events.joinToString("、") { (it.time?.let { t -> "%d:%02d ".format(t.hour, t.minute) } ?: "") + it.title }
        }
        if (todayTodos.isNotEmpty()) {
            lines += "还有 ${todayTodos.size} 项待办" + (if (overdue > 0) "（$overdue 项逾期）" else "") + "：" +
                todayTodos.take(4).joinToString("、") { todoLine(it) }
        } else lines += "待办都清空了 ✨"
        val title = if (morning) "早安，${name}！今天的安排" else "${name}，今天的小结来啦"
        return title to lines.joinToString("\n")
    }
}
