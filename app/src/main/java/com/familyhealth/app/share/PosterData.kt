package com.familyhealth.app.share

import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.SharedCheck
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.CheckIn
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.MealNote
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.tasksFor
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * One check-in item on one day, whether it comes from this phone or from a family member's
 * shared rows. Everything the posters and the share page show is built from these, so a day
 * counts the same way everywhere (今天 card, posters, family share page, 9 点小结).
 */
data class DayItem(
    val habitId: String,
    val name: String,
    val detail: String,
    val category: Category,
    val count: Int,
    val target: Int,
    /** Mood percent, millilitres of water, or null. */
    val value: Int? = null,
    /** What was recorded, in a few words ("粥 · 鸡蛋"), or empty. */
    val note: String = "",
    /** When it was first checked, for 起床. */
    val firstAt: Long? = null,
) {
    val done: Boolean get() = count >= target
    val isWater: Boolean get() = detail == Detail.WATER
}

/** A day's score: every due item counts once, water counts once when the goal is reached. */
data class DayScore(val date: LocalDate, val items: List<DayItem>) {
    val total: Int get() = items.size
    val done: Int get() = items.count { it.done }
    val ratio: Float get() = if (total == 0) 0f else done.toFloat() / total
    val full: Boolean get() = total > 0 && done == total

    companion object {
        /** From a family member's shared rows of one day (the rows already hold only family-visible items). */
        fun fromShared(date: LocalDate, rows: List<SharedCheck>) = DayScore(
            date,
            rows.filter { it.day == date }.map { r ->
                DayItem(
                    r.habitId, r.name, r.detail, runCatching { Category.valueOf(r.color) }.getOrDefault(Category.Med),
                    r.count, r.target.coerceAtLeast(1), r.value ?: if (r.detail == Detail.WATER) r.count else null, r.note,
                )
            },
        )

        /** From this phone's own records, the same way the 今天 card counts. */
        fun local(
            date: LocalDate,
            habits: List<Habit>,
            checks: List<CheckIn>,
            waterGoal: Int,
            familyOnly: Boolean,
        ): DayScore {
            val shown = habits.filter { !familyOnly || it.familyVisible }
            val dayChecks = checks.filter { it.date == date.toString() }
            val items = tasksFor(shown, dayChecks, date).map { t ->
                val h = t.habit
                val latest = t.latest
                DayItem(
                    h.id, h.name, h.detail, h.category, t.count, h.target,
                    value = if (h.detail == Detail.MOOD) t.checks.lastOrNull { it.value >= 0 }?.value else null,
                    note = noteOf(h, latest),
                    firstAt = t.checks.firstOrNull()?.createdAt,
                )
            }.toMutableList()
            shown.firstOrNull { it.isWater && it.enabled }?.let { w ->
                val ml = dayChecks.filter { it.itemId == Habits.WATER }.sumOf { it.value }
                items += DayItem(w.id, w.name, Detail.WATER, Category.Water, ml, waterGoal.coerceAtLeast(1), value = ml)
            }
            return DayScore(date, items)
        }

        private fun noteOf(h: Habit, c: CheckIn?): String {
            c ?: return ""
            return when (h.detail) {
                Detail.MEAL -> MealNote.decode(c.note).summary()
                Detail.GUT -> Habits.gutOptions.getOrNull(c.value).orEmpty()
                else -> c.note.orEmpty()
            }.trim()
        }
    }
}

/** Which 豚豚 drawing goes with an item. */
fun poseFor(item: DayItem): Pose {
    val n = item.name
    return when {
        "康复" in n || "勾脚" in n || "抬腿" in n -> Pose.Rehab
        item.habitId == "wake" || "起床" in n -> Pose.Wakeup
        item.habitId == "sleep" || "睡" in n -> Pose.Sleep
        item.isWater || "喝水" in n -> Pose.Drink
        item.detail == Detail.MEAL || item.category == Category.Meal || item.category == Category.Fruit -> Pose.Eat
        item.detail == Detail.MOOD || item.category == Category.Mood -> Pose.Love
        item.category == Category.Wash || "刷牙" in n || "洗" in n -> Pose.Brush
        item.category == Category.Med || "药" in n -> Pose.Medicine
        "运动" in n || "走" in n || "跑" in n || "锻炼" in n || item.category == Category.Weight -> Pose.Exercise
        item.category == Category.Sun -> Pose.Hello
        else -> Pose.Standard
    }
}

/** One tile on the daily poster. */
data class Tile(val pose: Pose, val category: Category, val title: String, val sub: String, val progress: Float?)

/* ---------------------------------------------------------------- posters */

sealed interface PosterSpec {
    val name: String
    val quote: String
}

data class DaySpec(
    override val name: String,
    val date: LocalDate,
    val done: Int,
    val total: Int,
    val streak: Int,
    val tiles: List<Tile>,
    override val quote: String,
) : PosterSpec

data class StreakSpec(
    override val name: String,
    /** "坚持康复训练" or "坚持打卡". */
    val what: String,
    val days: Int,
    /** The last 28 days, oldest first: true done, false missed, null not due. */
    val dots: List<Boolean?>,
    val totalDone: Int,
    val weekText: String,
    val best: Int,
    override val quote: String,
) : PosterSpec

data class WeekSpec(
    override val name: String,
    val from: LocalDate,
    val to: LocalDate,
    val days: List<DayScore>,
    val avg: Int,
    val fullDays: Int,
    /** Change of the average against the week before, in points; null when there is no such week. */
    val delta: Int?,
    val stats: List<Pair<String, String>>,
    override val quote: String,
) : PosterSpec

data class StreakChoice(val id: String?, val label: String, val days: Int)

private val zone: ZoneId get() = ZoneId.systemDefault()
private fun hm(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { "%d:%02d".format(it.hour, it.minute) }
private fun minuteOf(ms: Long): Int = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { it.hour * 60 + it.minute }
private fun litres(ml: Int) = if (ml % 1000 == 0) "${ml / 1000} L" else "%.1f L".format(ml / 1000f)

/** Turns this phone's records into poster contents. */
class PosterMaker(private val c: AppContainer) {

    data class Inputs(
        val name: String,
        val habits: List<Habit>,
        val checks: List<CheckIn>,
        val waterGoal: Int,
        val today: LocalDate,
    )

    suspend fun load(today: LocalDate = LocalDate.now()): Inputs {
        val s = c.settings.settings.first()
        return Inputs(
            s.name.ifBlank { "我" },
            c.plan.allHabits.first(),
            c.repository.range(today.minusDays(400), today).first(),
            s.waterGoalMl,
            today,
        )
    }

    fun score(i: Inputs, date: LocalDate, familyOnly: Boolean) = DayScore.local(date, i.habits, i.checks, i.waterGoal, familyOnly)

    /** Days in a row with any check-in, ending today or yesterday: the same count as the 今天 card. */
    fun overallStreak(i: Inputs): Int {
        val dates = i.checks.map { it.date }.toSet()
        var day = if (i.today.toString() in dates) i.today else i.today.minusDays(1)
        var n = 0
        while (day.toString() in dates) { n++; day = day.minusDays(1) }
        return n
    }

    /** The streak subjects worth a poster: all check-ins, and each item with a run of 3 days or more. */
    fun streakChoices(i: Inputs, familyOnly: Boolean): List<StreakChoice> {
        val list = mutableListOf(StreakChoice(null, "每天打卡", overallStreak(i)))
        i.habits.filter { it.enabled && !it.isWater && (!familyOnly || it.familyVisible) }.forEach { h ->
            val d = habitRun(i, h).first
            if (d >= 3) list += StreakChoice(h.id, h.name, d)
        }
        return list.sortedByDescending { if (it.id == null) -1 else it.days }.let { l -> listOf(l.first { it.id == null }) + l.filter { it.id != null }.sortedByDescending { it.days } }
    }

    /** (current run, best run, days done) for one item, skipping days it was not due. */
    private fun habitRun(i: Inputs, h: Habit): Triple<Int, Int, Int> {
        val counts = i.checks.filter { it.itemId == h.id }.groupingBy { it.date }.eachCount()
        val start = i.checks.minOfOrNull { it.date }?.let { LocalDate.parse(it) } ?: i.today
        var cur = 0; var best = 0; var run = 0; var total = 0
        var d = start
        while (!d.isAfter(i.today)) {
            if (h.dueOn(d)) {
                val ok = (counts[d.toString()] ?: 0) >= h.target
                if (ok) { run++; total++; best = maxOf(best, run) }
                else if (d != i.today) run = 0
            }
            d = d.plusDays(1)
        }
        cur = run
        return Triple(cur, best, total)
    }

    fun day(i: Inputs, date: LocalDate, familyOnly: Boolean, showMood: Boolean): DaySpec {
        val s = score(i, date, familyOnly)
        val items = s.items.filter { showMood || it.detail != Detail.MOOD }
        val tiles = tiles(items)
        return DaySpec(i.name, date, s.done, s.total, overallStreak(i), tiles, dayQuote(s))
    }

    private fun tiles(items: List<DayItem>): List<Tile> {
        val out = mutableListOf<Pair<Boolean, Tile>>()
        val meals = items.filter { it.detail == Detail.MEAL }
        items.forEach { it ->
            if (it.detail == Detail.MEAL) {
                if (it != meals.first()) return@forEach
                if (meals.size > 1) {
                    val d = meals.count { m -> m.done }
                    val what = meals.mapNotNull { m -> m.note.takeIf { n -> n.isNotBlank() } }.firstOrNull()
                    out += (d == meals.size) to Tile(Pose.Eat, Category.Meal, "${if (meals.size == 3) "三餐" else "吃饭"} $d/${meals.size}", what ?: if (d == meals.size) "按时吃饭" else "还差 ${meals.size - d} 顿", d.toFloat() / meals.size)
                    return@forEach
                }
            }
            out += it.done to tileOf(it)
        }
        // At most six tiles; finished ones first when there are more.
        val picked = if (out.size <= 6) out else (out.filter { it.first } + out.filter { !it.first }).take(6)
        return out.filter { it in picked }.map { it.second }
    }

    private fun tileOf(it: DayItem): Tile {
        val pose = poseFor(it)
        val c = it.category
        return when {
            it.isWater -> Tile(pose, c, "喝水 ${litres(it.value ?: it.count)}", "目标 ${litres(it.target)}", (it.count.toFloat() / it.target).coerceIn(0f, 1f))
            it.detail == Detail.MOOD -> Tile(pose, c, if (it.value != null) "心情 ${Habits.moodLabel(it.value)}" else "心情", if (it.value != null) "${it.value} 分" else "还没记录", it.value?.let { v -> (v / 100f).coerceIn(0f, 1f) })
            (it.habitId == "wake" || it.name == "起床") && it.firstAt != null -> Tile(pose, c, hm(it.firstAt), it.name, null)
            it.target > 1 -> Tile(pose, c, "${it.name} ${it.count.coerceAtMost(it.target)}/${it.target}", it.note.ifBlank { if (it.done) "全部完成" else "还差 ${it.target - it.count} 次" }, it.count.toFloat().coerceAtMost(it.target.toFloat()) / it.target)
            it.done -> Tile(pose, c, "${it.name} ✓", it.note.ifBlank { "已完成" }, null)
            else -> Tile(pose, c, it.name, "还没打卡", null)
        }
    }

    private fun dayQuote(s: DayScore): String {
        val rehab = s.items.firstOrNull { "康复" in it.name && it.done }
        val left = s.items.filter { !it.done }.map { it.name }
        return when {
            s.total == 0 -> "今天也要好好照顾自己哦。"
            s.full && rehab != null -> "${rehab.name}做完啦，身体在一天天变好，明天继续加油！"
            s.full -> "今天全部完成啦，太棒了！明天也一起加油～"
            rehab != null -> "${rehab.name}做完啦！再把${left.take(2).joinToString("和")}完成就满分了。"
            s.done * 2 >= s.total -> "已经完成 ${s.done} 项，还差${left.take(2).joinToString("和")}，加油！"
            s.done > 0 -> "开了个好头，慢慢来，先把${left.first()}做了吧。"
            else -> "新的一天，从${left.firstOrNull() ?: "第一项"}开始吧。"
        }
    }

    fun streak(i: Inputs, choice: StreakChoice, familyOnly: Boolean): StreakSpec {
        val h = choice.id?.let { id -> i.habits.firstOrNull { it.id == id } }
        val dates = i.checks.map { it.date }.toSet()
        val dots: List<Boolean?>
        val days: Int
        val best: Int
        val totalDone: Int
        val weekStart = i.today.minusDays((i.today.dayOfWeek.value - 1).toLong())
        val weekText: String
        if (h == null) {
            days = overallStreak(i)
            dots = (27 downTo 0).map { back -> i.today.minusDays(back.toLong()).toString() in dates }
            totalDone = dates.size
            var b = 0; var run = 0
            dates.sorted().map { LocalDate.parse(it) }.fold(null as LocalDate?) { prev, d ->
                run = if (prev != null && ChronoUnit.DAYS.between(prev, d) == 1L) run + 1 else 1
                b = maxOf(b, run); d
            }
            best = b
            val inWeek = (0..ChronoUnit.DAYS.between(weekStart, i.today)).count { weekStart.plusDays(it).toString() in dates }
            weekText = "$inWeek/${ChronoUnit.DAYS.between(weekStart, i.today) + 1}"
        } else {
            val (cur, b, total) = habitRun(i, h)
            days = cur; best = b; totalDone = total
            val counts = i.checks.filter { it.itemId == h.id }.groupingBy { it.date }.eachCount()
            dots = (27 downTo 0).map { back ->
                val d = i.today.minusDays(back.toLong())
                if (!h.dueOn(d)) null else (counts[d.toString()] ?: 0) >= h.target
            }
            val due = (0..ChronoUnit.DAYS.between(weekStart, i.today)).map { weekStart.plusDays(it) }.filter { h.dueOn(it) }
            weekText = "${due.count { (counts[it.toString()] ?: 0) >= h.target }}/${due.size}"
        }
        val what = if (h == null) "坚持每天打卡" else "坚持${h.name}"
        val missed = dots.takeLast(days.coerceAtMost(28)).any { it == false }
        val quote = when {
            days >= 100 -> "一百天！这已经是刻在生活里的好习惯啦。"
            days >= 30 -> "整整一个月没落下，豚豚为你骄傲！"
            h != null && "康复" in h.name -> "一天都没落下！身体在悄悄变好，再坚持一下。"
            !missed && days >= 7 -> "一天都没落下！好习惯就是这样养成的。"
            else -> "每天一点点，坚持就是最厉害的。"
        }
        return StreakSpec(i.name, what, days, dots, totalDone, weekText, maxOf(best, days), quote)
    }

    fun week(i: Inputs, end: LocalDate, familyOnly: Boolean): WeekSpec {
        val from = end.minusDays(6)
        val days = (0..6).map { score(i, from.plusDays(it.toLong()), familyOnly) }
        val counted = days.filter { it.total > 0 }
        val avg = if (counted.isEmpty()) 0 else (counted.sumOf { it.ratio.toDouble() } / counted.size * 100).toInt()
        val prev = (7..13).map { score(i, end.minusDays(it.toLong()), familyOnly) }.filter { it.total > 0 && it.done > 0 }
        val prevAvg = if (prev.size < 3) null else (prev.sumOf { it.ratio.toDouble() } / prev.size * 100).toInt()
        val stats = mutableListOf<Pair<String, String>>()
        val wakes = days.mapNotNull { d -> d.items.firstOrNull { it.habitId == "wake" }?.firstAt }
        if (wakes.isNotEmpty()) {
            val m = wakes.map { minuteOf(it) }.average().toInt()
            stats += "%d:%02d".format(m / 60, m % 60) to "平均起床"
        }
        val waterDays = days.mapNotNull { d -> d.items.firstOrNull { it.isWater } }
        if (waterDays.isNotEmpty()) stats += "${waterDays.count { it.done }}/7" to "天喝够水"
        val byHabit = days.flatMap { it.items }.filter { !it.isWater && it.detail != Detail.MOOD && it.done }.groupBy { it.name }
        val top = byHabit.entries.sortedWith(compareByDescending<Map.Entry<String, List<DayItem>>> { "康复" in it.key }.thenByDescending { it.value.size }).firstOrNull()
        if (top != null) stats += "${top.value.sumOf { it.count }} 次" to top.key
        val full = days.count { it.full }
        if (stats.size < 3) stats += "$full 天" to "全部完成"
        if (stats.size < 3) stats += "${days.sumOf { it.done }} 项" to "一共打卡"
        val weakest = days.flatMap { it.items }.groupBy { it.name }.filter { it.value.size >= 3 }
            .minByOrNull { e -> e.value.count { it.done }.toFloat() / e.value.size }
            ?.takeIf { e -> e.value.count { it.done } < e.value.size }?.key
        val fullNames = days.filter { it.full }.map { if (it.date == LocalDate.now()) "今天" else "周" + "一二三四五六日"[it.date.dayOfWeek.value - 1] }
        val quote = buildString {
            when {
                full >= 5 -> append("这周有 $full 天全部完成，太厉害啦！")
                full >= 1 -> append("${fullNames.joinToString("、")}全部完成！")
                avg >= 60 -> append("这周完成得不错，")
                else -> append("这周有点忙也没关系，")
            }
            if (weakest != null) append("下周${weakest}再多一点吧。") else append("下周继续保持～")
        }
        return WeekSpec(i.name, from, end, days, avg, full, prevAvg?.let { avg - it }, stats.take(3), quote)
    }
}
