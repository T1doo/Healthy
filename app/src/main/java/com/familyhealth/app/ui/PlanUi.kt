package com.familyhealth.app.ui

import com.familyhealth.app.data.CheckIn
import com.familyhealth.app.data.Days
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.MealNote
import com.familyhealth.app.data.Remind
import java.time.LocalDate
import java.time.LocalTime

/** One check-in item on one day: how many times done, and the rows behind it. */
data class TaskState(val habit: Habit, val checks: List<CheckIn>) {
    val count: Int get() = checks.size
    val done: Boolean get() = count >= habit.target
    val latest: CheckIn? get() = checks.lastOrNull()
}

/** Items due on [date] (water excluded), in reminder-time order, with their check-ins. */
fun tasksFor(habits: List<Habit>, checks: List<CheckIn>, date: LocalDate): List<TaskState> {
    val byItem = checks.groupBy { it.itemId }
    return habits
        .filter { it.enabled && !it.isWater && it.dueOn(date) }
        .sortedWith(compareBy({ it.firstTime ?: LocalTime.MAX }, { it.sort }))
        .map { TaskState(it, byItem[it.id].orEmpty().sortedBy { c -> c.createdAt }) }
}

enum class DayPart(val label: String) { Morning("上午"), Afternoon("下午"), Evening("晚上"), Anytime("随时") }

fun partOf(time: LocalTime?): DayPart = when {
    time == null -> DayPart.Anytime
    time.hour < 12 -> DayPart.Morning
    time.hour < 18 -> DayPart.Afternoon
    else -> DayPart.Evening
}

/** What a done check-in recorded, in a few words, or null if only "done". */
fun answerOf(t: TaskState): String? {
    val c = t.latest ?: return null
    val text = when (t.habit.detail) {
        Detail.MOOD -> if (c.value >= 0) "${Habits.moodLabel(c.value)} ${c.value}%" else null
        Detail.GUT -> Habits.gutOptions.getOrNull(c.value)
        Detail.MEAL -> {
            val m = MealNote.decode(c.note)
            return listOfNotNull(m.summary().ifEmpty { null }, Habits.portions.getOrNull(c.value - 1)).joinToString(" · ").ifEmpty { null }
        }
        else -> null
    }
    val note = c.note?.takeIf { it.isNotBlank() }
    return listOfNotNull(text, note).joinToString(" · ").ifEmpty { null }
}

/** "每天 · 7:00 12:00 · 响铃" */
fun scheduleText(h: Habit): String {
    if (h.isWater) return "8:30 起每 1.5 小时提醒"
    val parts = mutableListOf(Days.label(h.days))
    if (h.target > 1) parts += "每天 ${h.target} 次"
    val times = h.timeList.joinToString(" ") { it.hm() }
    if (times.isNotEmpty()) parts += times
    parts += when (h.remind) {
        Remind.RING -> "响铃"
        Remind.NOTIFY -> "通知"
        else -> "不提醒"
    }
    return parts.joinToString(" · ")
}

fun Entry.timeText(): String = time?.hm() ?: "全天"
