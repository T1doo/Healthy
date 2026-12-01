package com.familyhealth.app.ui.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.reminder.Briefing
import com.familyhealth.app.reminder.Reminders
import androidx.compose.runtime.collectAsState
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlin.math.cos
import kotlin.math.sin

private data class Bubble(val fromMe: Boolean, val text: String)

/**
 * The personal health helper: a chat that answers from the person's own records.
 * Free questions go to the shared AI model; quick topics and offline use answer locally.
 */
@Composable
fun AssistantScreen(container: AppContainer, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val bubbles = remember { mutableStateListOf<Bubble>() }
    var insights by remember { mutableStateOf<Insights?>(null) }
    var typing by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val list = rememberLazyListState()

    LaunchedEffect(Unit) {
        val i = Insights.load(container)
        insights = i
        typing = true
        delay(500)
        typing = false
        bubbles += Bubble(false, i.greeting())
    }
    LaunchedEffect(bubbles.size, typing) {
        val last = bubbles.size + (if (typing) 1 else 0)
        if (last > 0) list.animateScrollToItem(last)
    }

    var showPlan by remember { mutableStateOf(false) }
    val session by container.cloud.session.collectAsState()

    fun ask(question: String, topic: Insights.Topic?) {
        if (typing || question.isBlank()) return
        val q = question.trim()
        val history = bubbles.takeLast(11).map { (if (it.fromMe) "user" else "assistant") to it.text } + ("user" to q)
        bubbles += Bubble(true, q)
        scope.launch {
            typing = true
            val fresh = Insights.load(container).also { insights = it }
            val local = {
                (topic ?: Insights.route(q))?.let { fresh.answer(it) }
                    ?: "这个问题我暂时还答不上来 🙈\n我可以根据你的打卡记录回答：今天进度、这周回顾、喝水、心情和小建议。"
            }
            // Quick-topic chips stay instant and offline; free questions go to the shared model when signed in.
            val reply = if (topic == null && session != null) {
                try {
                    container.cloud.askAssistant(history.drop(1), fresh.context())
                } catch (e: CloudException) {
                    when (e.code) {
                        503 -> local()
                        429 -> "今天和我聊得有点多啦，明天再来找我吧 🌙\n先给你看看本地的小结：\n\n" + local()
                        else -> "网络好像不太顺畅，先用本地记录回答你：\n\n" + local()
                    }
                } catch (e: Exception) {
                    "网络好像不太顺畅，先用本地记录回答你：\n\n" + local()
                }
            } else {
                delay(450L + (q.length * 12L).coerceAtMost(400L))
                if (topic == null && session == null) local() + "\n\n（登录后可以随便问我问题哦）" else local()
            }
            typing = false
            bubbles += Bubble(false, reply)
        }
    }

    val ctx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    if (showPlan) BriefingSheet(onDismiss = { showPlan = false }) { c ->
        Briefing.save(ctx, c)
        container.scope.launch { Reminders.rescheduleAll(ctx) }
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("健康小助手", onBack) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(40.dp).pressable { showPlan = true }.clip(CircleShape).background(Color.White),
            ) { SvgIcon(IconPaths.BELL, Palette.Ink, size = 20.dp, stroke = 2f) }
        }
        LazyColumn(
            state = list,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            item(key = "hero") {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).appear(0)) {
                    Orb()
                    Spacer(Modifier.size(10.dp))
                    Text("你的专属健康小助手", style = Type.Section)
                    Spacer(Modifier.size(4.dp))
                    Text("读懂你的打卡记录，陪你一起变健康", style = Type.Small, textAlign = TextAlign.Center)
                }
            }
            itemsIndexed(bubbles) { _, b -> ChatBubble(b, Modifier.animateItem()) }
            if (typing) item(key = "typing") { Typing() }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        ) {
            Insights.Topic.entries.forEach { t ->
                Text(
                    t.label, fontSize = 14.sp, color = Palette.Ink,
                    modifier = Modifier
                        .pressable(pressedScale = 0.92f) { ask(t.label, t) }
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White)
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                )
            }
        }
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.fillMaxWidth().background(Color.White).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars)).padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            InputBox(text, { text = it }, "问问小助手…", modifier = Modifier.weight(1f), singleLine = false, minHeight = 44.dp, maxLength = 200)
            AnimatedVisibility(text.isNotBlank(), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .size(44.dp)
                        .pressable(pressedScale = 0.86f) { ask(text, null); text = "" }
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Category.Mood.color, Category.Sleep.color))),
                ) { SvgIcon("M5 12h14M13 6l6 6l-6 6", Color.White, size = 20.dp, stroke = 2.4f) }
            }
        }
    }
}

@Composable
private fun ChatBubble(b: Bubble, modifier: Modifier) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = if (b.fromMe) Arrangement.End else Arrangement.Start,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (!b.fromMe) {
            MiniOrb()
            Spacer(Modifier.width(8.dp))
        }
        Text(
            b.text,
            fontSize = 15.sp,
            lineHeight = 23.sp,
            color = if (b.fromMe) Color.White else Palette.Ink,
            modifier = Modifier
                .widthIn(max = 290.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = if (b.fromMe) 18.dp else 6.dp, topEnd = if (b.fromMe) 6.dp else 18.dp,
                        bottomStart = 18.dp, bottomEnd = 18.dp,
                    ),
                )
                .background(if (b.fromMe) Palette.Ink else Color.White)
                .padding(horizontal = 14.dp, vertical = 11.dp),
        )
    }
}

@Composable
private fun MiniOrb() {
    val colors = listOf(Category.Mood.color, Category.Sun.color, Category.Water.color, Category.Sleep.color)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(32.dp).clip(CircleShape).background(Brush.sweepGradient(colors + colors.first())),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(26.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.9f)),
        ) { SvgIcon(IconPaths.SPARK, Palette.Ink, size = 14.dp, stroke = 2f) }
    }
}

/** Three dots bobbing one after another while the helper "thinks". */
@Composable
private fun Typing() {
    val t = rememberInfiniteTransition(label = "typing")
    val phase by t.animateFloat(0f, 3f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "phase")
    Row(verticalAlignment = Alignment.CenterVertically) {
        MiniOrb()
        Spacer(Modifier.width(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(Color.White).padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            repeat(3) { i ->
                val lift = (1f - kotlin.math.abs(((phase - i + 3f) % 3f) - 0.5f) * 2f).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .graphicsLayer { translationY = -4.dp.toPx() * lift }
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(Palette.Faint.copy(alpha = 0.5f + 0.5f * lift)),
                )
            }
        }
    }
}

/** A soft, breathing gradient orb with small lights circling it. */
@Composable
private fun Orb() {
    val t = rememberInfiniteTransition(label = "orb")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "turn")
    val breathe by t.animateFloat(0.94f, 1.06f, infiniteRepeatable(tween(2200), RepeatMode.Reverse), label = "breathe")
    val colors = listOf(Category.Mood.color, Category.Sun.color, Category.Water.color, Category.Sleep.color)
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(112.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2 - 8.dp.toPx()
            colors.forEachIndexed { i, c ->
                val a = Math.toRadians((turn + i * 90.0))
                drawCircle(c.copy(alpha = 0.8f), 5.dp.toPx(), center + Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat()))
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(72.dp)
                .graphicsLayer { scaleX = breathe; scaleY = breathe; rotationZ = turn }
                .clip(CircleShape)
                .background(Brush.sweepGradient(colors + colors.first())),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(60.dp).graphicsLayer { rotationZ = -turn }.clip(CircleShape).background(Color.White.copy(alpha = 0.88f)),
            ) { SvgIcon(IconPaths.SPARK, Palette.Ink, size = 32.dp, stroke = 1.8f) }
        }
    }
}

/** Morning and evening summary settings: a toggle and a time for each. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun BriefingSheet(onDismiss: () -> Unit, onSave: (Briefing.Config) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var c by remember { mutableStateOf(Briefing.config(ctx)) }
    fun update(n: Briefing.Config) { c = n; onSave(n) }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Bg) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("每日小结", style = Type.Section)
            Spacer(Modifier.height(4.dp))
            Text("小助手会在设定的时间发通知，告诉你还有哪些待办没完成、今天打卡和心情怎么样。", style = Type.Small)
            Spacer(Modifier.height(16.dp))
            Card {
                BriefRow("☀️", "早安小结", "今天的安排和待办", c.morningOn, c.morning, { update(c.copy(morningOn = it)) }) { update(c.copy(morning = it)) }
                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Palette.Track))
                BriefRow("🌙", "晚间回顾", "今天的完成情况和小建议", c.eveningOn, c.evening, { update(c.copy(eveningOn = it)) }) { update(c.copy(evening = it)) }
            }
        }
    }
}

@Composable
private fun BriefRow(
    emoji: String, title: String, sub: String, on: Boolean, at: java.time.LocalTime,
    onToggle: (Boolean) -> Unit, onTime: (java.time.LocalTime) -> Unit,
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text(emoji, fontSize = 24.sp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            Text(sub, style = Type.Small)
        }
        Text(
            "%02d:%02d".format(at.hour, at.minute),
            fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            color = if (on) Palette.Ink else Palette.Faint,
            modifier = Modifier
                .pressable {
                    android.app.TimePickerDialog(ctx, { _, h, m -> onTime(java.time.LocalTime.of(h, m)) }, at.hour, at.minute, true).show()
                }
                .clip(RoundedCornerShape(10.dp))
                .background(Palette.Bg)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
        Spacer(Modifier.width(10.dp))
        androidx.compose.material3.Switch(
            checked = on, onCheckedChange = onToggle,
            colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Palette.SwitchOn, checkedThumbColor = Color.White),
        )
    }
}
