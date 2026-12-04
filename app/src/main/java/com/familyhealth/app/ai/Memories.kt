package com.familyhealth.app.ai

import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Memory
import org.json.JSONArray
import org.json.JSONObject

/**
 * 豚豚's memory of the person (design doc 「豚豚记忆工作流设计」):
 * - one free-text note, the row [NOTES], read by 豚豚 before every answer;
 * - a change log, rows with category [LOG], one per change, holding the text before and after so any
 *   version can be restored.
 * Both live in the synced `memories` table and are private to the person.
 */
object Memories {
    const val NOTES = "notes"
    const val LOG = "log"
    const val MAX_CHARS = 2500
    private const val KEEP_LOG = 100

    /** Who made a change. */
    object Source {
        const val CHAT = "chat"
        const val WEEKLY = "weekly"
        const val MANUAL = "manual"
        const val UNDO = "undo"
    }

    data class Entry(val uid: String, val at: Long, val source: String, val summary: String, val before: String, val after: String)

    fun entries(rows: List<Memory>): List<Entry> = rows.filter { it.category == LOG }.mapNotNull { m ->
        runCatching {
            val o = JSONObject(m.text)
            Entry(m.uid, m.createdAt, m.source, o.optString("summary"), o.optString("before"), o.optString("after"))
        }.getOrNull()
    }.sortedByDescending { it.at }

    suspend fun text(c: AppContainer): String = c.db.sync().memory(NOTES)?.text.orEmpty()

    /**
     * Saves a new version and logs it. Manual edits made in a burst (typing) fold into one log entry.
     */
    suspend fun save(c: AppContainer, text: String, source: String, summary: String) {
        val d = c.db.sync()
        val old = d.memory(NOTES)
        val before = old?.text.orEmpty()
        val after = text.trim()
        if (after == before) return
        d.putMemory(Memory(uid = NOTES, text = after, category = NOTES, source = source, createdAt = old?.createdAt ?: System.currentTimeMillis()))
        val now = System.currentTimeMillis()
        val last = entries(d.memories()).firstOrNull()
        if (source == Source.MANUAL && last != null && last.source == Source.MANUAL && now - last.at < 10 * 60_000L) {
            d.putMemory(
                Memory(uid = last.uid, text = logJson(summary, last.before, after), category = LOG, source = Source.MANUAL, createdAt = now),
            )
        } else {
            d.putMemory(Memory(text = logJson(summary, before, after), category = LOG, source = source, createdAt = now))
        }
        // Keep the log short.
        entries(d.memories()).drop(KEEP_LOG).forEach { d.bury("memories", it.uid); d.deleteMemory(it.uid) }
    }

    private fun logJson(summary: String, before: String, after: String) =
        JSONObject().put("summary", summary).put("before", before).put("after", after).toString()

    /** What goes to the model with every question. */
    suspend fun forPrompt(c: AppContainer): JSONObject {
        val t = text(c)
        val o = if (t.isBlank()) JSONObject() else JSONObject().put("豚豚的记忆", t)
        // Habits over the last months, worked out on the phone (记得更久).
        runCatching { LongMemory.forPrompt(c) }.getOrNull()?.takeIf { it.length() > 0 }?.let { o.put("这几个月的习惯", it) }
        return o
    }

    /** One change 豚豚 made, for the note under an answer and its undo. */
    data class Change(val before: String, val after: String, val summary: String)

    private val forgetWords = listOf("忘掉", "忘了吧", "别记", "不要记", "删掉", "不对", "记错")
    val askWords = listOf("记住", "记得", "记一下") + forgetWords

    /**
     * Lets 豚豚 read a stretch of chat and revise its memory (design doc steps 1 to 5).
     * Returns null when nothing changed or the rewrite failed a check. Never throws.
     */
    suspend fun memorize(
        c: AppContainer, talk: List<Pair<String, String>>, source: String = Source.CHAT, records: JSONObject? = null,
    ): Change? {
        if (records == null && talk.none { it.first == "user" }) return null
        val before = text(c)
        val manual = lastManual(c)
        val msgs = JSONArray(talk.takeLast(16).map { (role, t) -> JSONObject().put("role", role).put("content", t) })
        val res = runCatching {
            c.cloud.assistant(
                JSONObject().put("mode", "memorize").put("messages", msgs).put("memory", before)
                    .put("manual", manual).put("today", java.time.LocalDate.now().toString())
                    .apply { if (records != null) put("records", records) },
            )
        }.getOrNull() ?: return null
        if (!res.optBoolean("changed")) return null
        val after = res.optString("memory").trim()
        if (after.isEmpty() || after == before) return null

        val userText = talk.filter { it.first == "user" }.joinToString("\n") { it.second }
        val askedToForget = forgetWords.any { userText.contains(it) }
        // Check 1: no big deletions the person did not ask for.
        if (!askedToForget && before.length > 60 && after.length < before.length * 2 / 3) return null
        // Check 2: lines the person wrote by hand stay, unless they asked to change them.
        if (!askedToForget && manualLines(manual).any { !after.contains(it) }) return null
        // Check 3: stay short.
        if (after.length > MAX_CHARS * 5 / 4) return null
        // Step 5: the person edited it meanwhile; theirs wins.
        if (text(c) != before) return null

        val summary = res.optString("summary").trim().ifEmpty { "整理了记忆" }
        save(c, after, source, summary)
        return Change(before, after, summary)
    }

    /**
     * Sunday's look back: 豚豚 reads the week's records and chat and adjusts the memory, for example
     * noting that bedtimes have drifted later. Guesses are written as "看起来…".
     */
    suspend fun weekly(c: AppContainer, insights: com.familyhealth.app.ui.assistant.Insights): Change? {
        val since = System.currentTimeMillis() - 7 * 86_400_000L
        val talk = c.db.sync().recentChat(60).filter { it.createdAt >= since }.sortedBy { it.createdAt }
            .map { it.role to Reply.visible(it.content) }
        return memorize(c, talk, Source.WEEKLY, records = insights.context())
    }

    /** The text added by the person's most recent manual edit, which 豚豚 must keep. */
    private suspend fun lastManual(c: AppContainer): String {
        val e = entries(c.db.sync().memories()).firstOrNull { it.source == Source.MANUAL } ?: return ""
        val old = e.before.lines().map { it.trim() }.toSet()
        return e.after.lines().map { it.trim() }.filter { it.isNotEmpty() && it !in old }.joinToString("\n")
    }

    private fun manualLines(manual: String) = manual.lines().map { it.trim() }.filter { it.length >= 4 }

    suspend fun undo(c: AppContainer, change: Change) {
        if (text(c) == change.after) save(c, change.before, Source.UNDO, "撤销：${change.summary}")
    }

    suspend fun restore(c: AppContainer, e: Entry) =
        save(c, e.after, Source.UNDO, "恢复到 ${java.time.Instant.ofEpochMilli(e.at).atZone(java.time.ZoneId.systemDefault()).let { "${it.monthValue}月${it.dayOfMonth}日 %02d:%02d".format(it.hour, it.minute) }} 的版本")
}
