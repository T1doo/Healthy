package com.familyhealth.app.ui.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.familyhealth.app.AppContainer
import com.familyhealth.app.ai.Memories
import com.familyhealth.app.data.AssistantMessage
import com.familyhealth.app.data.Memory
import com.familyhealth.app.ui.theme.Palette
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Debug builds only: fills the 豚豚 chat and memories with a sample so the screenshot run can show them. */
@Composable
internal fun TuntunDemo(container: AppContainer, memory: Boolean, onBack: () -> Unit) {
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val d = container.db.sync()
        if (d.recentChat(1).isEmpty()) {
            val t = System.currentTimeMillis() - 600_000
            val tomorrow = LocalDate.now().plusDays(1).toString()
            val actions = JSONArray()
                .put(JSONObject().put("type", "todo").put("title", "吃降压药").put("date", tomorrow).put("time", "08:00").put("remind", "ring").put("state", "pending"))
                .put(JSONObject().put("type", "habit").put("name", "睡前泡脚").put("times", JSONArray().put("21:30")).put("category", "sleep").put("remind", "notify").put("state", "pending"))
            d.putMessage(AssistantMessage(role = "user", content = "最近老是睡不好，明早8点提醒我吃药，再帮我加个睡前泡脚的打卡", createdAt = t))
            d.putMessage(
                AssistantMessage(
                    role = "assistant", createdAt = t + 5000, actions = actions.toString(),
                    content = "这几天你平均 0:40 才睡，比上周晚了快一个小时，难怪睡不踏实 🌙\n睡前泡脚 15 分钟能帮身体放松，我帮你准备好了，点「加上」就行：",
                ),
            )
            d.putMessage(AssistantMessage(role = "user", content = "记住我不吃香菜", createdAt = t + 60_000))
            d.putMessage(AssistantMessage(role = "assistant", content = "好嘞，记住啦！以后给你推荐吃的都不放香菜～\n[[sticker:ok]]", createdAt = t + 63_000))
            Memories.saveProfile(container, Memories.Profile(gender = "女", birthYear = 1968, heightCm = 160, weightKg = 58.0, conditions = "高血压", goal = "11 点前睡觉"))
            d.putMemory(Memory(text = "你不吃香菜", category = "diet"))
            d.putMemory(Memory(text = "你每天早上 8 点吃降压药", category = "health"))
            d.putMemory(Memory(text = "你最近睡得晚，想调整到 11 点前睡", category = "routine"))
        }
        ready = true
    }
    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
        if (ready) {
            if (memory) MemoryContent(container) else AssistantScreen(container, onBack)
        }
    }
}
