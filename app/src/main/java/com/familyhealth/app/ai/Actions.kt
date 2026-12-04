package com.familyhealth.app.ai

import android.content.Context
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Days
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.FontSize
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.MealNote
import com.familyhealth.app.data.Remind
import com.familyhealth.app.data.SyncJson
import com.familyhealth.app.reminder.Reminders
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

/**
 * 豚豚's answers can end with a ```actions block (things it offers to do) and a [[sticker:id]] line.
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
                val type = a.optString("type")
                if (type == Action.NUTRITION) actions.put(a.put("state", Action.INFO))
                else if (Action.kinds.contains(type)) actions.put(a.put("state", Action.PENDING))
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

/**
 * One thing 豚豚 offered to do, shown as a card the person confirms, edits or undoes.
 * Each action that ran keeps an "undo" object describing how to put things back.
 */
object Action {
    const val PENDING = "pending"
    const val DONE = "done"
    const val DISMISSED = "dismissed"
    const val UNDONE = "undone"
    /** A card that only shows something (the photo's nutrition estimate); nothing to confirm. */
    const val INFO = "info"
    const val NUTRITION = "nutrition"

    /**
     * Simple records 豚豚 writes straight away (Tido, 2026-12-04): the card then shows 已记下 with 撤销.
     * To-dos, reminders, deletions, settings and family messages still wait for 确认.
     */
    val AUTO = setOf("checkin", "water", "note")

    val kinds = setOf(
        "todo", "todo_update", "todo_delete", "event", "habit", "habit_update", "habit_delete",
        "checkin", "water", "note", "diary", "settings", "family_message",
    )

    data class Look(val label: String, val title: String, val detail: String, val category: Category, val icon: String)

    /** The fields a person can change on the card before confirming, with their labels. */
    fun editable(a: JSONObject): List<Pair<String, String>> = when (a.optString("type")) {
        "todo", "event" -> listOf("title" to "内容", "date" to "日期 (yyyy-MM-dd)", "time" to "时间 (HH:mm)")
        "todo_update" -> listOf("title" to "内容", "date" to "日期 (yyyy-MM-dd)", "time" to "时间 (HH:mm)")
        "habit", "habit_update" -> listOf("name" to "名字", "times" to "提醒时间，用逗号分开", "every" to "或每隔几分钟提醒")
        "checkin" -> listOf("foods" to "吃了什么，用顿号分开", "note" to "备注", "value" to "心情 0-150（100 是开心）")
        "water" -> listOf("ml" to "毫升")
        "note", "diary", "family_message" -> listOf("text" to "内容")
        else -> emptyList()
    }.filter { (k, _) -> a.has(k) || k in setOf("title", "text", "name", "date", "time", "ml") }

    fun field(a: JSONObject, key: String): String = when (val v = a.opt(key)) {
        is JSONArray -> (0 until v.length()).joinToString(if (key == "foods") "、" else ",") { v.optString(it) }
        null, JSONObject.NULL -> ""
        else -> v.toString()
    }

    fun setField(a: JSONObject, key: String, value: String) {
        when (key) {
            "times" -> a.put(key, JSONArray(value.split(',', '，', ' ').map { it.trim() }.filter { it.isNotEmpty() }))
            "foods" -> a.put(key, JSONArray(value.split('、', ',', '，').map { it.trim() }.filter { it.isNotEmpty() }))
            "ml", "every", "value" -> value.trim().toIntOrNull()?.let { a.put(key, it) } ?: a.remove(key)
            else -> a.put(key, value.trim())
        }
    }

    suspend fun look(c: AppContainer, a: JSONObject): Look {
        val habit = (a.optString("id").ifEmpty { a.optString("habit_id") }).takeIf { it.isNotEmpty() }?.let { c.plan.habit(it) }
        return look(a, habit)
    }

    fun look(a: JSONObject, habit: Habit? = null): Look {
        val date = a.optString("date").takeIf { it.isNotBlank() }?.let(::dateLabel)
        val time = a.optString("time").takeIf { it.isNotBlank() }
        val ring = when (a.optString("remind")) { "ring" -> "响铃提醒"; "notify" -> "通知提醒"; "none" -> "不提醒"; else -> null }
        val hName = habit?.name ?: a.optString("name").ifEmpty { "打卡" }
        val hCat = habit?.category ?: category(a.optString("category"))
        return when (a.optString("type")) {
            "todo" -> Look("新待办", a.optString("title"), listOfNotNull(date, time, ring, if (a.optBoolean("important")) "重要" else null).joinToString(" · ").ifEmpty { "随时完成" }, Category.Meal, IconPaths.TODO)
            "todo_update" -> Look(
                if (a.optBoolean("done")) "完成待办" else "修改待办",
                a.optString("title").ifEmpty { a.optString("old_title") },
                listOfNotNull(date, time, ring).joinToString(" · ").ifEmpty { if (a.optBoolean("done")) "勾掉" else "" },
                Category.Meal, IconPaths.TODO,
            )
            "todo_delete" -> Look("删除待办", a.optString("title").ifEmpty { a.optString("old_title") }, "删掉这条待办", Category.Weight, IconPaths.TRASH)
            "event" -> Look("新日程", a.optString("title"), listOfNotNull(date ?: "今天", time, ring).joinToString(" · "), Category.Water, IconPaths.CALENDAR)
            "habit" -> Look("新打卡项目", a.optString("name"), habitDetail(a, ring), hCat, IconPaths.byKey(iconOf(hCat)))
            "habit_update" -> Look("修改打卡", hName, habitDetail(a, ring).ifEmpty { if (a.has("enabled")) if (a.optBoolean("enabled")) "打开" else "关掉" else "" }, hCat, habit?.iconPath ?: IconPaths.STAR)
            "habit_delete" -> Look("删除打卡项目", hName, "连同提醒一起删掉", Category.Weight, IconPaths.TRASH)
            "checkin" -> {
                val foods = field(a, "foods")
                val detail = listOfNotNull(
                    foods.ifEmpty { null },
                    a.optString("note").ifEmpty { null },
                    if (a.has("value")) "心情 ${a.optInt("value")}%" else null,
                ).joinToString(" · ").ifEmpty { "记到今天" }
                Look("打卡", hName, detail, hCat, habit?.iconPath ?: IconPaths.CHECK)
            }
            "note" -> Look("记一笔 · " + a.optString("tag", "随手记").ifEmpty { "随手记" }, a.optString("text"), date ?: "今天", Entry.tagCategory(a.optString("tag")), IconPaths.NOTE)
            "diary" -> Look("今日日记", a.optString("text"), date ?: "今天", Category.Sleep, IconPaths.BOOK)
            "water" -> Look("喝水", "${a.optInt("ml")} ml", "记到今天", Category.Water, IconPaths.DROP)
            "settings" -> Look("改设置", settingsTitle(a), "", Category.Sun, IconPaths.BELL)
            "family_message" -> Look("发到家庭群", a.optString("text"), "家人都能看到", Category.Water, IconPaths.FAMILY)
            else -> Look("", "", "", Category.Med, IconPaths.STAR)
        }
    }

    private fun habitDetail(a: JSONObject, ring: String?): String {
        val times = a.optJSONArray("times")?.let { t -> (0 until t.length()).map { t.optString(it) } }.orEmpty()
        val every = a.optInt("every")
        return listOfNotNull(
            if (a.has("days")) daysLabel(a.optJSONArray("days")) else null,
            if (every > 0) "每 ${com.familyhealth.app.ui.settings.intervalLabel(every)}" else times.joinToString("、").ifEmpty { null },
            ring,
        ).joinToString(" · ")
    }

    private fun settingsTitle(a: JSONObject): String = buildList {
        if (a.has("reminders_on")) add(if (a.optBoolean("reminders_on")) "打开所有提醒" else "暂停所有提醒")
        if (a.has("default_remind")) add("默认" + if (a.optString("default_remind") == "ring") "响铃" else "通知")
        if (a.has("quiet_on")) add(if (a.optBoolean("quiet_on")) "免打扰 ${a.optString("quiet_from", "22:00")}–${a.optString("quiet_to", "07:00")}" else "关掉免打扰")
        if (a.has("water_goal_ml")) add("喝水目标 ${a.optInt("water_goal_ml")} ml")
        if (a.has("font")) add("字体" + when (a.optString("font")) { "large" -> "大"; "xlarge" -> "特大"; else -> "标准" })
    }.joinToString("，").ifEmpty { "设置" }

    /**
     * Does the action and returns how to undo it (stored on the card), or throws with a short
     * reason when the action is incomplete.
     */
    suspend fun run(c: AppContainer, context: Context, a: JSONObject): JSONObject {
        val today = LocalDate.now()
        val defaultRemind = c.settings.current().defaultRemind
        val undo: JSONObject = when (a.optString("type")) {
            "todo" -> {
                val title = a.optString("title").trim().ifEmpty { error("缺少内容") }
                val date = parseDate(a.optString("date"))
                val minute = if (date == null) null else minuteOf(a.optString("time"))
                val e = Entry(
                    kind = Entry.TODO, date = date?.toString().orEmpty(), minute = minute, title = title.take(60),
                    important = a.optBoolean("important"),
                    remind = if (minute == null) Remind.OFF else remindOf(a.optString("remind"), defaultRemind),
                )
                c.plan.saveEntry(e)
                JSONObject().put("kind", "entry_delete").put("uid", e.uid)
            }
            "event" -> {
                val title = a.optString("title").trim().ifEmpty { error("缺少内容") }
                val minute = minuteOf(a.optString("time"))
                val e = Entry(
                    kind = Entry.EVENT, date = (parseDate(a.optString("date")) ?: today).toString(), minute = minute,
                    title = title.take(60), remind = if (minute == null) Remind.OFF else remindOf(a.optString("remind"), defaultRemind),
                )
                c.plan.saveEntry(e)
                JSONObject().put("kind", "entry_delete").put("uid", e.uid)
            }
            "todo_update" -> {
                val old = c.plan.entryByUid(a.optString("id")) ?: error("找不到这条待办")
                var e = old
                if (a.has("title") && a.optString("title").isNotBlank()) e = e.copy(title = a.optString("title").take(60))
                if (a.has("date")) e = e.copy(date = parseDate(a.optString("date"))?.toString().orEmpty())
                if (a.has("time")) e = e.copy(minute = minuteOf(a.optString("time")))
                if (a.has("remind")) e = e.copy(remind = remindOf(a.optString("remind"), defaultRemind))
                else if (a.has("time") && e.minute != null && e.remind == Remind.OFF) e = e.copy(remind = defaultRemind)
                if (a.has("done")) e = e.copy(done = a.optBoolean("done"))
                if (a.has("important")) e = e.copy(important = a.optBoolean("important"))
                c.plan.saveEntry(e)
                JSONObject().put("kind", "entry_restore").put("entry", SyncJson.entry(old)).put("uid", old.uid).put("id", old.id)
            }
            "todo_delete" -> {
                val old = c.plan.entryByUid(a.optString("id")) ?: error("找不到这条待办")
                c.plan.deleteEntry(old.id)
                JSONObject().put("kind", "entry_restore").put("entry", SyncJson.entry(old)).put("uid", old.uid).put("id", 0)
            }
            "habit" -> {
                val name = a.optString("name").trim().ifEmpty { error("缺少名字") }
                val cat = category(a.optString("category"))
                val times = timesOf(a.optJSONArray("times"))
                val every = a.optInt("every").coerceIn(0, 600)
                val h = Habit(
                    id = "c" + System.currentTimeMillis().toString(36), name = name.take(20), icon = iconOf(cat), color = cat.name,
                    detail = when (cat) { Category.Mood -> Detail.MOOD; Category.Meal -> Detail.MEAL; else -> Detail.NONE },
                    days = daysMask(a.optJSONArray("days")), times = times, every = every,
                    fromMin = minuteOf(a.optString("from")) ?: 8 * 60, toMin = minuteOf(a.optString("to")) ?: 21 * 60,
                    remind = if (times.isEmpty() && every == 0) Remind.OFF else remindOf(a.optString("remind"), defaultRemind),
                    prompt = a.optString("prompt").take(30), sort = 0,
                )
                c.plan.saveHabit(h)
                JSONObject().put("kind", "habit_delete").put("id", h.id)
            }
            "habit_update" -> {
                val old = c.plan.habit(a.optString("id")) ?: error("找不到这个打卡项目")
                var h = old
                if (a.optString("name").isNotBlank()) h = h.copy(name = a.optString("name").take(20))
                if (a.has("times")) h = h.copy(times = timesOf(a.optJSONArray("times")), every = 0)
                if (a.has("every")) h = h.copy(every = a.optInt("every").coerceIn(0, 600))
                if (a.has("from")) minuteOf(a.optString("from"))?.let { h = h.copy(fromMin = it) }
                if (a.has("to")) minuteOf(a.optString("to"))?.let { h = h.copy(toMin = it) }
                if (a.has("days")) h = h.copy(days = daysMask(a.optJSONArray("days")))
                if (a.has("remind")) h = h.copy(remind = remindOf(a.optString("remind"), defaultRemind))
                else if ((a.has("times") || a.has("every")) && h.remind == Remind.OFF) h = h.copy(remind = defaultRemind)
                if (a.has("enabled")) h = h.copy(enabled = a.optBoolean("enabled"))
                if (a.has("target")) h = h.copy(target = a.optInt("target").coerceIn(1, 12))
                c.plan.saveHabit(h)
                JSONObject().put("kind", "habit_restore").put("habit", SyncJson.habit(old))
            }
            "habit_delete" -> {
                val old = c.plan.habit(a.optString("id")) ?: error("找不到这个打卡项目")
                if (old.builtIn) {
                    // Built-in items are switched off rather than deleted, so they can come back.
                    c.plan.setHabitEnabled(old.id, false)
                } else c.plan.deleteHabit(old.id)
                JSONObject().put("kind", "habit_restore").put("habit", SyncJson.habit(old))
            }
            "checkin" -> {
                val h = c.plan.habit(a.optString("habit_id").ifEmpty { a.optString("id") }) ?: error("找不到这个打卡项目")
                val date = parseDate(a.optString("date")) ?: today
                val before = c.repository.countOn(date, h.id)
                val value = when (h.detail) {
                    Detail.MOOD -> a.optInt("value", 70).coerceIn(0, Habits.MOOD_MAX)
                    Detail.GUT -> a.optInt("value", 0).coerceIn(0, 2)
                    else -> 0
                }
                val note = when (h.detail) {
                    Detail.MEAL -> MealNote(
                        a.optJSONArray("foods")?.let { f -> (0 until f.length()).map { f.optString(it) } }.orEmpty().filter { it.isNotBlank() },
                        a.optString("note"),
                    ).encode()
                    else -> a.optString("note").ifBlank { null }
                }
                if (h.target > 1) c.repository.addOne(date, h.id, value) else c.repository.checkIn(date, h.id, value)
                if (note != null || value != 0) c.repository.updateDetail(date, h.id, value, note)
                Reminders.dismissHabit(context, h.id)
                JSONObject().put("kind", "checkin_undo").put("habit", h.id).put("date", date.toString()).put("multi", h.target > 1).put("before", before)
            }
            "water" -> {
                val ml = a.optInt("ml").takeIf { it in 1..3000 } ?: error("水量不对")
                c.repository.addWater(today, ml)
                Reminders.dismiss(context, Habits.WATER)
                JSONObject().put("kind", "water_undo").put("date", today.toString())
            }
            "note" -> {
                val text = a.optString("text").trim().ifEmpty { error("没有内容") }
                val tag = a.optString("tag").takeIf { t -> Entry.noteTags.any { it.first == t } } ?: "随手记"
                val e = Entry(kind = Entry.NOTE, date = (parseDate(a.optString("date")) ?: today).toString(), title = text.lineSequence().first().take(40), body = text, tag = tag)
                c.plan.saveEntry(e)
                JSONObject().put("kind", "entry_delete").put("uid", e.uid)
            }
            "diary" -> {
                val text = a.optString("text").trim().ifEmpty { error("没有内容") }
                val date = parseDate(a.optString("date")) ?: today
                // One diary page a day: replace the old one, and remember it for undo.
                val old = c.plan.entries(date, date).first()
                    .firstOrNull { it.kind == Entry.NOTE && it.tag == Entry.DIARY }
                val e = (old ?: Entry(kind = Entry.NOTE, date = date.toString(), title = "", tag = Entry.DIARY))
                    .copy(title = text.lineSequence().first().take(40), body = text)
                c.plan.saveEntry(e)
                if (old != null) JSONObject().put("kind", "entry_restore").put("entry", SyncJson.entry(old)).put("uid", old.uid).put("id", old.id)
                else JSONObject().put("kind", "entry_delete").put("uid", e.uid)
            }
            "settings" -> {
                val s = c.settings.current()
                val prev = JSONObject()
                    .put("reminders_on", s.remindersOn).put("default_remind", s.defaultRemind)
                    .put("quiet_on", s.quietOn).put("quiet_from", s.quietFrom).put("quiet_to", s.quietTo)
                    .put("water_goal_ml", s.waterGoalMl).put("font", s.fontSize.name)
                if (a.has("reminders_on")) c.settings.setRemindersOn(a.optBoolean("reminders_on"))
                if (a.has("default_remind")) c.settings.setDefaultRemind(remindOf(a.optString("default_remind"), Remind.NOTIFY))
                if (a.has("quiet_on") || a.has("quiet_from") || a.has("quiet_to")) c.settings.setQuiet(
                    a.optBoolean("quiet_on", true),
                    minuteOf(a.optString("quiet_from")) ?: s.quietFrom,
                    minuteOf(a.optString("quiet_to")) ?: s.quietTo,
                )
                if (a.has("water_goal_ml")) c.settings.setWaterGoal(a.optInt("water_goal_ml", s.waterGoalMl))
                if (a.has("font")) c.settings.setFontSize(when (a.optString("font")) { "large" -> FontSize.Large; "xlarge" -> FontSize.ExtraLarge; else -> FontSize.Normal })
                JSONObject().put("kind", "settings_restore").put("prev", prev)
            }
            "family_message" -> {
                val text = a.optString("text").trim().ifEmpty { error("没有内容") }
                if (c.cloud.userId == null) error("要先登录、加入家庭")
                val m = c.cloud.sendText(text.take(1000))
                JSONObject().put("kind", "message_recall").put("id", m.id)
            }
            else -> error("看不懂这个操作")
        }
        Reminders.rescheduleAll(context.applicationContext)
        return undo
    }

    /** Puts things back the way they were before the action ran. */
    suspend fun undo(c: AppContainer, context: Context, u: JSONObject) {
        when (u.optString("kind")) {
            "entry_delete" -> c.plan.entryByUid(u.optString("uid"))?.let { c.plan.deleteEntry(it.id) }
            "entry_restore" -> {
                val uid = u.optString("uid")
                val existing = c.plan.entryByUid(uid)
                val e = SyncJson.entry(uid, u.getJSONObject("entry"), System.currentTimeMillis(), existing?.id ?: 0L)
                c.db.sync().forget("entries", uid)
                c.plan.restoreEntry(e)
            }
            "habit_delete" -> c.plan.deleteHabit(u.optString("id"))
            "habit_restore" -> {
                val o = u.getJSONObject("habit")
                val h = SyncJson.habit(o, System.currentTimeMillis(), c.plan.habit(o.optString("id"))?.ringtone)
                c.db.sync().forget("habits", h.id)
                c.plan.saveHabit(h)
            }
            "checkin_undo" -> {
                val date = LocalDate.parse(u.optString("date"))
                val id = u.optString("habit")
                if (u.optBoolean("multi") || u.optInt("before") > 0) c.repository.undoLatest(date, id) else c.repository.undo(date, id)
            }
            "water_undo" -> c.repository.undoWater(LocalDate.parse(u.optString("date")))
            "settings_restore" -> {
                val p = u.getJSONObject("prev")
                c.settings.setRemindersOn(p.optBoolean("reminders_on", true))
                c.settings.setDefaultRemind(p.optInt("default_remind", Remind.NOTIFY))
                c.settings.setQuiet(p.optBoolean("quiet_on"), p.optInt("quiet_from", 22 * 60), p.optInt("quiet_to", 7 * 60))
                c.settings.setWaterGoal(p.optInt("water_goal_ml", 1500))
                c.settings.setFontSize(FontSize.entries.firstOrNull { it.name == p.optString("font") } ?: FontSize.Normal)
            }
            "message_recall" -> c.cloud.recall(u.optLong("id"))
        }
        Reminders.rescheduleAll(context.applicationContext)
    }

    /**
     * What 豚豚 needs to know to act on the app: every check-in item with its id and reminder,
     * open to-dos with their ids, and the reminder settings.
     */
    suspend fun appState(c: AppContainer): JSONObject {
        val s = c.settings.current()
        val today = LocalDate.now()
        val habits = JSONArray(c.plan.habitList().map { h ->
            JSONObject().put("id", h.id).put("name", h.name).put("category", h.color.lowercase()).put("enabled", h.enabled)
                .put("kind", h.detail).put("remind", com.familyhealth.app.ui.settings.reminderSummary(h))
                .put("done_today", c.repository.countOn(today, h.id)).put("target", h.target)
        })
        val todos = JSONArray(c.plan.openTodoList().sortedBy { it.date.ifEmpty { "9999" } }.take(40).map { e ->
            JSONObject().put("id", e.uid).put("title", e.title).put("date", e.date.ifEmpty { JSONObject.NULL })
                .put("time", e.time?.let { "%02d:%02d".format(it.hour, it.minute) } ?: JSONObject.NULL)
                .put("remind", when (e.remind) { Remind.RING -> "ring"; Remind.NOTIFY -> "notify"; else -> "none" })
        })
        return JSONObject()
            .put("habits", habits)
            .put("todos", todos)
            .put("water_today_ml", c.repository.waterMl(today))
            .put("settings", JSONObject()
                .put("reminders_on", s.remindersOn)
                .put("default_remind", if (s.defaultRemind == Remind.RING) "ring" else "notify")
                .put("quiet", if (s.quietOn) "%d:%02d-%d:%02d".format(s.quietFrom / 60, s.quietFrom % 60, s.quietTo / 60, s.quietTo % 60) else "off")
                .put("water_goal_ml", s.waterGoalMl).put("cup_ml", s.cupMl)
                .put("font", when (s.fontSize) { FontSize.Large -> "large"; FontSize.ExtraLarge -> "xlarge"; else -> "normal" }))
            .put("in_family", c.cloud.family.value is com.familyhealth.app.cloud.FamilyState.In)
            .put("auto_log", true)
    }

    private fun error(msg: String): Nothing = throw IllegalArgumentException(msg)

    private fun parseDate(s: String): LocalDate? = runCatching { LocalDate.parse(s.trim()) }.getOrNull()

    private fun minuteOf(s: String): Int? = runCatching { LocalTime.parse(s.trim().padStart(5, '0')) }.getOrNull()?.let { it.hour * 60 + it.minute }

    private fun timesOf(arr: JSONArray?): String =
        arr?.let { t -> (0 until t.length()).mapNotNull { minuteOf(t.optString(it)) } }.orEmpty()
            .distinct().sorted().joinToString(",") { "%02d:%02d".format(it / 60, it % 60) }

    private fun remindOf(s: String, default: Int) = when (s) { "ring" -> Remind.RING; "notify" -> Remind.NOTIFY; "none", "off" -> Remind.OFF; else -> default }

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
