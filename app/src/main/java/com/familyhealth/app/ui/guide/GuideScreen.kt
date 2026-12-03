package com.familyhealth.app.ui.guide

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.familyhealth.app.R
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.Tuntun
import com.familyhealth.app.ui.components.pressable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.absoluteValue
import kotlin.math.cos
import kotlin.math.sin

/** Handwriting for the letter body and a round, playful face for titles. Both are OFL fonts, subset to the guide's text. */
private val Hand = FontFamily(Font(R.font.guide_hand))
private val Cute = FontFamily(Font(R.font.guide_title))

private val Paper = Color(0xFFFFFAF0)
private val PaperLine = Color(0xFFF1E4CC)
private val InkBrown = Color(0xFF5B4636)
private val InkSoft = Color(0xFF9A8270)

private data class Letter(
    val stamp: String,
    val title: String,
    val lines: List<String>,
    val sign: String?,
    val tape: Color,
    val accent: Color,
    val bg: List<Color>,
    val pose: Pose,
)

private val letters = listOf(
    Letter(
        "💌", "你好呀，我是豚豚",
        listOf(
            "亲爱的你：",
            "我是一只头顶小嫩芽的水豚，大家都叫我豚豚。",
            "往后就由我陪你和家人一起，好好吃饭、好好睡觉、好好生活啦。",
            "接下来几张小卡片，我带你慢慢逛一逛～",
        ),
        "豚豚", Color(0xFFFFB3C7), Color(0xFFFF6F91), listOf(Color(0xFFFFE9EF), Color(0xFFFFF6E5)), Pose.Hello,
    ),
    Letter(
        "☀️", "「今天」是我们的小本子",
        listOf(
            "吃饭、喝水、运动、睡觉、心情，每天要做的事都记在这里。",
            "点一下就完成，还能写几句小备注给我看。",
            "想让我提醒的，点一下小铃铛选个时间，到点我就轻轻叫你，重要的还能响铃。",
        ),
        null, Color(0xFFFFD66B), Color(0xFFFF9F1C), listOf(Color(0xFFFFF4D6), Color(0xFFFFFBEF)), Pose.Drink,
    ),
    Letter(
        "📅", "待办和日历",
        listOf(
            "底部的「待办」里记下要做的事，能设成「仅自己」看，或者「家人可见」。",
            "日历里能切换总览、心情、待办，看看这个月过得怎么样。",
            "开心的日子，我会帮你点亮哦。",
        ),
        null, Color(0xFFA8E6CF), Color(0xFF2BB673), listOf(Color(0xFFE6F8EF), Color(0xFFF7FFF9)), Pose.Reminder,
    ),
    Letter(
        "🏡", "一家人在一起",
        listOf(
            "用手机号注册，创建家庭，或者用邀请码加入。",
            "群聊里能发文字、照片和表情包，还能自己做表情、逛表情商店。",
            "「群空间」里看得到每个人的打卡、心情和公开的待办，我们互相提醒，一起变好。",
        ),
        null, Color(0xFFB9C6FF), Color(0xFF5B6CFF), listOf(Color(0xFFEAEFFF), Color(0xFFF8F9FF)), Pose.Love,
    ),
    Letter(
        "✨", "有事就问豚豚",
        listOf(
            "想知道最近睡得好不好、水喝够没有，直接问我就行。",
            "我会读懂你的记录，帮你看看最近的状态。",
            "每天早晚我还会给你送一份小结，时间点我右上角的铃铛就能调。",
        ),
        null, Color(0xFFD7C4FF), Color(0xFF9B6BFF), listOf(Color(0xFFF2EBFF), Color(0xFFFDFBFF)), Pose.Think,
    ),
    Letter(
        "🌷", "最后的悄悄话",
        listOf(
            "就这些啦！",
            "愿你每天都元气满满，也愿家人都平平安安。",
            "想再看这封信，就去「我的 → 使用指南」找我。",
        ),
        "爱你的 豚豚", Color(0xFFFFC9A8), Color(0xFFFF7A59), listOf(Color(0xFFFFEDE3), Color(0xFFFFFAF5)), Pose.Goodnight,
    ),
)

object Guide {
    private const val PREFS = "guide"
    fun seen(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("seen", false)
    fun markSeen(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("seen", true).apply()
}

/** The welcome guide: a stack of handwritten letter cards to swipe through. */
@Composable
fun GuideScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { letters.size }
    val scope = rememberCoroutineScope()
    val page = pager.currentPage
    val last = page == letters.lastIndex
    // Background blends between neighbouring letters as you swipe.
    val pos = pager.currentPage + pager.currentPageOffsetFraction
    val a = letters[pos.toInt().coerceIn(0, letters.lastIndex)]
    val b = letters[(pos.toInt() + 1).coerceIn(0, letters.lastIndex)]
    val f = (pos - pos.toInt()).coerceIn(0f, 1f)
    val top = androidx.compose.ui.graphics.lerp(a.bg[0], b.bg[0], f)
    val bottom = androidx.compose.ui.graphics.lerp(a.bg[1], b.bg[1], f)

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(top, bottom)))) {
        Confetti(Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().statusBarsPadding().windowInsetsPadding(WindowInsets.navigationBars)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${page + 1} / ${letters.size}", fontFamily = Cute, fontSize = 16.sp, color = InkSoft)
                Spacer(Modifier.weight(1f))
                if (!last) Text("跳过", fontFamily = Cute, fontSize = 16.sp, color = InkSoft, modifier = Modifier.pressable(onClick = onDone).padding(8.dp))
            }
            HorizontalPager(
                state = pager,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 26.dp),
                pageSpacing = 14.dp,
                modifier = Modifier.weight(1f),
            ) { i ->
                val off = ((pager.currentPage - i) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
                LetterCard(
                    letters[i], visible = pager.currentPage == i, tilt = if (i % 2 == 0) -1.6f else 1.4f,
                    modifier = Modifier.graphicsLayer {
                        val s = lerp(1f, 0.9f, off)
                        scaleX = s; scaleY = s
                        alpha = lerp(1f, 0.55f, off)
                        rotationZ = lerp(0f, if (i % 2 == 0) -4f else 4f, off)
                    },
                )
            }
            HeartDots(letters.size, page, letters[page].accent)
            Spacer(Modifier.height(18.dp))
            val accent = letters[page].accent
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(horizontal = 40.dp)
                    .fillMaxWidth()
                    .height(54.dp)
                    .pressable(pressedScale = 0.95f) {
                        if (last) onDone() else scope.launch { pager.animateScrollToPage(page + 1) }
                    }
                    .shadow(10.dp, RoundedCornerShape(27.dp), ambientColor = accent, spotColor = accent)
                    .clip(RoundedCornerShape(27.dp))
                    .background(accent),
            ) {
                Text(if (last) "开始使用 ♡" else "下一页", fontFamily = Cute, fontSize = 20.sp, color = Color.White)
            }
            Spacer(Modifier.height(22.dp))
        }
    }
}

@Composable
private fun LetterCard(l: Letter, visible: Boolean, tilt: Float, modifier: Modifier) {
    Box(modifier.fillMaxSize().padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .graphicsLayer { rotationZ = tilt }
                .fillMaxWidth()
                .fillMaxSize(0.96f)
                .shadow(14.dp, RoundedCornerShape(18.dp), ambientColor = InkBrown.copy(alpha = 0.3f), spotColor = InkBrown.copy(alpha = 0.3f))
                .clip(RoundedCornerShape(18.dp))
                .background(Paper),
        ) {
            // Ruled lines and a red margin like letter paper.
            Canvas(Modifier.fillMaxSize()) {
                val gap = 34.dp.toPx()
                var y = 118.dp.toPx()
                while (y < size.height - 20.dp.toPx()) {
                    drawLine(PaperLine, Offset(18.dp.toPx(), y), Offset(size.width - 18.dp.toPx(), y), 1.2.dp.toPx())
                    y += gap
                }
                drawLine(l.accent.copy(alpha = 0.25f), Offset(40.dp.toPx(), 0f), Offset(40.dp.toPx(), size.height), 1.dp.toPx())
                doodles(l.accent)
            }
            // The letter scrolls when it is longer than the card, so no line is ever cut off.
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                val minH = maxHeight
                Column(
                    verticalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = minH)
                        .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                ) {
                    Column(Modifier.padding(start = 52.dp, end = 22.dp, top = 48.dp)) {
                        Reveal(visible, 0) {
                            // Leave room on the right for the stamp.
                            Text(l.title, fontFamily = Cute, fontSize = 25.sp, color = InkBrown, lineHeight = 32.sp, modifier = Modifier.padding(end = 70.dp))
                        }
                        Spacer(Modifier.height(16.dp))
                        l.lines.forEachIndexed { i, line ->
                            Reveal(visible, i + 1) {
                                Text(line, fontFamily = Hand, fontSize = 20.sp, lineHeight = 32.sp, color = InkBrown, modifier = Modifier.padding(bottom = 4.dp))
                            }
                        }
                    }
                    // 豚豚 signs each letter from the bottom corner.
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 24.dp, top = 8.dp, bottom = 12.dp),
                    ) {
                        Reveal(visible, l.lines.size + 1) { Tuntun(l.pose, 100.dp) }
                        Spacer(Modifier.weight(1f))
                        if (l.sign != null) {
                            Reveal(visible, l.lines.size + 2) {
                                Text("—— ${l.sign}", fontFamily = Hand, fontSize = 22.sp, color = InkSoft, modifier = Modifier.padding(bottom = 16.dp))
                            }
                        }
                    }
                }
            }
            Stamp(l.stamp, l.accent, visible, Modifier.align(Alignment.TopEnd).padding(top = 14.dp, end = 14.dp))
        }
        Tape(l.tape, Modifier.align(Alignment.TopCenter).offset(y = 6.dp))
    }
}

/** Fades and lifts a line in, one after another, each time its card comes into view. */
@Composable
private fun Reveal(visible: Boolean, index: Int, content: @Composable () -> Unit) {
    val p = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            delay(120L + index * 170L)
            p.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 120f))
        } else p.snapTo(0f)
    }
    Box(Modifier.graphicsLayer { alpha = p.value; translationY = (1f - p.value) * 14.dp.toPx() }) { content() }
}

/** A strip of washi tape holding the card, with soft diagonal stripes. */
@Composable
private fun Tape(color: Color, modifier: Modifier) {
    Canvas(modifier.size(110.dp, 30.dp).graphicsLayer { rotationZ = -3f }) {
        drawRect(color.copy(alpha = 0.75f))
        val step = 12.dp.toPx()
        var x = -size.height
        while (x < size.width) {
            drawLine(Color.White.copy(alpha = 0.35f), Offset(x, size.height), Offset(x + size.height, 0f), 4.dp.toPx())
            x += step
        }
    }
}

/** A postage stamp with a scalloped edge that thumps down when the card appears. */
@Composable
private fun Stamp(emoji: String, color: Color, visible: Boolean, modifier: Modifier) {
    val s = remember { Animatable(1.6f) }
    LaunchedEffect(visible) {
        if (visible) {
            s.snapTo(1.6f); delay(260)
            s.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 300f))
        }
    }
    Box(modifier.size(62.dp).graphicsLayer { scaleX = s.value; scaleY = s.value; rotationZ = 8f; alpha = ((1.6f - s.value) / 0.6f).coerceIn(0.3f, 1f) }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = 3.dp.toPx()
            drawRect(Color.White)
            // Perforations.
            var t = r
            while (t < size.width) {
                listOf(Offset(t, 0f), Offset(t, size.height), Offset(0f, t), Offset(size.width, t)).forEach { drawCircle(Paper, r, it) }
                t += r * 3
            }
            drawRect(color.copy(alpha = 0.18f), Offset(7.dp.toPx(), 7.dp.toPx()), Size(size.width - 14.dp.toPx(), size.height - 14.dp.toPx()))
            drawRect(color.copy(alpha = 0.6f), Offset(7.dp.toPx(), 7.dp.toPx()), Size(size.width - 14.dp.toPx(), size.height - 14.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f))))
        }
        Text(emoji, fontSize = 24.sp)
    }
}

/** Little hand-drawn hearts, stars and a flower in the card's corners. */
private fun DrawScope.doodles(color: Color) {
    val c = color.copy(alpha = 0.55f)
    val w = 1.6.dp.toPx()
    heart(Offset(58.dp.toPx(), 30.dp.toPx()), 8.dp.toPx(), c, w)
    star(Offset(size.width - 92.dp.toPx(), 34.dp.toPx()), 5.dp.toPx(), c, w)
}

private fun DrawScope.heart(at: Offset, r: Float, color: Color, w: Float) {
    val p = Path().apply {
        moveTo(at.x, at.y + r * 0.9f)
        cubicTo(at.x - r * 1.6f, at.y - r * 0.2f, at.x - r * 0.6f, at.y - r * 1.3f, at.x, at.y - r * 0.4f)
        cubicTo(at.x + r * 0.6f, at.y - r * 1.3f, at.x + r * 1.6f, at.y - r * 0.2f, at.x, at.y + r * 0.9f)
    }
    drawPath(p, color, style = Stroke(w))
}

private fun DrawScope.star(at: Offset, r: Float, color: Color, w: Float) {
    val p = Path()
    for (i in 0 until 10) {
        val rr = if (i % 2 == 0) r else r * 0.45f
        val a = -PI / 2 + i * PI / 5
        val pt = Offset(at.x + (cos(a) * rr).toFloat(), at.y + (sin(a) * rr).toFloat())
        if (i == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
    }
    p.close()
    drawPath(p, color, style = Stroke(w))
}

private fun DrawScope.flower(at: Offset, r: Float, color: Color, w: Float) {
    for (i in 0 until 5) {
        rotate(i * 72f, at) { drawOval(color, Offset(at.x - r * 0.45f, at.y - r * 1.6f), Size(r * 0.9f, r * 1.3f), style = Stroke(w)) }
    }
    drawCircle(color, r * 0.3f, at)
}

/** Hearts for page dots: the current one grows and fills in. */
@Composable
private fun HeartDots(count: Int, current: Int, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        repeat(count) { i ->
            val size by animateDpAsState(if (i == current) 18.dp else 10.dp, spring(dampingRatio = 0.5f), label = "dot")
            Canvas(Modifier.size(size)) {
                val r = this.size.minDimension / 2.2f
                val at = Offset(center.x, center.y + r * 0.1f)
                val p = Path().apply {
                    moveTo(at.x, at.y + r * 0.9f)
                    cubicTo(at.x - r * 1.6f, at.y - r * 0.2f, at.x - r * 0.6f, at.y - r * 1.3f, at.x, at.y - r * 0.4f)
                    cubicTo(at.x + r * 0.6f, at.y - r * 1.3f, at.x + r * 1.6f, at.y - r * 0.2f, at.x, at.y + r * 0.9f)
                }
                if (i == current) drawPath(p, color) else drawPath(p, InkSoft.copy(alpha = 0.35f))
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

/** Slow drifting confetti dots behind the cards. */
@Composable
private fun Confetti(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "confetti")
    val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(16000, easing = LinearEasing), RepeatMode.Restart), label = "p")
    val colors = listOf(Color(0xFFFFB3C7), Color(0xFFFFD66B), Color(0xFFA8E6CF), Color(0xFFB9C6FF), Color(0xFFD7C4FF))
    Canvas(modifier) {
        repeat(22) { i ->
            val seed = i * 9301 + 49297
            val x = (seed % 1000) / 1000f * size.width
            val speed = 0.6f + (seed % 7) / 10f
            val y = ((((seed % 613) / 613f) + p * speed) % 1f) * (size.height + 40f) - 20f
            val sway = sin((p * 2 * PI * 2 + i).toFloat()) * 12.dp.toPx()
            drawCircle(colors[i % colors.size].copy(alpha = 0.45f), (3 + i % 4).dp.toPx(), Offset(x + sway, y))
        }
    }
}
