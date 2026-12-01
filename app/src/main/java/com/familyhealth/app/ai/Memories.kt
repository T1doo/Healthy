package com.familyhealth.app.ai

import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Memory
import org.json.JSONArray
import org.json.JSONObject

/**
 * What 豚豚 knows about the person across conversations: one-sentence memories plus the health profile.
 * Both live in the synced `memories` table; the profile is the single row [PROFILE] holding JSON.
 */
object Memories {
    const val PROFILE = "profile"

    val categories = linkedMapOf(
        "health" to "健康状况", "diet" to "饮食", "routine" to "作息", "goal" to "目标",
        "family" to "家人", "preference" to "偏好", "other" to "其他",
    )

    /** The health profile form. Every field is optional. */
    data class Profile(
        val gender: String = "",
        val birthYear: Int? = null,
        val heightCm: Int? = null,
        val weightKg: Double? = null,
        val conditions: String = "",
        val allergies: String = "",
        val medicines: String = "",
        val goal: String = "",
    ) {
        val isEmpty get() = this == Profile()

        fun toJson(): JSONObject = JSONObject().apply {
            if (gender.isNotBlank()) put("gender", gender)
            birthYear?.let { put("birthYear", it) }
            heightCm?.let { put("heightCm", it) }
            weightKg?.let { put("weightKg", it) }
            if (conditions.isNotBlank()) put("conditions", conditions)
            if (allergies.isNotBlank()) put("allergies", allergies)
            if (medicines.isNotBlank()) put("medicines", medicines)
            if (goal.isNotBlank()) put("goal", goal)
        }

        companion object {
            fun from(o: JSONObject) = Profile(
                gender = o.optString("gender"),
                birthYear = o.optInt("birthYear").takeIf { it > 0 },
                heightCm = o.optInt("heightCm").takeIf { it > 0 },
                weightKg = o.optDouble("weightKg").takeIf { !it.isNaN() && it > 0 },
                conditions = o.optString("conditions"),
                allergies = o.optString("allergies"),
                medicines = o.optString("medicines"),
                goal = o.optString("goal"),
            )
        }
    }

    suspend fun profile(c: AppContainer): Profile =
        c.db.sync().memory(PROFILE)?.let { runCatching { Profile.from(JSONObject(it.text)) }.getOrNull() } ?: Profile()

    suspend fun saveProfile(c: AppContainer, p: Profile) {
        val old = c.db.sync().memory(PROFILE)
        c.db.sync().putMemory(
            Memory(uid = PROFILE, text = p.toJson().toString(), category = PROFILE, source = "manual", createdAt = old?.createdAt ?: System.currentTimeMillis()),
        )
    }

    fun visible(all: List<Memory>) = all.filter { it.category != PROFILE }

    /** What goes to the model with every question: the profile in readable form plus the memories. */
    suspend fun forPrompt(c: AppContainer): JSONObject {
        val all = c.db.sync().memories()
        val o = JSONObject()
        profile(c).takeIf { !it.isEmpty }?.let { p ->
            val year = java.time.LocalDate.now().year
            o.put("基本情况", JSONObject().apply {
                if (p.gender.isNotBlank()) put("性别", p.gender)
                p.birthYear?.let { put("年龄", year - it) }
                p.heightCm?.let { put("身高cm", it) }
                p.weightKg?.let { put("体重kg", it) }
                if (p.conditions.isNotBlank()) put("慢性病或身体情况", p.conditions)
                if (p.allergies.isNotBlank()) put("过敏和忌口", p.allergies)
                if (p.medicines.isNotBlank()) put("长期用药", p.medicines)
                if (p.goal.isNotBlank()) put("健康目标", p.goal)
            })
        }
        val mem = visible(all)
        if (mem.isNotEmpty()) o.put("豚豚记得的事", JSONArray(mem.take(60).map { it.text }))
        return o
    }

    /** What changed after [memorize], for the "豚豚记住了" note under an answer. */
    data class Change(val added: List<Memory>, val updated: List<Pair<Memory, Memory>>, val removed: List<Memory>) {
        val isEmpty get() = added.isEmpty() && updated.isEmpty() && removed.isEmpty()
    }

    /**
     * Asks the model what to remember from the end of the chat, and applies it.
     * Skipped when the person turned automatic memory off. Never throws.
     */
    suspend fun memorize(c: AppContainer, talk: List<Pair<String, String>>): Change {
        val none = Change(emptyList(), emptyList(), emptyList())
        if (talk.none { it.first == "user" }) return none
        val existing = visible(c.db.sync().memories())
        val msgs = JSONArray(talk.takeLast(8).map { (role, text) -> JSONObject().put("role", role).put("content", text) })
        val mem = JSONArray(existing.map { JSONObject().put("id", it.uid).put("text", it.text).put("category", it.category) })
        val res = runCatching { c.cloud.assistant(JSONObject().put("mode", "memorize").put("messages", msgs).put("memories", mem)) }.getOrNull()
            ?: return none
        val byId = existing.associateBy { it.uid }
        val added = mutableListOf<Memory>()
        val updated = mutableListOf<Pair<Memory, Memory>>()
        val removed = mutableListOf<Memory>()
        res.optJSONArray("add")?.let { arr ->
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                val text = a.optString("text").trim()
                if (text.isEmpty() || existing.any { it.text == text }) continue
                val cat = a.optString("category").takeIf { it in categories } ?: "other"
                val m = Memory(text = text, category = cat, source = "chat")
                c.db.sync().putMemory(m)
                added += m
            }
        }
        res.optJSONArray("update")?.let { arr ->
            for (i in 0 until arr.length()) {
                val u = arr.optJSONObject(i) ?: continue
                val old = byId[u.optString("id")] ?: continue
                val text = u.optString("text").trim().takeIf { it.isNotEmpty() && it != old.text } ?: continue
                val m = old.copy(text = text, dirty = true, updatedAt = System.currentTimeMillis())
                c.db.sync().putMemory(m)
                updated += old to m
            }
        }
        res.optJSONArray("remove")?.let { arr ->
            for (i in 0 until arr.length()) {
                val old = byId[arr.optString(i)] ?: continue
                delete(c, old.uid)
                removed += old
            }
        }
        return Change(added, updated, removed)
    }

    /** Puts things back the way they were before [memorize] made [change]. */
    suspend fun undo(c: AppContainer, change: Change) {
        change.added.forEach { delete(c, it.uid) }
        change.updated.forEach { (old, _) -> c.db.sync().putMemory(old.copy(dirty = true, updatedAt = System.currentTimeMillis())) }
        change.removed.forEach { c.db.sync().putMemory(it.copy(dirty = true, updatedAt = System.currentTimeMillis())); c.db.sync().forget("memories", it.uid) }
    }

    suspend fun save(c: AppContainer, m: Memory) =
        c.db.sync().putMemory(m.copy(dirty = true, updatedAt = System.currentTimeMillis()))

    suspend fun delete(c: AppContainer, uid: String) {
        c.db.sync().bury("memories", uid)
        c.db.sync().deleteMemory(uid)
    }
}
