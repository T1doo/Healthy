package com.familyhealth.app.cloud

import android.content.Context
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.SyncJson
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Two-way sync of the signed-in person's own records (see design doc 「豚豚云端同步与数据库设计」).
 *
 * Every change is written on the phone first and marked dirty; [run] uploads dirty rows and
 * tombstones, then pulls whatever the cloud has that is newer than the last pull. The newest
 * change wins (by the time it was made on a phone), which the server enforces too.
 */
class PersonalSync(context: Context, private val c: AppContainer) {
    private val prefs = context.getSharedPreferences("personal_sync", Context.MODE_PRIVATE)
    private val appContext = context.applicationContext
    private val lock = Mutex()
    private var pending: Job? = null
    /** Cloud rows applied by the current run. */
    private var pulled = 0

    enum class State { Idle, Syncing, Done, Failed }
    data class Status(val state: State, val lastOk: Long, val message: String? = null)

    private val _status = MutableStateFlow(Status(State.Idle, prefs.getLong("last_ok", 0)))
    val status: StateFlow<Status> = _status

    /** Starts syncing: now when signed in, after every local change, and every 15 minutes. */
    fun start() {
        c.db.invalidationTracker.addObserver(object : androidx.room.InvalidationTracker.Observer(
            arrayOf("check_ins", "entries", "habits", "assistant_messages", "memories", "tombstones"),
        ) {
            // Pulled rows also invalidate these tables, so only sync when there is local work to upload.
            override fun onInvalidated(tables: Set<String>) {
                if (c.cloud.userId == null) return
                c.scope.launch { if (c.db.sync().pendingCount() > 0) soon() }
            }
        })
        c.scope.launch {
            c.cloud.session.collect { s -> if (s != null) run() }
        }
        c.scope.launch {
            while (true) {
                delay(15 * 60_000L)
                if (c.cloud.userId != null) run()
            }
        }
    }

    /** Sync a couple of seconds after a change, so a burst of taps becomes one upload. */
    fun soon() {
        pending?.cancel()
        pending = c.scope.launch {
            delay(2000)
            run()
        }
    }

    suspend fun run(): Boolean = lock.withLock {
        val uid = c.cloud.userId ?: return@withLock false
        // A different account than last time on this phone starts from a clean cursor. When another
        // account's records are still on the phone (it was signed out without the wipe, for example
        // after its login expired), they are removed first, so they never upload into this account
        // or show up as this person's. Records made before the very first sign-in are kept and uploaded.
        val owner = prefs.getString("owner", null)
        if (owner != uid) {
            if (owner != null) clearLocal()
            prefs.edit().clear().putString("owner", uid).apply()
        }
        _status.value = _status.value.copy(state = State.Syncing)
        return@withLock try {
            pulled = 0
            pull(uid)
            push()
            // Items or to-dos changed on another phone: plan their reminders here too.
            if (pulled > 0) com.familyhealth.app.reminder.Reminders.rescheduleAll(appContext)
            val now = System.currentTimeMillis()
            prefs.edit().putLong("last_ok", now).apply()
            _status.value = Status(State.Done, now)
            true
        } catch (e: Exception) {
            _status.value = _status.value.copy(state = State.Failed, message = e.message)
            false
        }
    }

    /**
     * Signing out: upload what is left, then remove this person's records from the phone.
     * Returns false, and keeps everything, when the upload did not finish (for example offline).
     */
    suspend fun signOutAndWipe(): Boolean {
        if (!run()) return false
        lock.withLock {
            clearLocal()
            prefs.edit().clear().apply()
        }
        return true
    }

    /** Removes the signed-in person's records from this phone (the cloud copy stays). */
    private suspend fun clearLocal() {
        val d = c.db
        d.checkIns().clear(); d.entries().clear(); d.habits().clear()
        d.sync().clearChat(); d.sync().clearMemories(); d.sync().clearTombstones()
        c.plan.seedIfEmpty(c.settings.current())
    }

    /* ---------- upload ---------- */

    private suspend fun push() {
        val d = c.db
        val habits = d.habits().all().associateBy { it.id }

        // Deletions first, so a re-created record with the same id is not removed afterwards.
        for (t in d.sync().tombstones()) {
            val table = tableOf(t.tbl)
            if (table == null) { d.sync().forget(t.tbl, t.uid); continue }
            upsert(table, JSONArray().put(row(t.uid, JSONObject(), null, "private", t.at, deleted = true)))
            d.sync().forget(t.tbl, t.uid)
        }

        d.habits().dirty().takeIf { it.isNotEmpty() }?.let { rows ->
            upsert("sync_habits", JSONArray(rows.map { row(it.id, SyncJson.habit(it), null, vis(it.familyVisible), it.updatedAt) }))
            rows.forEach { d.habits().markClean(it.id, it.updatedAt) }
        }
        d.checkIns().dirty().takeIf { it.isNotEmpty() }?.let { rows ->
            upsert("sync_checkins", JSONArray(rows.map {
                // A check-in is family-visible when its item is.
                row(it.uid!!, SyncJson.checkIn(it), it.date, vis(habits[it.itemId]?.familyVisible ?: false), it.updatedAt)
            }))
            rows.forEach { d.checkIns().markClean(it.uid!!, it.updatedAt) }
        }
        d.entries().dirty().takeIf { it.isNotEmpty() }?.let { rows ->
            upsert("sync_entries", JSONArray(rows.map {
                row(it.uid!!, SyncJson.entry(it), it.date.ifEmpty { null }, vis(it.shared), it.updatedAt)
            }))
            rows.forEach { d.entries().markClean(it.uid!!, it.updatedAt) }
        }
        d.sync().dirtyMessages().takeIf { it.isNotEmpty() }?.let { rows ->
            upsert("sync_assistant", JSONArray(rows.map { row(it.uid, SyncJson.message(it), null, "private", it.updatedAt) }))
            rows.forEach { d.sync().cleanMessage(it.uid, it.updatedAt) }
        }
        d.sync().dirtyMemories().takeIf { it.isNotEmpty() }?.let { rows ->
            upsert("sync_memories", JSONArray(rows.map { row(it.uid, SyncJson.memory(it), null, "private", it.updatedAt) }))
            rows.forEach { d.sync().cleanMemory(it.uid, it.updatedAt) }
        }
    }

    private fun vis(family: Boolean) = if (family) "family" else "private"

    private fun row(id: String, data: JSONObject, day: String?, visibility: String, updatedAt: Long, deleted: Boolean = false) =
        JSONObject()
            .put("id", id).put("data", data).put("day", day ?: JSONObject.NULL)
            .put("visibility", visibility).put("client_updated_at", updatedAt).put("deleted", deleted)

    private suspend fun upsert(table: String, rows: JSONArray) {
        if (rows.length() == 0) return
        // Upload in slices so one request never gets too big.
        for (start in 0 until rows.length() step 200) {
            val slice = JSONArray()
            for (i in start until minOf(rows.length(), start + 200)) slice.put(rows.get(i))
            c.cloud.rest("POST", "/rest/v1/$table?on_conflict=user_id,id", slice.toString(), prefer = "resolution=merge-duplicates,return=minimal")
        }
    }

    private fun tableOf(tbl: String) = when (tbl) {
        "habits" -> "sync_habits"
        "checkins" -> "sync_checkins"
        "entries" -> "sync_entries"
        "assistant" -> "sync_assistant"
        "memories" -> "sync_memories"
        else -> null
    }

    /* ---------- download ---------- */

    private suspend fun pull(uid: String) {
        for (table in listOf("sync_habits", "sync_checkins", "sync_entries", "sync_assistant", "sync_memories")) {
            while (true) {
                val since = prefs.getString("cursor_$table", null)
                // gte, not gt: rows saved in one request share a timestamp and may straddle two pages.
                // Applying a row twice is harmless.
                val filter = if (since != null) "&updated_at=gte.${URLEncoder.encode(since, "UTF-8")}" else ""
                val arr = JSONArray(c.cloud.rest("GET", "/rest/v1/$table?user_id=eq.$uid$filter&order=updated_at&limit=500"))
                for (i in 0 until arr.length()) apply(table, arr.getJSONObject(i))
                // Rows exactly at the cursor were applied last time already (gte above).
                if (table != "sync_assistant" && table != "sync_memories") {
                    pulled += (0 until arr.length()).count { arr.getJSONObject(it).optString("updated_at") != since }
                }
                if (arr.length() > 0) prefs.edit().putString("cursor_$table", arr.getJSONObject(arr.length() - 1).getString("updated_at")).apply()
                if (arr.length() < 500) break
            }
        }
    }

    /** Applies one cloud row unless this phone holds a newer, not yet uploaded change. */
    private suspend fun apply(table: String, r: JSONObject) {
        val d = c.db
        val id = r.getString("id")
        val at = r.optLong("client_updated_at")
        val deleted = r.optBoolean("deleted")
        val data = r.optJSONObject("data") ?: JSONObject()
        when (table) {
            "sync_habits" -> {
                val local = d.habits().get(id)
                if (local != null && local.dirty && local.updatedAt > at) return
                if (deleted) { d.habits().delete(id); d.sync().forget("habits", id); return }
                if (!data.has("id")) return
                d.habits().put(SyncJson.habit(data, at, local?.ringtone))
            }
            "sync_checkins" -> {
                val local = d.checkIns().byUid(id)
                if (local != null && local.dirty && local.updatedAt > at) return
                if (deleted) { d.checkIns().deleteUid(id); d.sync().forget("checkins", id); return }
                if (!data.has("date")) return
                d.checkIns().put(SyncJson.checkIn(id, data, at, local?.id ?: 0))
            }
            "sync_entries" -> {
                val local = d.entries().byUid(id)
                if (local != null && local.dirty && local.updatedAt > at) return
                if (deleted) { d.entries().deleteUid(id); d.sync().forget("entries", id); return }
                if (!data.has("kind")) return
                d.entries().put(SyncJson.entry(id, data, at, local?.id ?: 0))
            }
            "sync_assistant" -> {
                val local = d.sync().message(id)
                if (local != null && local.dirty && local.updatedAt > at) return
                if (deleted) { d.sync().deleteMessage(id); d.sync().forget("assistant", id); return }
                d.sync().putMessage(SyncJson.message(id, data, at))
            }
            "sync_memories" -> {
                val local = d.sync().memory(id)
                if (local != null && local.dirty && local.updatedAt > at) return
                if (deleted) { d.sync().deleteMemory(id); d.sync().forget("memories", id); return }
                d.sync().putMemory(SyncJson.memory(id, data, at))
            }
        }
    }
}
