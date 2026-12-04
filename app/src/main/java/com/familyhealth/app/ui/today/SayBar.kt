package com.familyhealth.app.ui.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.AppContainer
import com.familyhealth.app.ai.Action
import com.familyhealth.app.ai.Ask
import com.familyhealth.app.ai.Reply
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.data.AssistantMessage
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.assistant.Insights
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TuntunAvatar
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.family.ChatGreen
import com.familyhealth.app.ui.theme.Palette
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Debug screenshots only: an answer to show as if 豚豚 had just replied. */
internal val LocalSayPreview = androidx.compose.runtime.staticCompositionLocalOf<AssistantMessage?> { null }

/**
 * 说一句就记: tell 豚豚 one sentence right on 今天 ("中午吃了米饭青菜", "喝了一杯水") and it is recorded
 * without opening the chat. Simple records are written at once with 撤销; anything that needs a 确认
 * (to-dos, reminders, …) opens the chat. The exchange is kept in the chat with 豚豚 too.
 */
@Composable
fun SayBar(container: AppContainer, onOpenTuntun: (quick: String?) -> Unit, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var text by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    /** 豚豚's answer so far, and the saved message once it is done. */
    val preview = LocalSayPreview.current
    var reply by remember { mutableStateOf(preview?.content) }
    var saved by remember { mutableStateOf(preview) }

    fun send() {
        val q = text.trim()
        if (q.isEmpty() || busy) return
        if (container.cloud.session.value == null) {
            // Without an account there is no AI: the chat answers from the phone's records.
            onOpenTuntun(null); return
        }
        text = ""
        focus.clearFocus()
        busy = true
        reply = ""
        saved = null
        scope.launch {
            val d = container.db.sync()
            val past = d.recentChat(16)
            d.putMessage(AssistantMessage(role = "user", content = q))
            val answer = try {
                val a = Ask.ai(container, q, null, Insights.load(container), past) { delta -> reply = (reply ?: "") + delta }
                Ask.autoRun(container, context, a.actions)
                a
            } catch (e: CloudException) {
                Ask.Answer(e.message?.takeIf { it.isNotBlank() } ?: "豚豚暂时连不上，等一下再试试", JSONArray())
            } catch (e: Exception) {
                Ask.Answer("网络好像不太顺畅，等一下再试试", JSONArray())
            }
            val m = AssistantMessage(role = "assistant", content = answer.text, actions = answer.actions.toString())
            d.putMessage(m)
            saved = m
            reply = answer.text
            busy = false
        }
    }

    fun undo(index: Int) {
        val m = saved ?: return
        scope.launch {
            val d = container.db.sync()
            val cur = d.message(m.uid) ?: m
            val arr = runCatching { JSONArray(cur.actions) }.getOrDefault(JSONArray())
            val a = arr.optJSONObject(index) ?: return@launch
            val u = a.optJSONObject("undo") ?: return@launch
            runCatching { Action.undo(container, context, u) }.onSuccess {
                a.put("state", Action.UNDONE).remove("undo")
                val next = cur.copy(actions = arr.toString(), dirty = true, updatedAt = System.currentTimeMillis())
                d.putMessage(next)
                saved = next
            }
        }
    }

    Card(modifier.animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp)) {
            TuntunAvatar(34.dp, onTap = { onOpenTuntun(null) })
            Spacer(Modifier.width(8.dp))
            InputBox(
                text, { text = it }, "跟豚豚说一句，比如「午饭吃了米饭青菜」",
                modifier = Modifier.weight(1f), minHeight = 42.dp, fontSize = 14, cursor = ChatGreen, maxLength = 200,
            )
            Spacer(Modifier.width(8.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).pressable(pressedScale = 0.86f) {
                    if (text.isNotBlank()) send() else onOpenTuntun("photo")
                }.clip(CircleShape).background(if (text.isNotBlank()) ChatGreen else Palette.Field),
            ) {
                if (text.isNotBlank()) SvgIcon("M5 12h14M13 6l6 6l-6 6", Color.White, size = 19.dp, stroke = 2.4f)
                else SvgIcon(IconPaths.CAMERA, Palette.Ink, size = 19.dp, stroke = 2f)
            }
        }
        AnimatedVisibility(reply != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            val shown = Reply.visible(reply.orEmpty())
            val actions = remember(saved) { saved?.let { runCatching { JSONArray(it.actions) }.getOrNull() } ?: JSONArray() }
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        shown.ifEmpty { "豚豚想一想…" } + if (busy) " ▍" else "",
                        fontSize = 14.sp, lineHeight = 21.sp, color = Palette.Ink, maxLines = 4, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(topStart = 4.dp, topEnd = 14.dp, bottomStart = 14.dp, bottomEnd = 14.dp))
                            .background(Palette.Field).padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                    if (!busy) Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(start = 6.dp).size(28.dp).pressable { reply = null; saved = null }.clip(CircleShape),
                    ) { SvgIcon(IconPaths.CLOSE, Palette.Faint, size = 12.dp, stroke = 2.2f) }
                }
                var waiting = 0
                for (i in 0 until actions.length()) {
                    val a = actions.optJSONObject(i) ?: continue
                    when (a.optString("state")) {
                        Action.DONE, Action.UNDONE -> RecordedRow(a, onUndo = { undo(i) })
                        Action.PENDING -> waiting++
                    }
                }
                if (waiting > 0 || shown.length > 120) Text(
                    if (waiting > 0) "还有 $waiting 件事要你确认 ›" else "去和豚豚接着聊 ›",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = ChatGreen,
                    modifier = Modifier.pressable { onOpenTuntun(null) }.padding(vertical = 2.dp),
                )
            }
        }
    }
}

/** One thing 豚豚 just wrote down, with 撤销. */
@Composable
private fun RecordedRow(a: JSONObject, onUndo: () -> Unit) {
    val look = Action.look(a)
    val undone = a.optString("state") == Action.UNDONE
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (undone) Palette.Field else look.category.tint.copy(alpha = 0.5f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(Color.White),
        ) { SvgIcon(look.icon, look.category.color, size = 16.dp, stroke = 2.2f) }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (undone) "已撤销 · " else "已记下 · ") + look.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (undone) Palette.Faint else Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (look.detail.isNotEmpty() && !undone) Text(look.detail, fontSize = 12.sp, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AnimatedVisibility(!undone, enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.pressable(onClick = onUndo).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                SvgIcon(IconPaths.UNDO, Palette.Faint, size = 12.dp, stroke = 2.2f)
                Spacer(Modifier.width(3.dp))
                Text("撤销", fontSize = 12.sp, color = Palette.Ink)
            }
        }
    }
}
