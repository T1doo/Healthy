package com.familyhealth.app.ai

import android.content.Context
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.AssistantMessage
import com.familyhealth.app.ui.assistant.ChatPhoto
import com.familyhealth.app.ui.assistant.Insights
import org.json.JSONArray
import org.json.JSONObject

/**
 * One question to 豚豚's AI, shared by the chat page and the 今天 page's 「跟豚豚说一句」 bar:
 * builds what 豚豚 reads (records, memory, monthly habits, related older talks, the app's items),
 * streams the answer, and writes simple records straight away (see [Action.AUTO]).
 */
object Ask {
    data class Answer(val text: String, val actions: JSONArray)

    /** Throws [com.familyhealth.app.cloud.CloudException] when the AI cannot answer. */
    suspend fun ai(
        c: AppContainer, question: String, photo: java.io.File?, insights: Insights,
        past: List<AssistantMessage>, onDelta: (String) -> Unit,
    ): Answer {
        val history = JSONArray(
            (past.map { it.role to ChatPhoto.strip(it.content) } + ("user" to question))
                .map { (r, t) -> JSONObject().put("role", r).put("content", t) },
        )
        val body = JSONObject().put("messages", history).put("context", insights.context())
            .put("profile", Memories.forPrompt(c))
            .put("app", Action.appState(c))
        runCatching { LongMemory.recall(c, question, skipRecent = past.size + 1) }.getOrNull()
            ?.takeIf { it.length() > 0 }?.let { body.put("recall", it) }
        photo?.let { body.put("image", JSONObject().put("mime", "image/jpeg").put("data", ChatPhoto.base64(it))) }
        val raw = c.cloud.streamAssistant(body, onDelta)
        val parsed = Reply.parse(raw)
        return Answer(parsed.text + (parsed.sticker?.let { "\n[[sticker:$it]]" } ?: ""), parsed.actions)
    }

    /**
     * Writes the simple records among [actions] right away and marks them done with their undo.
     * Returns how many were written. One that fails stays pending for the person to fix with 修改.
     */
    suspend fun autoRun(c: AppContainer, context: Context, actions: JSONArray): Int {
        var n = 0
        for (i in 0 until actions.length()) {
            val a = actions.optJSONObject(i) ?: continue
            if (a.optString("state") != Action.PENDING || a.optString("type") !in Action.AUTO) continue
            runCatching { Action.run(c, context, a) }.onSuccess { undo ->
                a.put("state", Action.DONE).put("undo", undo).put("auto", true)
                n++
            }
        }
        return n
    }
}
