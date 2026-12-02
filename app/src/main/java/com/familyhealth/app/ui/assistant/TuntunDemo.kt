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
                .put(JSONObject().put("type", "habit").put("name", "睡前泡脚").put("times", JSONArray().put("21:30")).put("category", "sleep").put("remind", "notify").put("state", "done").put("undo", JSONObject().put("kind", "habit_delete").put("id", "demo")))
            d.putMessage(AssistantMessage(role = "user", content = "最近老是睡不好，明早8点提醒我吃药，再帮我加个睡前泡脚的打卡", createdAt = t))
            d.putMessage(
                AssistantMessage(
                    role = "assistant", createdAt = t + 5000, actions = actions.toString(),
                    content = "这几天你平均 0:40 才睡，比上周晚了快一个小时，难怪睡不踏实 🌙\n睡前泡脚 15 分钟能帮身体放松，我帮你准备好了，点「确认」就好：",
                ),
            )
            d.putMessage(AssistantMessage(role = "user", content = "[[photo:/demo.jpg]]\n中午吃的这个，帮我记一下", createdAt = t + 30_000))
            d.putMessage(
                AssistantMessage(
                    role = "assistant", createdAt = t + 33_000,
                    actions = JSONArray().put(
                        JSONObject().put("type", "checkin").put("habit_id", "lunch").put("name", "午餐").put("category", "meal")
                            .put("foods", JSONArray().put("番茄炒蛋").put("米饭").put("清炒油麦菜")).put("note", "七分饱").put("state", "pending"),
                    ).toString(),
                    content = "看起来是番茄炒蛋、一碗米饭和清炒油麦菜，荤素搭配挺好的 👍 帮你记到午餐里：",
                ),
            )
            d.putMessage(AssistantMessage(role = "user", content = "记住我不吃香菜", createdAt = t + 60_000))
            d.putMessage(AssistantMessage(role = "assistant", content = "好嘞，记住啦！以后给你推荐吃的都不放香菜～\n[[sticker:ok]]", createdAt = t + 63_000))
            val first = """
                关于你
                你今年 58 岁，有高血压，每天早上 8 点吃一片降压药。

                饮食
                口味偏清淡，早饭常喝小米粥。
                """.trimIndent()
            Memories.save(container, first, Memories.Source.CHAT, "记下了你的年龄、血压情况和饮食口味")
            Memories.save(
                container,
                """
                关于你
                你今年 58 岁，有高血压，每天早上 8 点吃一片降压药。家里有老伴和一个在外地工作的女儿。

                饮食
                你不吃香菜，口味偏清淡，早饭常喝小米粥。最近（12 月）在少吃咸菜。

                作息
                你最近睡得晚，常到 0 点以后，想调整到 11 点前睡。午饭后喜欢散步半小时。

                豚豚的小提醒
                聊到吃的时候避开香菜；晚上 10 点半以后提醒你准备睡觉。
                """.trimIndent(),
                Memories.Source.CHAT,
                "记住了你不吃香菜，想 11 点前睡",
            )
        }
        ready = true
    }
    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
        if (ready) {
            if (memory) MemoryContent(container) else AssistantScreen(container, onBack)
        }
    }
}
