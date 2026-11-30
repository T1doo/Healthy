package com.familyhealth.app.data

import androidx.compose.ui.graphics.Color
import java.time.LocalTime

/** Each kind of check-in has its own color, used everywhere it appears. */
enum class Category(val color: Color, val tint: Color, val ink: Color) {
    Sleep(Color(0xFF5856D6), Color(0xFFEEEEFC), Color(0xFF4240B8)),
    Meal(Color(0xFFFF8A00), Color(0xFFFFF3E3), Color(0xFFB45F00)),
    Water(Color(0xFF1E90FF), Color(0xFFE7F2FF), Color(0xFF0B5FB3)),
    Gut(Color(0xFF22B07D), Color(0xFFE4F7EF), Color(0xFF1A7A57)),
    Wash(Color(0xFF14B8C4), Color(0xFFE2F7F8), Color(0xFF0B7F88)),
    Mood(Color(0xFFFF4F8B), Color(0xFFFFEAF1), Color(0xFFC2185B)),
    Med(Color(0xFFA855F7), Color(0xFFF4EAFE), Color(0xFF7E22CE)),
    Sun(Color(0xFFF5A300), Color(0xFFFFF6DB), Color(0xFF9A6700)),
    Fruit(Color(0xFF34C759), Color(0xFFE6F8EA), Color(0xFF1E7F3A)),
    Weight(Color(0xFFFF6B3D), Color(0xFFFFEDE6), Color(0xFFC2410C)),
}

/** SVG path data (24×24 viewport, stroked) for the icons used across the app. */
object IconPaths {
    const val SUN = "M12 3v2M12 19v2M4.6 4.6l1.4 1.4M18 18l1.4 1.4M3 12h2M19 12h2M4.6 19.4L6 18M18 6l1.4 -1.4M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0 -8z"
    const val MOON = "M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5z"
    const val BOWL = "M3.5 11h17a8.5 8.5 0 0 1 -17 0zM9 7.5c0 -1.2 1 -1.6 1 -2.8M13.5 7.5c0 -1.2 1 -1.6 1 -2.8M8 20.5h8"
    const val DROP = "M12 3.5s5.5 6 5.5 10.2a5.5 5.5 0 0 1 -11 0C6.5 9.5 12 3.5 12 3.5z"
    const val LEAF = "M5 19C5 11 11 5 19 5c0 8 -6 14 -14 14zM5 19l7.5 -7.5"
    const val BRUSH = "M7 21V10M7 10c0 -3 2 -5 5 -5h5v5H7zM14 5V3"
    const val MOOD = "M12 21a9 9 0 1 0 0 -18a9 9 0 1 0 0 18zM8.5 14c1 1.5 2.2 2 3.5 2s2.5 -0.5 3.5 -2M9 9.5h0.01M15 9.5h0.01"
    const val PILL = "M10.5 20.5a5 5 0 0 1 -7 -7l6 -6a5 5 0 0 1 7 7zM7.5 10.5l6 6"
    const val FRUIT = "M12 7c-4 -2 -8 1 -7 6s4 8 7 7c3 1 6 -2 7 -7s-3 -8 -7 -6zM12 7c0 -2 1 -3.5 3 -4"
    const val SCALE = "M5 4h14l-1.5 16h-11zM9 9a3 3 0 0 1 6 0"
    const val TODAY = "M4 4h7v7h-7zM13 4h7v7h-7zM4 13h7v7h-7zM13 13h7v7h-7z"
    const val FAMILY = "M9 4.8a3.2 3.2 0 1 0 0 6.4a3.2 3.2 0 1 0 0 -6.4zM3 19c0.8 -3.2 3.2 -5 6 -5s5.2 1.8 6 5M17 6.6a2.4 2.4 0 1 0 0 4.8a2.4 2.4 0 1 0 0 -4.8zM16 14c2.4 0 4.2 1.4 5 4"
    const val CHART = "M5 20V11M12 20V5M19 20v-6"
    const val ME = "M12 4.4a3.6 3.6 0 1 0 0 7.2a3.6 3.6 0 1 0 0 -7.2zM5 20c1.2 -3.6 3.8 -5.4 7 -5.4s5.8 1.8 7 5.4"
    const val CHECK = "M5 12.5l4.5 4.5L19 7.5"
    const val PLUS = "M12 5v14M5 12h14"
    const val BACK = "M15 5l-7 7 7 7"
    const val CHEVRON = "M9 5l7 7 -7 7"
    const val BELL = "M6 8a6 6 0 0 1 12 0c0 7 3 8 3 8H3s3 -1 3 -8M10 20a2 2 0 0 0 4 0"
    const val CLOCK = "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0 -17zM12 7.5V12l3 2"
    const val FLAME = "M12 2.5c1 4 5 5.5 5 10a5 5 0 0 1 -10 0c0 -2.5 1.5 -3.5 2 -5.5c1 1.5 1.5 2 2.5 2.5C11.5 7 11 4.5 12 2.5z"
    const val CAMERA = "M4 8.5h3.2l1.8 -2.5h6l1.8 2.5H20v10.5H4zM12 10.6a3.2 3.2 0 1 0 0 6.4a3.2 3.2 0 1 0 0 -6.4z"
    const val UNDO = "M9 14L4 9l5 -5M4 9h10a6 6 0 0 1 0 12h-3"
    const val STAR = "M12 3.5l2.6 5.3l5.9 0.9l-4.3 4.1l1 5.8L12 16.9l-5.2 2.7l1 -5.8L3.5 9.7l5.9 -0.9z"
    const val HEART = "M12 20s-7 -4.4 -7 -10a4 4 0 0 1 7 -2.6A4 4 0 0 1 19 10c0 5.6 -7 10 -7 10z"
    const val BOOK = "M5 4.5h5.5a2 2 0 0 1 1.5 0.8a2 2 0 0 1 1.5 -0.8H19v14h-5.5a1.5 1.5 0 0 0 -1.5 1.2a1.5 1.5 0 0 0 -1.5 -1.2H5zM12 5.3v14"
    const val WALK = "M13 4.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0 -3zM10 21l2 -6l2.5 2.5V21M8 12l2.5 -3.5h3l2 3l2.5 1M10.5 8.5L9 14"
    const val NOTE = "M4 20h4L19 9l-4 -4L4 16zM13.5 6.5l4 4"
    const val CALENDAR = "M4 6.5h16V20H4zM4 10.5h16M8.5 4v4M15.5 4v4"
    const val TODO = "M4 6.5l1.5 1.5l3 -3M11 7h9M4 12.5l1.5 1.5l3 -3M11 13h9M11 19h9M5 19h2"
    const val FLAG = "M6 21V4h11l-2 4l2 4H6"
    const val ALARM = "M12 6.5a7 7 0 1 0 0 14a7 7 0 1 0 0 -14zM12 10v3.5l2 1.5M5 4.5l-2 2M19 4.5l2 2"
    const val TRASH = "M5 7h14M10 7V5h4v2M7 7l1 13h8l1 -13"
    const val SPARK = "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8 -5.2L5 10l5.2 -1.8zM18.5 15.5l0.7 1.8l1.8 0.7l-1.8 0.7l-0.7 1.8l-0.7 -1.8l-1.8 -0.7l1.8 -0.7z"
    const val CLOSE = "M6 6l12 12M18 6L6 18"
    const val MINUS = "M5 12h14"

    /** Icons offered for custom check-in items, by key. */
    val choices: Map<String, String> = linkedMapOf(
        "sun" to SUN, "moon" to MOON, "bowl" to BOWL, "drop" to DROP, "leaf" to LEAF,
        "brush" to BRUSH, "mood" to MOOD, "pill" to PILL, "fruit" to FRUIT, "scale" to SCALE,
        "walk" to WALK, "book" to BOOK, "heart" to HEART, "star" to STAR, "bell" to BELL, "note" to NOTE,
    )

    fun byKey(key: String): String = choices[key] ?: STAR
}

/**
 * A group the user turns on or off in "我的". Turning on "一日三餐" enables
 * all three meal items, for example.
 */
data class HabitGroup(
    val id: String,
    val label: String,
    val sub: String,
    val category: Category,
    val icon: String,
    val defaultOn: Boolean,
)

/** One row on the 今天 screen, with a reminder time. */
data class DailyItem(
    val id: String,
    val groupId: String,
    val label: String,
    val hint: String,
    val defaultTime: LocalTime,
    val category: Category,
    val icon: String,
)

object Habits {
    const val WATER = "water"
    const val GUT = "gut"

    val groups = listOf(
        HabitGroup("sleep", "起床 · 睡觉", "记录作息，自动算睡眠时长", Category.Sleep, IconPaths.MOON, true),
        HabitGroup("meal", "一日三餐", "到点提醒，按时吃饭", Category.Meal, IconPaths.BOWL, true),
        HabitGroup(WATER, "饮水", "每 1.5 小时提醒一次", Category.Water, IconPaths.DROP, true),
        HabitGroup(GUT, "肠道通畅", "记录排便和性状", Category.Gut, IconPaths.LEAF, true),
        HabitGroup("wash", "洗漱", "早上刷牙洗脸", Category.Wash, IconPaths.BRUSH, true),
        HabitGroup("mood", "心情", "一天一次，记下今天的状态", Category.Mood, IconPaths.MOOD, false),
        HabitGroup("med", "吃药 / 钙片", "按医嘱设置时间", Category.Med, IconPaths.PILL, false),
        HabitGroup("sun", "晒太阳", "帮助补充维生素 D", Category.Sun, IconPaths.SUN, false),
        HabitGroup("fruit", "水果蔬菜", "今天吃够了吗", Category.Fruit, IconPaths.FRUIT, false),
        HabitGroup("weight", "体重", "每周称一次就好", Category.Weight, IconPaths.SCALE, false),
    )

    val items = listOf(
        DailyItem("wake", "sleep", "起床", "新的一天开始了", LocalTime.of(7, 0), Category.Sleep, IconPaths.SUN),
        DailyItem("wash", "wash", "洗漱", "刷牙洗脸", LocalTime.of(7, 15), Category.Wash, IconPaths.BRUSH),
        DailyItem("breakfast", "meal", "早饭", "早饭要吃好", LocalTime.of(7, 30), Category.Meal, IconPaths.BOWL),
        DailyItem("med", "med", "吃药", "按医嘱服用", LocalTime.of(8, 0), Category.Med, IconPaths.PILL),
        DailyItem("weight", "weight", "称体重", "空腹称最准", LocalTime.of(8, 10), Category.Weight, IconPaths.SCALE),
        DailyItem(GUT, GUT, "肠道通畅", "今天排便了吗", LocalTime.of(9, 0), Category.Gut, IconPaths.LEAF),
        DailyItem("sun", "sun", "晒太阳", "晒 15 分钟就好", LocalTime.of(10, 0), Category.Sun, IconPaths.SUN),
        DailyItem("lunch", "meal", "午饭", "记得吃点蔬菜", LocalTime.of(12, 0), Category.Meal, IconPaths.BOWL),
        DailyItem("fruit", "fruit", "水果蔬菜", "今天吃够了吗", LocalTime.of(16, 0), Category.Fruit, IconPaths.FRUIT),
        DailyItem("dinner", "meal", "晚饭", "清淡一点", LocalTime.of(18, 0), Category.Meal, IconPaths.BOWL),
        DailyItem("mood", "mood", "心情", "今天感觉怎么样", LocalTime.of(20, 0), Category.Mood, IconPaths.MOOD),
        DailyItem("sleep", "sleep", "睡觉", "睡前少喝水", LocalTime.of(21, 30), Category.Sleep, IconPaths.MOON),
    )

    val gutOptions = listOf("顺畅", "偏干", "偏稀")
    val moodOptions = listOf("开心", "还行", "不太好")

    val meals = setOf("breakfast", "lunch", "dinner")

    /** Quick picks per meal; anything else goes in the free-text note. */
    val mealFoods: Map<String, List<String>> = mapOf(
        "breakfast" to listOf("粥", "包子", "鸡蛋", "牛奶", "豆浆", "面包", "面条", "水果"),
        "lunch" to listOf("米饭", "面食", "青菜", "肉", "鱼虾", "豆腐", "汤", "水果"),
        "dinner" to listOf("米饭", "粥", "面食", "青菜", "肉", "鱼虾", "豆腐", "汤"),
    )

    /** How much was eaten; stored as value 1..3, 0 means not said. */
    val portions = listOf("吃得少", "刚刚好", "吃撑了")

    /** Mood is a 0..150 level; past 100 is the "super happy" easter egg. */
    const val MOOD_MAX = 150

    fun moodLabel(v: Int): String = when {
        v < 0 -> "拖动记录心情"
        v > 100 -> "超级开心！"
        v >= 80 -> "开心"
        v >= 60 -> "不错"
        v >= 40 -> "平静"
        v >= 20 -> "有点低落"
        else -> "很低落"
    }

    /** Water reminders fire at these times until the day's goal is reached. */
    val waterSlots: List<LocalTime> = (0 until 8).map { LocalTime.of(8, 30).plusMinutes(90L * it) }

    private val reminderTitles = mapOf(
        "wake" to "早上好，该起床啦",
        "wash" to "该洗漱啦",
        "breakfast" to "该吃早饭啦",
        "med" to "该吃药啦",
        "weight" to "该称体重啦",
        GUT to "今天肠道通畅吗",
        "sun" to "出去晒晒太阳吧",
        "lunch" to "该吃午饭啦",
        "fruit" to "今天吃水果蔬菜了吗",
        "dinner" to "该吃晚饭啦",
        "mood" to "今天心情怎么样",
        "sleep" to "该准备睡觉啦",
    )

    fun reminderTitle(h: Habit): String =
        if (h.builtIn && h.id in reminderTitles) reminderTitles.getValue(h.id) else "到点啦：${h.name}"

    fun group(id: String) = groups.first { it.id == id }
    fun item(id: String) = items.firstOrNull { it.id == id }
    val defaultEnabled: Set<String> = groups.filter { it.defaultOn }.map { it.id }.toSet()
}

/** What was eaten at a meal, kept in the check-in's note as "foods;;text". */
data class MealNote(val foods: List<String> = emptyList(), val text: String = "") {
    fun encode(): String? = if (foods.isEmpty() && text.isBlank()) null else foods.joinToString("、") + ";;" + text.trim()

    fun summary(): String = (foods + listOfNotNull(text.trim().ifEmpty { null })).joinToString("、")

    companion object {
        fun decode(note: String?): MealNote {
            if (note.isNullOrEmpty()) return MealNote()
            val parts = note.split(";;", limit = 2)
            return MealNote(parts[0].split("、").filter { it.isNotBlank() }, parts.getOrElse(1) { "" })
        }
    }
}
