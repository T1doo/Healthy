package com.familyhealth.app.share

import com.familyhealth.app.cloud.Member
import com.familyhealth.app.cloud.SharedCheck
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.CheckIn
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.MealNote
import java.time.LocalDate
import java.time.ZoneId

/** Sample records of "妈妈" for the screenshot run (debug builds only). */
object ShareDemo {
    val owner = Member("demo-mom", "妈妈", "member", Category.Mood.name)

    private val habits = listOf(
        Habit(Habits.WATER, "喝水", "drop", Category.Water.name, Detail.WATER, sort = 0),
        Habit("wake", "起床", "sun", Category.Sleep.name, sort = 1),
        Habit("wash", "洗漱", "brush", Category.Wash.name, target = 2, sort = 2),
        Habit("breakfast", "早饭", "bowl", Category.Meal.name, Detail.MEAL, sort = 3),
        Habit("rehab", "康复训练", "walk", Category.Fruit.name, target = 2, sort = 4),
        Habit("lunch", "午饭", "bowl", Category.Meal.name, Detail.MEAL, sort = 5),
        Habit("dinner", "晚饭", "bowl", Category.Meal.name, Detail.MEAL, sort = 6),
        Habit("mood", "心情", "mood", Category.Mood.name, Detail.MOOD, sort = 7),
    )

    fun inputs(today: LocalDate = LocalDate.now()): PosterMaker.Inputs {
        val checks = mutableListOf<CheckIn>()
        val zone = ZoneId.systemDefault()
        fun at(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        for (back in 0..27) {
            val d = today.minusDays(back.toLong())
            val ds = d.toString()
            // A good month: a couple of off days long ago, and a busy Sunday last week.
            val lazy = back == 25
            val missLunch = back % 5 == 2
            checks += CheckIn(date = ds, itemId = "wake", createdAt = at(d, 7, 10 + (back * 7) % 25))
            repeat(if (lazy) 1 else 2) { checks += CheckIn(date = ds, itemId = "wash", createdAt = at(d, 7 + it * 14, 30)) }
            checks += CheckIn(date = ds, itemId = "breakfast", value = 2, note = MealNote(listOf("粥", "鸡蛋")).encode(), createdAt = at(d, 7, 50))
            if (!missLunch) checks += CheckIn(date = ds, itemId = "lunch", value = 2, note = MealNote(listOf("米饭", "青菜", "鱼虾")).encode(), createdAt = at(d, 12, 10))
            checks += CheckIn(date = ds, itemId = "dinner", value = 2, note = MealNote(listOf("粥", "豆腐")).encode(), createdAt = at(d, 18, 5))
            if (back <= 21) repeat(if (lazy) 1 else 2) { checks += CheckIn(date = ds, itemId = "rehab", createdAt = at(d, 10 + it * 6, 0)) }
            checks += CheckIn(date = ds, itemId = "mood", value = if (lazy) 55 else 82, createdAt = at(d, 20, 0))
            val cups = if (back % 3 == 1) 5 else 7
            repeat(cups) { checks += CheckIn(date = ds, itemId = Habits.WATER, value = 220, createdAt = at(d, 8 + it * 2, 0)) }
        }
        return PosterMaker.Inputs("妈妈", habits, checks, 1500, today)
    }

    /** The same records as a family member's phone would get them from the cloud. */
    fun rows(from: LocalDate, to: LocalDate): List<SharedCheck> {
        val i = inputs(to)
        val out = mutableListOf<SharedCheck>()
        var d = from
        while (!d.isAfter(to)) {
            DayScore.local(d, i.habits, i.checks, i.waterGoal, familyOnly = true).items.forEach { it ->
                out += SharedCheck(owner.userId, d, it.habitId, it.name, "", it.category.name, it.count, it.target, it.note, it.detail, if (it.isWater) null else it.value)
            }
            d = d.plusDays(1)
        }
        return out
    }
}
