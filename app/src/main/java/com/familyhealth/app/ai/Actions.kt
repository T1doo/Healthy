package com.familyhealth.app.ai

import android.content.Context
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Days
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Remind
import com.familyhealth.app.reminder.Reminders
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

/**
 * 豚豚's answers can end with a ```actions block (things it offers to create) and a [[sticker:id]] line.
 * This splits an answer into what to show, the offered actions and the sticker.
 */
object Reply {
    data class Parsed(val text: String, val actions: JSONArray, val sticker: String?)

    private val actionsBlock = Regex("```actions\\s*([\\s\\S]*?)(```|$)")
    private val stickerToken = Regex("\\[\\[sticker:([a-z]+)]]")

    fun parse(raw: String): Parsed {
        val m = actionsBlock.find(raw)
        val actions = JSONArray()
        m?.groupValues?.get(1)?.let { body ->
            val arr = runCatching { JSONArray(body.trim()) }.getOrNull()
            if (arr != null) for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                if (Action.kinds.contains(a.optString("type"))) actions.put(a.put("state", Action.PENDING))
            }
        }
        val sticker = stickerToken.find(raw)?.groupValues?.get(1)
        return Parsed(visible(raw), actions, sticker)
    }

    /** The text to show, also while it is still streaming in: no actions block, no sticker token. */
    fun visible(raw: String): String {
        var t = raw
        val start = t.indexOf("```")
        if (start >= 0) t = t.substring(0, start)
        t = t.replace(stickerToken, "")
        // Hide a sticker token that is only half typed so far.
        val half = t.lastIndexOf("[[")
        if (half >= 0 && !t.substring(half).contains("]]")) t = t.substring(0, half)
        return t.trim()
    }
}

/** One thing 豚豚 offered to create, shown as a card the person confirms. */
object Action {
    const val PENDING = "pending"
    const val DONE = "done"
    const val DISMISSED = "dismissed"
    val kinds = setOf("todo", "event", "habit", "note", "water")

    data class Look(val label: String, val title: String, val detail: String, val category: Category, val icon: String)

    fun look(a: JSONObject): Look {
        val date = a.optString("date").takeIf { it.isNotBlank() }?.let(::dateLabel)
        val time = a.optString("time").takeIf { it.isNotBlank() }
        val ring = when (a.optString("remind")) { "ring" -> "响铃提醒"; "notify" -> "通知提醒"; else -> null }
        return when (a.optString("type")) {
            "todo" -> Look("待办", a.optString("title"), listOfNotNull(date, time, ring, if (a.optBoolean("important")) "重要" else null).joinToString(" · ").ifEmpty { "随时完成" }, Category.Med, IconPaths.TODO)
            "event" -> Look("日程", a.optString("title"), listOfNotNull(date ?: "今天", time, ring).joinToString(" · "), Category.Sleep, IconPaths.CALENDAR)
            "habit" -> {
                val times = a.optJSONArray("times")?.let { t -> (0 until t.length()).map { t.optString(it) } }.orEmpty()
                Look("每日打卡", a.optString("name"), listOfNotNull(daysLabel(a.optJSONArray("days")), times.joinToString("、").ifEmpty { null }, ring).joinToString(" · "), category(a.optString("category")).let { it }, IconPaths.byKey(iconOf(category(a.optString("category")))))
            }
            "note" -> Look("记一笔 · " + a.optString("tag", "随手记").ifEmpty { "随手记" }, a.optString("text"), date ?: "今天", Entry.tagCategory(a.optString("tag")), IconPaths.NOTE)
            "water" -> Look("喝水", "${a.optInt("ml")} ml", "记到今天", Category.Water, IconPaths.DROP)
            else -> Look("", "", "", Category.Med, IconPaths.STAR)
        }
    }

    /** Creates the record and returns a short confirmation, or throws when the action is incomplete. */
    suspend fun run(c: AppContainer, context: Context, a: JSONObject): String {
        val today = LocalDate.now()
        when (a.optString("type")) {
            "todo" -> {
                val title = a.optString("title").trim().ifEmpty { error("缺少标题") }
                val date = parseDate(a.optString("date"))
                val minute = if (date == null) null else minuteOf(a.optString("time"))
                c.plan.saveEntry(
                    Entry(
                        kind = Entry.TODO, date = date?.toString().orEmpty(), minute = minute, title = title.take(60),
                        important = a.optBoolean("important"), remind = if (minute == null) Remind.OFF else remindOf(a.optString("remind")),
                    ),
                )
            }
            "event" -> {
                val title = a.optString("title").trim().ifEmpty { error("缺少标题") }
                val minute = minuteOf(a.optString("time"))
                c.plan.saveEntry(
                    Entry(
                        kind = Entry.EVENT, date = (parseDate(a.optString("date")) ?: today).toString(), minute = minute,
                        title = title.take(60), remind = if (minute == null) Remind.OFF else remindOf(a.optString("remind").ifEmpty { "notify" }),
                    ),
                )
            }
            "habit" -> {
                val name = a.optString("name").trim().ifEmpty { error("缺少名字") }
                val cat = category(a.optString("category"))
                val times = a.optJSONArray("times")?.let { t -> (0 until t.length()).mapNotNull { minuteOf(t.optString(it)) } }.orEmpty()
                    .sorted().joinToString(",") { "%02d:%02d".format(it / 60, it % 60) }
                c.plan.saveHabit(
                    Habit(
                        id = "c" + System.currentTimeMillis().toString(36), name = name.take(20), icon = iconOf(cat), color = cat.name,
                        detail = when (cat) { Category.Mood -> Detail.MOOD; Category.Meal -> Detail.MEAL; else -> Detail.NONE },
                        days = daysMask(a.optJSONArray("days")), times = times,
                        remind = if (times.isEmpty()) Remind.OFF else remindOf(a.optString("remind").ifEmpty { "notify" }),
                        prompt = a.optString("prompt").take(30), sort = 0,
                    ),
                )
            }
            "note" -> {
                val text = a.optString("text").trim().ifEmpty { error("没有内容") }
                val tag = a.optString("tag").takeIf { t -> Entry.noteTags.any { it.first == t } } ?: "随手记"
                c.plan.saveEntry(
                    Entry(kind = Entry.NOTE, date = (parseDate(a.optString("date")) ?: today).toString(), title = text.lineSequence().first().take(40), body = text, tag = tag),
                )
            }
            "water" -> {
                val ml = a.optInt("ml").takeIf { it in 1..3000 } ?: error("水量不对")
                c.repository.addWater(today, ml)
            }
            else -> error("看不懂这个操作")
        }
        if (a.optString("type") in setOf("todo", "event", "habit")) Reminders.rescheduleAll(context.applicationContext)
        return "已添加"
    }

    private fun error(msg: String): Nothing = throw IllegalArgumentException(msg)

    private fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()

    private fun minuteOf(s: String): Int? = runCatching { LocalTime.parse(s.trim().padStart(5, '0')) }.getOrNull()?.let { it.hour * 60 + it.minute }

    private fun remindOf(s: String) = when (s) { "ring" -> Remind.RING; "notify" -> Remind.NOTIFY; else -> Remind.OFF }

    private fun category(s: String): Category = runCatching { Category.valueOf(s.replaceFirstChar { it.uppercase() }) }.getOrDefault(Category.Med)

    private fun iconOf(c: Category) = when (c) {
        Category.Sleep -> "moon"; Category.Meal -> "bowl"; Category.Water -> "drop"; Category.Gut -> "leaf"
        Category.Wash -> "brush"; Category.Mood -> "mood"; Category.Med -> "pill"; Category.Sun -> "sun"
        Category.Fruit -> "fruit"; Category.Weight -> "scale"
    }

    private fun daysMask(arr: JSONArray?): Int {
        if (arr == null || arr.length() == 0) return Days.EVERY
        var mask = 0
        for (i in 0 until arr.length()) arr.optInt(i).takeIf { it in 1..7 }?.let { mask = mask or (1 shl (it - 1)) }
        return if (mask == 0) Days.EVERY else mask
    }

    private fun daysLabel(arr: JSONArray?): String = Days.label(daysMask(arr))

    private fun dateLabel(s: String): String {
        val d = parseDate(s) ?: return s
        val today = LocalDate.now()
        return when (d) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            today.plusDays(2) -> "后天"
            else -> "${d.monthValue}月${d.dayOfMonth}日"
        }
    }
}
