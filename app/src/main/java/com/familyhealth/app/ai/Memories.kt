package com.familyhealth.app.ai

import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Memory
import org.json.JSONArray
import org.json.JSONObject

/**
 * What 豚豚 knows about the person: one free-text memory that 豚豚 keeps adding to and revising after
 * conversations, and that the person can edit directly. It lives in the synced `memories` table as the
 * single row [NOTES]. (The table can hold more rows later, for example memories shared with the family.)
 */
object Memories {
    const val NOTES = "notes"

    suspend fun text(c: AppContainer): String = c.db.sync().memory(NOTES)?.text.orEmpty()

    suspend fun updatedAt(c: AppContainer): Long? = c.db.sync().memory(NOTES)?.updatedAt

    suspend fun save(c: AppContainer, text: String, source: String = "manual") {
        val old = c.db.sync().memory(NOTES)
        c.db.sync().putMemory(
            Memory(
                uid = NOTES, text = text.trim(), category = NOTES, source = source,
                createdAt = old?.createdAt ?: System.currentTimeMillis(),
            ),
        )
    }

    /** What goes to the model with every question. */
    suspend fun forPrompt(c: AppContainer): JSONObject {
        val t = text(c)
        return if (t.isBlank()) JSONObject() else JSONObject().put("豚豚的记忆", t)
    }

    /** One change 豚豚 made to its memory, for the note under an answer and its undo. */
    data class Change(val before: String, val after: String, val summary: String)

    /**
     * Lets 豚豚 read the end of the chat and revise its memory. Returns null when nothing changed.
     * Never throws.
     */
    suspend fun memorize(c: AppContainer, talk: List<Pair<String, String>>): Change? {
        if (talk.none { it.first == "user" }) return null
        val before = text(c)
        val msgs = JSONArray(talk.takeLast(8).map { (role, t) -> JSONObject().put("role", role).put("content", t) })
        val res = runCatching {
            c.cloud.assistant(JSONObject().put("mode", "memorize").put("messages", msgs).put("memory", before))
        }.getOrNull() ?: return null
        if (!res.optBoolean("changed")) return null
        val after = res.optString("memory").trim()
        if (after.isEmpty() || after == before) return null
        // Someone may have edited it while 豚豚 was thinking; never overwrite that.
        if (text(c) != before) return null
        save(c, after, source = "chat")
        return Change(before, after, res.optString("summary").trim().ifEmpty { "更新了记忆" })
    }

    suspend fun undo(c: AppContainer, change: Change) {
        if (text(c) == change.after) save(c, change.before, source = "manual")
    }
}
