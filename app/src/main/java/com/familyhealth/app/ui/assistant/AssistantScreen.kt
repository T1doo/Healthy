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
 * A real AI model plugs in behind the same page later.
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

    fun ask(question: String, topic: Insights.Topic?) {
        if (typing || question.isBlank()) return
        bubbles += Bubble(true, question.trim())
        scope.launch {
            typing = true
            val fresh = Insights.load(container).also { insights = it }
            delay(450L + (question.length * 12L).coerceAtMost(400L))
            typing = false
            val t = topic ?: Insights.route(question)
            bubbles += Bubble(
                false,
                t?.let { fresh.answer(it) }
                    ?: "这个问题我暂时还答不上来 🙈\n现在我只会根据你的打卡记录回答：今天进度、这周回顾、喝水、心情和小建议。\n以后接入真正的 AI，就能随便问啦。",
            )
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("健康小助手", onBack)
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
