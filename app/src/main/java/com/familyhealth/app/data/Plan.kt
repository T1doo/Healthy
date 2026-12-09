package com.familyhealth.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * A check-in task, built in or made by the user.
 *
 * @param detail what the check-in records besides "done": none, mood, meal, gut or water
 * @param target how many check-ins a day completes it
 * @param days weekdays it is due, bit 0 = Monday … bit 6 = Sunday
 * @param times reminder times, "07:00,12:30"
 * @param remind 0 off, 1 notification, 2 ring like an alarm
 * @param ringtone sound for ring mode; null means the phone's default alarm
 * @param prompt the question asked when checking in, e.g. "昨晚睡得怎么样？"
 */
@Entity(tableName = "habits")
data class Habit(
    @PrimaryKey val id: String,
    val name: String,
    val icon: String,
    val color: String,
    val detail: String = Detail.NONE,
    val target: Int = 1,
    val days: Int = Days.EVERY,
    val times: String = "",
    val remind: Int = Remind.NOTIFY,
    val ringtone: String? = null,
    val prompt: String = "",
    val builtIn: Boolean = false,
    val enabled: Boolean = true,
    val sort: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    /** Family members can see this item and its check-ins in 群空间. */
    @androidx.room.ColumnInfo(defaultValue = "1") val familyVisible: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "0") val updatedAt: Long = System.currentTimeMillis(),
    /** Reminder every this many minutes between [fromMin] and [toMin]; 0 means at the fixed [times]. */
    @androidx.room.ColumnInfo(defaultValue = "0") val every: Int = 0,
    @androidx.room.ColumnInfo(defaultValue = "480") val fromMin: Int = 8 * 60,
    @androidx.room.ColumnInfo(defaultValue = "1260") val toMin: Int = 21 * 60,
) {
    val usesInterval: Boolean get() = every > 0

    /** Reminder times of one day: the fixed times, or every [every] minutes from [fromMin] to [toMin]. */
    val reminderTimes: List<LocalTime>
        get() = if (!usesInterval) timeList
        else generateSequence(fromMin) { it + every }.takeWhile { it <= toMin && it < 24 * 60 }.take(48)
            .map { LocalTime.of(it / 60, it % 60) }.toList()

    val category: Category get() = runCatching { Category.valueOf(color) }.getOrDefault(Category.Med)
    val iconPath: String get() = IconPaths.byKey(icon)
    val timeList: List<LocalTime>
        get() = times.split(",").mapNotNull { t -> runCatching { LocalTime.parse(t.trim()) }.getOrNull() }.sorted()
    val firstTime: LocalTime? get() = timeList.firstOrNull()
    fun dueOn(date: LocalDate): Boolean = Days.has(days, date.dayOfWeek)
    val isWater: Boolean get() = detail == Detail.WATER
}

object Detail {
    const val NONE = "none"
    const val MOOD = "mood"
    const val MEAL = "meal"
    const val GUT = "gut"
    const val WATER = "water"

    /** Details that need an answer, so the check-in card opens right after checking. */
    val asks = setOf(MOOD, MEAL, GUT)
}

object Remind {
    const val OFF = 0
    const val NOTIFY = 1
    const val RING = 2
}

object Days {
    const val EVERY = 0b1111111
    const val WORKDAYS = 0b0011111
    const val WEEKEND = 0b1100000

    fun has(mask: Int, d: DayOfWeek) = mask and (1 shl (d.value - 1)) != 0
    fun toggle(mask: Int, d: DayOfWeek) = mask xor (1 shl (d.value - 1))

    fun label(mask: Int): String = when (mask) {
        EVERY -> "每天"
        WORKDAYS -> "工作日"
        WEEKEND -> "周末"
        0 -> "不重复"
        else -> "每周" + DayOfWeek.entries.filter { has(mask, it) }.joinToString("") { "一二三四五六日"[it.value - 1].toString() }
    }
}

/** A journal note, a to-do or a calendar event. */
@Entity(tableName = "entries", indices = [Index("date"), Index(value = ["uid"], unique = true)])
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    /** yyyy-MM-dd; empty for a to-do with no date. */
    val date: String,
    /** Minute of the day, or null for "any time". */
    val minute: Int? = null,
    val title: String,
    val body: String = "",
    val tag: String = "",
    val done: Boolean = false,
    val important: Boolean = false,
    val remind: Int = Remind.OFF,
    /** Minutes before [minute] to remind. */
    val lead: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val syncedAt: Long? = null,
    /** A to-do the family can see in 群空间. */
    @androidx.room.ColumnInfo(defaultValue = "0") val shared: Boolean = false,
    val uid: String? = Sync.newUid(),
    @androidx.room.ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "0") val updatedAt: Long = System.currentTimeMillis(),
) {
    val time: LocalTime? get() = minute?.let { LocalTime.of(it / 60, it % 60) }
    val localDate: LocalDate? get() = date.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) }

    companion object {
        const val NOTE = "note"
        const val TODO = "todo"
        const val EVENT = "event"

        /** Tags for journal notes, each with a color. */
        val noteTags: List<Pair<String, Category>> = listOf(
            "饮食" to Category.Meal, "睡眠" to Category.Sleep, "肠道" to Category.Gut,
            "身体" to Category.Weight, "心情" to Category.Mood, "随手记" to Category.Wash, DIARY to Category.Sleep,
        )

        /** Tag of the one diary page of a day; 豚豚 can write it from the day's records. */
        const val DIARY = "日记"

        fun tagCategory(tag: String): Category = noteTags.firstOrNull { it.first == tag }?.second ?: Category.Wash
    }
}

@Dao
interface HabitDao {
    @Query("SELECT * FROM habits ORDER BY sort, createdAt")
    fun observeAll(): Flow<List<Habit>>

    @Query("SELECT * FROM habits ORDER BY sort, createdAt")
    suspend fun all(): List<Habit>

    @Query("SELECT * FROM habits WHERE id = :id")
    suspend fun get(id: String): Habit?

    @Query("SELECT COUNT(*) FROM habits")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(habit: Habit)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(habits: List<Habit>)

    @Query("INSERT OR REPLACE INTO tombstones (tbl, uid, at) VALUES ('habits', :id, :now)")
    suspend fun bury(id: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM habits WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE habits SET enabled = :enabled, dirty = 1, updatedAt = :now WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean, now: Long = System.currentTimeMillis())

    @Query("SELECT * FROM habits WHERE dirty = 1 LIMIT :max")
    suspend fun dirty(max: Int = 300): List<Habit>

    @Query("UPDATE habits SET dirty = 0 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markClean(id: String, updatedAt: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(h: Habit)

    @Query("DELETE FROM habits")
    suspend fun clear()

    /** Writes many rows in one transaction, so a reorder shows up at once. */
    @Upsert
    suspend fun upsertAll(habits: List<Habit>)

    @Query("SELECT COALESCE(MAX(sort), 0) FROM habits")
    suspend fun maxSort(): Int
}

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries WHERE date BETWEEN :from AND :to ORDER BY date, COALESCE(minute, 1440), createdAt")
    fun observeRange(from: String, to: String): Flow<List<Entry>>

    /** Undated to-dos and unfinished to-dos from before [today]. */
    @Query("SELECT * FROM entries WHERE kind = 'todo' AND done = 0 AND (date = '' OR date < :today) ORDER BY important DESC, createdAt")
    fun observeOpenTodos(today: String): Flow<List<Entry>>

    /** Every to-do, newest first within each group; the to-do page sorts and groups them. */
    @Query("SELECT * FROM entries WHERE kind = 'todo' ORDER BY done, CASE WHEN date = '' THEN 1 ELSE 0 END, date, COALESCE(minute, 1440), createdAt DESC")
    fun observeTodos(): Flow<List<Entry>>

    @Query("SELECT * FROM entries WHERE kind = 'todo' AND done = 0")
    suspend fun openTodoList(): List<Entry>

    @Query("SELECT * FROM entries WHERE kind = 'todo' AND shared = 1 AND (done = 0 OR date >= :since)")
    suspend fun sharedTodos(since: String): List<Entry>

    @Query("INSERT OR REPLACE INTO tombstones (tbl, uid, at) SELECT 'entries', uid, :now FROM entries WHERE kind = 'todo' AND done = 1 AND uid IS NOT NULL")
    suspend fun buryDoneTodos(now: Long = System.currentTimeMillis())

    @Query("DELETE FROM entries WHERE kind = 'todo' AND done = 1")
    suspend fun clearDoneTodos()

    @Query("SELECT * FROM entries WHERE remind > 0 AND done = 0 AND date >= :from")
    suspend fun upcomingReminders(from: String): List<Entry>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun get(id: Long): Entry?

    @Upsert
    suspend fun upsert(entry: Entry): Long

    @Query("UPDATE entries SET done = :done, syncedAt = NULL, dirty = 1, updatedAt = :now WHERE id = :id")
    suspend fun setDone(id: Long, done: Boolean, now: Long = System.currentTimeMillis())

    @Query("INSERT OR REPLACE INTO tombstones (tbl, uid, at) SELECT 'entries', uid, :now FROM entries WHERE id = :id AND uid IS NOT NULL")
    suspend fun bury(id: Long, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM entries WHERE dirty = 1 LIMIT :max")
    suspend fun dirty(max: Int = 300): List<Entry>

    @Query("UPDATE entries SET dirty = 0 WHERE uid = :uid AND updatedAt = :updatedAt")
    suspend fun markClean(uid: String, updatedAt: Long)

    @Query("SELECT * FROM entries WHERE uid = :uid")
    suspend fun byUid(uid: String): Entry?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(e: Entry): Long

    @Query("DELETE FROM entries WHERE uid = :uid")
    suspend fun deleteUid(uid: String)

    @Query("DELETE FROM entries")
    suspend fun clear()
}

class PlanRepository(private val habits: HabitDao, private val entries: EntryDao) {
    val allHabits: Flow<List<Habit>> = habits.observeAll()
    suspend fun habitList() = habits.all()
    suspend fun habit(id: String) = habits.get(id)
    suspend fun saveHabit(h: Habit) {
        val edited = h.copy(dirty = true, updatedAt = System.currentTimeMillis())
        habits.upsert(if (h.sort == 0 && !h.builtIn) edited.copy(sort = habits.maxSort() + 1) else edited)
    }
    /**
     * Puts the items [ids] in this order, keeping every other item where it is: the listed
     * items trade the places they already hold. Changed rows sync like any other edit.
     */
    suspend fun reorderHabits(ids: List<String>) {
        val all = habits.all()
        val byId = all.associateBy { it.id }
        val moved = ids.mapNotNull { byId[it] }
        val wanted = moved.map { it.id }.toSet()
        var k = 0
        val result = all.map { h -> if (h.id in wanted) moved[k++] else h }
        renumber(result)
    }

    /** Numbers [ordered] 1, 2, 3 … and saves the rows whose number changed. */
    suspend fun renumber(ordered: List<Habit>) {
        val now = System.currentTimeMillis()
        val changed = ordered.mapIndexedNotNull { i, h -> if (h.sort != i + 1) h.copy(sort = i + 1, dirty = true, updatedAt = now) else null }
        if (changed.isNotEmpty()) habits.upsertAll(changed)
    }
    suspend fun deleteHabit(id: String) { habits.bury(id); habits.delete(id) }
    suspend fun setHabitEnabled(id: String, on: Boolean) = habits.setEnabled(id, on)

    fun entries(from: LocalDate, to: LocalDate): Flow<List<Entry>> = entries.observeRange(from.toString(), to.toString())
    fun openTodos(today: LocalDate): Flow<List<Entry>> = entries.observeOpenTodos(today.toString())
    val todos: Flow<List<Entry>> = entries.observeTodos()
    suspend fun openTodoList() = entries.openTodoList()
    suspend fun sharedTodos(since: LocalDate) = entries.sharedTodos(since.toString())
    suspend fun clearDoneTodos() { entries.buryDoneTodos(); entries.clearDoneTodos() }
    suspend fun entry(id: Long) = entries.get(id)
    suspend fun entryByUid(uid: String) = entries.byUid(uid)
    /** Puts back a row exactly as it was (for undo), keeping its uid so the cloud copy follows. */
    suspend fun restoreEntry(e: Entry) { entries.put(e.copy(dirty = true, updatedAt = System.currentTimeMillis())) }
    suspend fun saveEntry(e: Entry): Long {
        val row = entries.upsert(e.copy(syncedAt = null, uid = e.uid ?: Sync.newUid(), dirty = true, updatedAt = System.currentTimeMillis()))
        return if (e.id != 0L) e.id else row
    }
    suspend fun setDone(id: Long, done: Boolean) = entries.setDone(id, done)
    suspend fun deleteEntry(id: Long) { entries.bury(id); entries.delete(id) }
    suspend fun upcomingReminders(from: LocalDate) = entries.upcomingReminders(from.toString())

    /** First run of this version: turn the old fixed list (and its settings) into editable items. */
    suspend fun seedIfEmpty(settings: Settings) {
        if (habits.count() > 0) return
        habits.insertAll(BuiltIns.habits(settings))
    }
}

/** The starting set of items, matching what earlier versions showed. */
object BuiltIns {
    private val prompts = mapOf(
        "wake" to "昨晚睡得怎么样？",
        "breakfast" to "早饭吃了什么？",
        "lunch" to "午饭吃了什么？",
        "dinner" to "晚饭吃了什么？",
        Habits.GUT to "今天顺畅吗？",
        "mood" to "今天心情怎么样？",
        "sleep" to "该睡啦，放下手机早点休息",
        "fruit" to "吃了哪些水果蔬菜？",
        "weight" to "今天多少斤？",
        "med" to "吃了什么药？",
    )
    private val icons = mapOf(
        IconPaths.SUN to "sun", IconPaths.MOON to "moon", IconPaths.BOWL to "bowl", IconPaths.DROP to "drop",
        IconPaths.LEAF to "leaf", IconPaths.BRUSH to "brush", IconPaths.MOOD to "mood", IconPaths.PILL to "pill",
        IconPaths.FRUIT to "fruit", IconPaths.SCALE to "scale",
    )

    fun habits(settings: Settings): List<Habit> {
        val list = Habits.items.mapIndexed { i, item ->
            Habit(
                id = item.id,
                name = item.label,
                icon = icons[item.icon] ?: "star",
                color = item.category.name,
                detail = when {
                    item.id == "mood" -> Detail.MOOD
                    item.id == Habits.GUT -> Detail.GUT
                    item.id in Habits.meals -> Detail.MEAL
                    else -> Detail.NONE
                },
                // No preset reminder times: each person sets their own from the bell.
                times = "",
                remind = Remind.OFF,
                prompt = prompts[item.id].orEmpty(),
                builtIn = true,
                enabled = item.groupId in settings.enabledGroups,
                sort = i + 1,
                updatedAt = 0,
            )
        }
        val water = Habit(
            id = Habits.WATER, name = "喝水", icon = "drop", color = Category.Water.name,
            detail = Detail.WATER, builtIn = true, enabled = settings.waterEnabled, sort = 0, updatedAt = 0,
            // Reminders start off; turning them on suggests every 1.5 hours from 8:30 to 21:00.
            remind = Remind.OFF, every = 90, fromMin = 510, toMin = 1260,
        )
        return listOf(water) + list
    }
}
