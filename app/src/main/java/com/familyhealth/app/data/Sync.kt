package com.familyhealth.app.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

object Sync {
    fun newUid(): String = java.util.UUID.randomUUID().toString()
}

/** A record deleted on this phone, waiting to tell the cloud (and so the other phones). */
@Entity(tableName = "tombstones", primaryKeys = ["tbl", "uid"])
data class Tombstone(val tbl: String, val uid: String, val at: Long)

/**
 * One message in the private chat with 豚豚.
 * @param actions what 豚豚 offered to create, as JSON, with each one's state (pending / done / dismissed)
 */
@Entity(tableName = "assistant_messages", indices = [Index("createdAt")])
data class AssistantMessage(
    @PrimaryKey val uid: String = Sync.newUid(),
    val role: String,
    val content: String,
    val actions: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "0") val updatedAt: Long = System.currentTimeMillis(),
)

/**
 * Something 豚豚 remembers about the person, in one sentence. The person can edit or delete it.
 * @param category health / diet / routine / goal / family / preference / other
 * @param source chat, records or manual
 */
@Entity(tableName = "memories")
data class Memory(
    @PrimaryKey val uid: String = Sync.newUid(),
    val text: String,
    val category: String = "other",
    val source: String = "chat",
    val createdAt: Long = System.currentTimeMillis(),
    @androidx.room.ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    @androidx.room.ColumnInfo(defaultValue = "0") val updatedAt: Long = System.currentTimeMillis(),
)

@Dao
interface SyncDao {
    @Query("SELECT * FROM tombstones LIMIT :max")
    suspend fun tombstones(max: Int = 300): List<Tombstone>

    @Query("DELETE FROM tombstones WHERE tbl = :tbl AND uid = :uid")
    suspend fun forget(tbl: String, uid: String)

    @Query("INSERT OR REPLACE INTO tombstones (tbl, uid, at) VALUES (:tbl, :uid, :now)")
    suspend fun bury(tbl: String, uid: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM tombstones")
    suspend fun clearTombstones()

    /** Whether anything on this phone still has to go up (rows pulled from the cloud are never dirty). */
    @Query(
        "SELECT (SELECT COUNT(*) FROM tombstones) + (SELECT COUNT(*) FROM habits WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM check_ins WHERE dirty = 1) + (SELECT COUNT(*) FROM entries WHERE dirty = 1) + " +
            "(SELECT COUNT(*) FROM assistant_messages WHERE dirty = 1) + (SELECT COUNT(*) FROM memories WHERE dirty = 1)",
    )
    suspend fun pendingCount(): Int

    /* ---------- 豚豚 chat ---------- */

    @Query("SELECT * FROM (SELECT * FROM assistant_messages ORDER BY createdAt DESC LIMIT :max) ORDER BY createdAt")
    fun observeChat(max: Int = 200): Flow<List<AssistantMessage>>

    @Query("SELECT * FROM (SELECT * FROM assistant_messages ORDER BY createdAt DESC LIMIT :max) ORDER BY createdAt")
    suspend fun recentChat(max: Int): List<AssistantMessage>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMessage(m: AssistantMessage)

    @Query("SELECT * FROM assistant_messages WHERE uid = :uid")
    suspend fun message(uid: String): AssistantMessage?

    @Query("SELECT * FROM assistant_messages WHERE dirty = 1 LIMIT :max")
    suspend fun dirtyMessages(max: Int = 300): List<AssistantMessage>

    @Query("UPDATE assistant_messages SET dirty = 0 WHERE uid = :uid AND updatedAt = :updatedAt")
    suspend fun cleanMessage(uid: String, updatedAt: Long)

    @Query("DELETE FROM assistant_messages WHERE uid = :uid")
    suspend fun deleteMessage(uid: String)

    @Query("DELETE FROM assistant_messages")
    suspend fun clearChat()

    @Query("INSERT OR REPLACE INTO tombstones (tbl, uid, at) SELECT 'assistant', uid, :now FROM assistant_messages")
    suspend fun buryChat(now: Long = System.currentTimeMillis())

    /* ---------- memories ---------- */

    @Query("SELECT * FROM memories ORDER BY category, createdAt")
    fun observeMemories(): Flow<List<Memory>>

    @Query("SELECT * FROM memories ORDER BY category, createdAt")
    suspend fun memories(): List<Memory>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putMemory(m: Memory)

    @Query("SELECT * FROM memories WHERE uid = :uid")
    suspend fun memory(uid: String): Memory?

    @Query("SELECT * FROM memories WHERE dirty = 1 LIMIT :max")
    suspend fun dirtyMemories(max: Int = 300): List<Memory>

    @Query("UPDATE memories SET dirty = 0 WHERE uid = :uid AND updatedAt = :updatedAt")
    suspend fun cleanMemory(uid: String, updatedAt: Long)

    @Query("DELETE FROM memories WHERE uid = :uid")
    suspend fun deleteMemory(uid: String)

    @Query("DELETE FROM memories")
    suspend fun clearMemories()

    @Query("INSERT OR REPLACE INTO tombstones (tbl, uid, at) SELECT 'memories', uid, :now FROM memories")
    suspend fun buryMemories(now: Long = System.currentTimeMillis())
}

/** Converts records to and from the JSON kept in the cloud's `data` column. */
object SyncJson {
    fun habit(h: Habit): JSONObject = JSONObject()
        .put("id", h.id).put("name", h.name).put("icon", h.icon).put("color", h.color).put("detail", h.detail)
        .put("target", h.target).put("days", h.days).put("times", h.times).put("remind", h.remind)
        .put("prompt", h.prompt).put("builtIn", h.builtIn).put("enabled", h.enabled).put("sort", h.sort)
        .put("createdAt", h.createdAt).put("familyVisible", h.familyVisible)
        .put("every", h.every).put("fromMin", h.fromMin).put("toMin", h.toMin)
    // The ringtone is a sound on this phone only, so it is not synced.

    fun habit(o: JSONObject, updatedAt: Long, keepRingtone: String?): Habit = Habit(
        id = o.getString("id"), name = o.optString("name"), icon = o.optString("icon", "star"),
        color = o.optString("color", Category.Med.name), detail = o.optString("detail", Detail.NONE),
        target = o.optInt("target", 1), days = o.optInt("days", Days.EVERY), times = o.optString("times"),
        remind = o.optInt("remind", Remind.NOTIFY), ringtone = keepRingtone, prompt = o.optString("prompt"),
        builtIn = o.optBoolean("builtIn"), enabled = o.optBoolean("enabled", true), sort = o.optInt("sort"),
        createdAt = o.optLong("createdAt", updatedAt), familyVisible = o.optBoolean("familyVisible", true),
        dirty = false, updatedAt = updatedAt,
        every = o.optInt("every", if (o.optString("detail") == Detail.WATER) 90 else 0),
        fromMin = o.optInt("fromMin", if (o.optString("detail") == Detail.WATER) 510 else 480),
        toMin = o.optInt("toMin", if (o.optString("detail") == Detail.WATER) 1260 else 1260),
    )

    fun checkIn(c: CheckIn): JSONObject = JSONObject()
        .put("date", c.date).put("itemId", c.itemId).put("value", c.value).put("note", c.note ?: JSONObject.NULL)
        .put("createdAt", c.createdAt)

    fun checkIn(uid: String, o: JSONObject, updatedAt: Long, localId: Long): CheckIn = CheckIn(
        id = localId, date = o.getString("date"), itemId = o.getString("itemId"), value = o.optInt("value"),
        note = if (o.isNull("note")) null else o.optString("note"), createdAt = o.optLong("createdAt", updatedAt),
        uid = uid, dirty = false, updatedAt = updatedAt,
    )

    fun entry(e: Entry): JSONObject = JSONObject()
        .put("kind", e.kind).put("date", e.date).put("minute", e.minute ?: JSONObject.NULL).put("title", e.title)
        .put("body", e.body).put("tag", e.tag).put("done", e.done).put("important", e.important)
        .put("remind", e.remind).put("lead", e.lead).put("createdAt", e.createdAt).put("shared", e.shared)

    fun entry(uid: String, o: JSONObject, updatedAt: Long, localId: Long): Entry = Entry(
        id = localId, kind = o.optString("kind", Entry.NOTE), date = o.optString("date"),
        minute = if (o.isNull("minute") || !o.has("minute")) null else o.optInt("minute"),
        title = o.optString("title"), body = o.optString("body"), tag = o.optString("tag"),
        done = o.optBoolean("done"), important = o.optBoolean("important"), remind = o.optInt("remind"),
        lead = o.optInt("lead"), createdAt = o.optLong("createdAt", updatedAt), shared = o.optBoolean("shared"),
        uid = uid, dirty = false, updatedAt = updatedAt,
    )

    fun message(m: AssistantMessage): JSONObject = JSONObject()
        .put("role", m.role).put("content", m.content).put("actions", runCatching { JSONArray(m.actions) }.getOrDefault(JSONArray()))
        .put("createdAt", m.createdAt)

    fun message(uid: String, o: JSONObject, updatedAt: Long) = AssistantMessage(
        uid = uid, role = o.optString("role", "assistant"), content = o.optString("content"),
        actions = (o.optJSONArray("actions") ?: JSONArray()).toString(), createdAt = o.optLong("createdAt", updatedAt),
        dirty = false, updatedAt = updatedAt,
    )

    fun memory(m: Memory): JSONObject = JSONObject()
        .put("text", m.text).put("category", m.category).put("source", m.source).put("createdAt", m.createdAt)

    fun memory(uid: String, o: JSONObject, updatedAt: Long) = Memory(
        uid = uid, text = o.optString("text"), category = o.optString("category", "other"),
        source = o.optString("source", "chat"), createdAt = o.optLong("createdAt", updatedAt), dirty = false, updatedAt = updatedAt,
    )
}
