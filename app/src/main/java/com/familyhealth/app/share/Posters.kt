package com.familyhealth.app.share

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.ui.components.Pose
import java.time.LocalDate

/**
 * The three share posters, drawn at a fixed 375 × 667 so they look the same on every phone.
 * The share page renders them at 3× (1125 × 2001 px) for WeChat.
 */
object PosterSize {
    val W = 375.dp
    val H = 667.dp
}

private val Serif = FontFamily.Serif
private val Brown = Color(0xFF3B2A1E)
private const val WEEK = "一二三四五六日"

@Composable
fun Poster(spec: PosterSpec, link: String?) {
    when (spec) {
        is DaySpec -> DayPoster(spec, link)
        is StreakSpec -> StreakPoster(spec, link)
        is WeekSpec -> WeekPoster(spec, link)
    }
}

@Composable
private fun Mascot(pose: Pose, width: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(pose.res), pose.label, modifier.size(width), contentScale = ContentScale.Fit)
}

/* ------------------------------------------------------------------ A · 今日日签 */

@Composable
private fun DayPoster(s: DaySpec, link: String?) {
    Box(
        Modifier.size(PosterSize.W, PosterSize.H)
            .background(Brush.linearGradient(listOf(Color(0xFFF6FBEF), Color(0xFFE3F2D6), Color(0xFFCFE8C2)), start = Offset(0f, 0f), end = Offset(600f, 2100f)))
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(Color(0xE6FFF6D6), Color(0x00FFF6D6)), Offset(50.dp.toPx(), 70.dp.toPx()), 170.dp.toPx()), 170.dp.toPx(), Offset(50.dp.toPx(), 70.dp.toPx()))
                drawCircle(Brush.radialGradient(listOf(Color(0xB3BFE3B0), Color(0x00BFE3B0)), Offset(size.width, 360.dp.toPx()), 160.dp.toPx()), 160.dp.toPx(), Offset(size.width, 360.dp.toPx()))
            },
    ) {
        Kicker("TUNTUN DAILY · 豚豚日签", Color(0xFF6E9A5A), Modifier.offset(26.dp, 28.dp))
        Row(Modifier.offset(24.dp, 40.dp), verticalAlignment = Alignment.Bottom) {
            Text("%02d.%02d".format(s.date.monthValue, s.date.dayOfMonth), fontSize = 46.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF26401C), letterSpacing = (-1).sp)
            Text("星期" + WEEK[s.date.dayOfWeek.value - 1], fontSize = 14.sp, color = Color(0xFF5E8350), fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 8.dp, bottom = 9.dp))
        }
        val full = s.total > 0 && s.done == s.total
        val head = when {
            full -> "也很棒！"
            s.done * 2 >= s.total && s.total > 0 -> "在变好～"
            else -> "慢慢来"
        }
        Text(
            "${s.name}的今天\n$head",
            fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 25.sp, lineHeight = 34.sp, color = Color(0xFF1F2E18),
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(26.dp, 104.dp).widthIn(max = 190.dp),
        )
        Row(Modifier.offset(26.dp, 178.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("✓ 完成 ${s.done} / ${s.total} 项", Color.White, Color(0xFF3E6B2C))
            if (s.streak > 1) Chip("🔥 连续 ${s.streak} 天", null, Color.White)
        }
        Mascot(if (full) Pose.Cheer else Pose.Hello, 178.dp, Modifier.align(Alignment.TopEnd).offset(6.dp, 30.dp))
        Sparkle(Modifier.offset(178.dp, 40.dp), 14)
        Sparkle(Modifier.offset(196.dp, 112.dp), 10)

        Column(
            Modifier.offset(y = 216.dp).padding(horizontal = 18.dp).fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.62f))
                .border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(22.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            s.tiles.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { TileView(it, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if (s.tiles.isEmpty()) Text("今天还没有要打卡的项目", fontSize = 13.sp, color = Color(0xFF8E8E93), modifier = Modifier.padding(8.dp))
            Spacer(Modifier.height(2.dp))
            Quote(s.quote, Brush.horizontalGradient(listOf(Color(0xFFFFF8EC), Color(0xFFFFF2DD))), Color(0xFF5A4632), Color(0xFFB07A45))
        }
        Footer(link, "在豚豚里看我今天的详细打卡\n顺手给我加个油", Color(0xFFCDE7C0))
    }
}

@Composable
private fun TileView(t: Tile, modifier: Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(start = 6.dp, end = 8.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(t.category.tint), contentAlignment = Alignment.BottomCenter) {
            Mascot(t.pose, 50.dp, Modifier.offset(y = 5.dp))
        }
        Spacer(Modifier.width(7.dp))
        Column {
            Text(t.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1D1A17), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (t.progress != null) {
                Box(Modifier.padding(top = 5.dp).width(70.dp).height(4.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFFEFEFF1))) {
                    Box(Modifier.fillMaxWidth(t.progress.coerceIn(0.04f, 1f)).height(4.dp).clip(RoundedCornerShape(3.dp)).background(t.category.color))
                }
            } else {
                Text(t.sub, fontSize = 10.5.sp, color = Color(0xFF9A9AA0), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/* ------------------------------------------------------------------ B · 连续成就 */

@Composable
private fun StreakPoster(s: StreakSpec, link: String?) {
    Box(
        Modifier.size(PosterSize.W, PosterSize.H)
            .background(
                Brush.radialGradient(
                    0f to Color(0xFFFFF4D8), 0.42f to Color(0xFFFFD38E), 0.78f to Color(0xFFFF9F5A), 1f to Color(0xFFF77F4A),
                    center = Offset(262f * 3, 146f * 3), radius = 560f * 3,
                ),
            ),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2, 150.dp.toPx())
            val r = 360.dp.toPx()
            val brush = Brush.radialGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.12f), Color.Transparent), c, r * 0.62f)
            for (i in 0 until 20) {
                rotate(i * 18f, c) {
                    val p = Path().apply {
                        moveTo(c.x, c.y)
                        lineTo(c.x + r, c.y)
                        lineTo(c.x + r * kotlin.math.cos(Math.toRadians(6.0)).toFloat(), c.y + r * kotlin.math.sin(Math.toRadians(6.0)).toFloat())
                        close()
                    }
                    drawPath(p, brush)
                }
            }
        }
        Kicker("NEW ACHIEVEMENT · 新成就", Color(0xFFA0480F), Modifier.align(Alignment.TopCenter).offset(y = 26.dp))
        val title = s.name + s.what
        Text(
            title, fontFamily = Serif, fontWeight = FontWeight.Bold, color = Color(0xFF5A2606),
            fontSize = if (title.length > 11) 18.sp else 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = 44.dp).padding(horizontal = 24.dp),
        )
        val pose = when {
            "康复" in s.what -> Pose.Rehab
            "喝水" in s.what || "饮水" in s.what -> Pose.Drink
            "吃" in s.what || "餐" in s.what || "饭" in s.what -> Pose.Eat
            "刷牙" in s.what || "洗漱" in s.what -> Pose.Brush
            "药" in s.what -> Pose.Medicine
            "起床" in s.what -> Pose.Wakeup
            "睡" in s.what -> Pose.Sleep
            "每天打卡" in s.what -> Pose.Cheer
            else -> Pose.Exercise
        }
        Mascot(pose, 196.dp, Modifier.align(Alignment.TopCenter).offset(y = 78.dp))
        Sparkle(Modifier.offset(72.dp, 120.dp), 14)
        Sparkle(Modifier.offset(290.dp, 96.dp), 18)
        Sparkle(Modifier.offset(300.dp, 200.dp), 10)
        Sparkle(Modifier.offset(60.dp, 220.dp), 10)
        Row(
            Modifier.align(Alignment.TopCenter).offset(y = 256.dp)
                .border(4.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(40.dp))
                .padding(4.dp)
                .clip(RoundedCornerShape(40.dp))
                .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFFFF1DC))))
                .padding(start = 26.dp, end = 26.dp, top = 0.dp, bottom = 2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                "${s.days}",
                style = TextStyle(
                    brush = Brush.verticalGradient(listOf(Color(0xFFFFB13D), Color(0xFFF0640F))),
                    fontSize = 54.sp, fontWeight = FontWeight.Black, lineHeight = 62.sp, letterSpacing = (-1).sp,
                ),
            )
            Text("天", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8A3A0A), modifier = Modifier.padding(start = 4.dp, bottom = 12.dp))
        }
        Column(
            Modifier.offset(y = 352.dp).padding(horizontal = 18.dp).fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.82f))
                .border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            val recent = s.dots.takeLast(s.days.coerceIn(1, 28))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("最近 28 天", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF5A2606), modifier = Modifier.weight(1f))
                Text(if (s.days >= 3 && recent.none { it == false }) "一天都没落下" else "坚持就是胜利", fontSize = 11.sp, color = Color(0xFFB07A45))
            }
            Spacer(Modifier.height(10.dp))
            s.dots.chunked(14).forEach { row ->
                Row(Modifier.padding(bottom = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    row.forEachIndexed { i, d ->
                        val today = row === s.dots.chunked(14).last() && i == row.lastIndex
                        Box(
                            Modifier.weight(1f).height(17.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                Modifier.size(17.dp)
                                    .then(if (today) Modifier.border(1.5.dp, Color(0xFFFF7A1A), CircleShape).padding(2.5.dp) else Modifier)
                                    .clip(CircleShape)
                                    .background(
                                        when (d) {
                                            true -> Brush.radialGradient(listOf(Color(0xFFFFC46B), Color(0xFFFF7A1A)), Offset(15f, 12f), 40f)
                                            false -> Brush.linearGradient(listOf(Color(0xFFFFE7C9), Color(0xFFFFE7C9)))
                                            null -> Brush.linearGradient(listOf(Color(0xFFFFF3E3), Color(0xFFFFF3E3)))
                                        },
                                    ),
                            )
                        }
                    }
                }
            }
            DashedLine(Color(0xFFF3DFC6), Modifier.padding(top = 6.dp))
            Row(Modifier.padding(top = 10.dp)) {
                Stat("${s.totalDone}", "累计完成", Modifier.weight(1f))
                Stat(s.weekText, "本周", Modifier.weight(1f))
                Stat("${s.best}", "最长连续", Modifier.weight(1f))
            }
        }
        Footer(link, "看我的完整打卡记录\n给我点个赞", Color(0xFFF98B50))
    }
}

@Composable
private fun Stat(v: String, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Brown)
        Text(label, fontSize = 10.5.sp, color = Color(0xFFA98A6A))
    }
}

/* ------------------------------------------------------------------ C · 一周小结 */

private val stars = listOf(40 to 20, 150 to 36, 210 to 14, 120 to 110, 330 to 150, 20 to 150, 250 to 120, 300 to 24, 70 to 76, 352 to 92)

@Composable
private fun WeekPoster(s: WeekSpec, link: String?) {
    Box(
        Modifier.size(PosterSize.W, PosterSize.H)
            .background(Brush.verticalGradient(listOf(Color(0xFF232A5C), Color(0xFF2C2F66), Color(0xFF3A3172))))
            .drawBehind {
                drawCircle(Brush.radialGradient(listOf(Color(0xFF6A5BB0), Color(0x006A5BB0)), Offset(size.width * 0.8f, size.height * 0.08f), size.width * 0.75f), size.width * 0.75f, Offset(size.width * 0.8f, size.height * 0.08f))
                drawCircle(Brush.radialGradient(listOf(Color(0x80FFECB4), Color(0x00FFECB4)), Offset(size.width - 90.dp.toPx(), 100.dp.toPx()), 64.dp.toPx()), 64.dp.toPx(), Offset(size.width - 90.dp.toPx(), 100.dp.toPx()))
                stars.forEachIndexed { i, (x, y) ->
                    drawCircle(Color.White.copy(alpha = if (i % 3 == 0) 0.4f else 0.75f), (if (i == 6) 1.6f else 1.1f).dp.toPx(), Offset(x.dp.toPx(), y.dp.toPx()))
                }
            },
    ) {
        Kicker("WEEKLY · 一周小结", Color(0xFFB9B0F0), Modifier.offset(26.dp, 30.dp))
        Text(
            "${s.name}这一周\n${if (s.avg >= 70) "过得真不错" else "一直在努力"}",
            fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 38.sp, color = Color.White,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(26.dp, 50.dp).widthIn(max = 210.dp),
        )
        Text(
            "${s.from.monthValue}月${s.from.dayOfMonth}日 – ${s.to.monthValue}月${s.to.dayOfMonth}日",
            fontSize = 12.sp, color = Color(0xFFC9C3F2), letterSpacing = 0.5.sp,
            modifier = Modifier.offset(26.dp, 132.dp),
        )
        Mascot(Pose.Goodnight, 150.dp, Modifier.align(Alignment.TopEnd).offset((-4).dp, 30.dp))

        Column(
            Modifier.offset(y = 170.dp).padding(horizontal = 18.dp).fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("每天完成度", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.weight(1f))
                Text("平均 ${s.avg}%", fontSize = 11.sp, color = Color(0xFFB9B0F0))
            }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(86.dp), contentAlignment = Alignment.Center) {
                    Ring(s.avg / 100f, listOf(Color(0xFFFFD58A), Color(0xFFFF9C6B)), 9.dp, Color(0xFF2F3169), Modifier.fillMaxSize())
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${s.avg}", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text("%", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(bottom = 4.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("本周平均完成度", fontSize = 12.sp, color = Color(0xFFC9C3F2))
                    Text(if (s.fullDays > 0) "${s.fullDays} 天全部完成" else "每天都有在打卡", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD58A), modifier = Modifier.padding(vertical = 2.dp))
                    s.delta?.let { d ->
                        Text(
                            when {
                                d >= 3 -> "比上周进步 $d%"
                                d <= -3 -> "比上周少了 ${-d}%"
                                else -> "和上周差不多"
                            },
                            fontSize = 12.sp, color = Color(0xFFC9C3F2),
                        )
                    }
                }
            }
            Row(Modifier.padding(top = 14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                s.days.forEachIndexed { i, d ->
                    val isEnd = i == s.days.lastIndex
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(38.dp).then(if (isEnd && d.date == LocalDate.now()) Modifier.border(2.dp, Color.White.copy(alpha = 0.9f), CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            val colors = if (d.full) listOf(Color(0xFFFFD58A), Color(0xFFFF9C6B)) else listOf(Color(0xFFB9B0F0), Color(0xFF7E70DE))
                            Ring(d.ratio, colors, 5.dp, Color(0xFF2E3168), Modifier.fillMaxSize().padding(1.dp))
                            when {
                                d.full -> Mascot(Pose.Bust, 28.dp, Modifier.offset(y = 1.dp))
                                d.total == 0 -> Text("–", fontSize = 10.sp, color = Color(0xFF8F88C6))
                                else -> Text("${(d.ratio * 100).toInt()}", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                        Text(
                            if (isEnd && d.date == LocalDate.now()) "今天" else WEEK[d.date.dayOfWeek.value - 1].toString(),
                            fontSize = 10.5.sp, color = Color(0xFFA9A2DA), modifier = Modifier.padding(top = 5.dp),
                        )
                    }
                }
            }
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                s.stats.forEach { (v, label) ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 9.dp)) {
                        Text(v, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1)
                        Text(label, fontSize = 10.5.sp, color = Color(0xFFB9B0F0), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Quote(s.quote, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.1f), Color.White.copy(alpha = 0.1f))), Color(0xFFECE9FF), Color(0xFFFFD58A))
        }
        Footer(link, "看我这一周的详细记录", Color(0xFF38306F))
    }
}

/** A ring with a soft track; the arc is a two-colour sweep, starting at 12 o'clock. */
@Composable
fun Ring(progress: Float, colors: List<Color>, stroke: Dp, inner: Color, modifier: Modifier, track: Color = Color.White.copy(alpha = 0.1f)) {
    Canvas(modifier) {
        val w = stroke.toPx()
        val d = size.minDimension - w
        val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
        drawCircle(inner, d / 2 - w / 2 + 0.5f, center)
        drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(w))
        val p = progress.coerceIn(0f, 1f)
        if (p > 0f) {
            val sweep = Brush.sweepGradient(listOf(colors[0], colors[1], colors[1]), center)
            rotate(-90f) { drawArc(sweep, 0f, 360f * p, false, tl, Size(d, d), style = Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)) }
        }
    }
}

/* ------------------------------------------------------------------ shared parts */

@Composable
private fun Kicker(text: String, color: Color, modifier: Modifier) {
    Text(text, fontSize = 10.5.sp, letterSpacing = 3.sp, color = color, fontWeight = FontWeight.Bold, modifier = modifier)
}

@Composable
private fun Chip(text: String, bg: Color?, ink: Color) {
    Text(
        text, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = ink,
        modifier = Modifier.clip(RoundedCornerShape(20.dp))
            .background(if (bg != null) Brush.linearGradient(listOf(bg, bg)) else Brush.horizontalGradient(listOf(Color(0xFFFFB24A), Color(0xFFFF8A00))))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun Sparkle(modifier: Modifier, size: Int) {
    Text("✦", fontSize = size.sp, color = Color.White, modifier = modifier)
}

@Composable
private fun Quote(text: String, bg: Brush, ink: Color, accent: Color) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(bg)) {
        Mascot(Pose.Bust, 40.dp, Modifier.align(Alignment.BottomStart).offset(x = 4.dp, y = 4.dp))
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                pushStyle(androidx.compose.ui.text.SpanStyle(color = accent, fontWeight = FontWeight.Bold))
                append("豚豚：")
                pop()
                append(text)
            },
            fontSize = 12.5.sp, lineHeight = 20.sp, color = ink,
            modifier = Modifier.padding(start = 46.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        )
    }
}

@Composable
private fun DashedLine(color: Color, modifier: Modifier = Modifier, vertical: Boolean = false) {
    Canvas(if (vertical) modifier.width(1.5.dp) else modifier.fillMaxWidth().height(1.5.dp)) {
        val effect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
        if (vertical) drawLine(color, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), size.width, pathEffect = effect)
        else drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height, pathEffect = effect)
    }
}

/** A ticket stub with a notch on each side, cut out so the poster shows through. */
private val TicketShape = GenericShape { size, _ ->
    val r = size.height * 0.173f
    val body = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r, r))) }
    val n = size.height * 0.077f
    val notches = Path().apply {
        addOval(androidx.compose.ui.geometry.Rect(Offset(0f, size.height / 2), n))
        addOval(androidx.compose.ui.geometry.Rect(Offset(size.width, size.height / 2), n))
    }
    op(body, notches, PathOperation.Difference)
}

/** The bottom stub: the family-only QR code when there is a link, else just the brand. */
@Composable
private fun BoxScope.Footer(link: String?, hint: String, @Suppress("UNUSED_PARAMETER") notch: Color) {
    if (link == null) {
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp)
                .clip(RoundedCornerShape(20.dp)).background(Color(0xFFFFFDF8).copy(alpha = 0.92f))
                .padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(Brush.verticalGradient(listOf(Color(0xFFECF7E4), Color(0xFFCDEAC0)))), contentAlignment = Alignment.BottomCenter) {
                Mascot(Pose.Bust, 24.dp, Modifier.offset(y = 2.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text("豚豚 · 和家人一起变健康", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB07A45), letterSpacing = 0.5.sp)
        }
        return
    }
    Row(
        Modifier.align(Alignment.BottomCenter).padding(start = 18.dp, end = 18.dp, bottom = 18.dp).fillMaxWidth().height(104.dp)
            .clip(TicketShape).background(Color(0xFFFFFDF8))
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(80.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, Color(0xFFF0E9DE), RoundedCornerShape(12.dp)).padding(5.dp),
            contentAlignment = Alignment.Center,
        ) {
            QrDots(link, Brown, Modifier.fillMaxSize())
            Box(
                Modifier.size(25.dp).border(3.dp, Color.White, RoundedCornerShape(9.dp)).padding(2.dp).clip(RoundedCornerShape(7.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFFFF6E2), Color(0xFFFFE4B8)))),
                contentAlignment = Alignment.BottomCenter,
            ) { Mascot(Pose.Bust, 22.dp, Modifier.offset(y = 2.dp)) }
        }
        DashedLine(Color(0xFFE8DFD1), Modifier.padding(start = 14.dp, end = 12.dp).height(72.dp), vertical = true)
        Column(Modifier.weight(1f)) {
            Text("家人长按识别二维码", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Brown)
            Text(hint, fontSize = 11.5.sp, lineHeight = 17.sp, color = Color(0xFF9A8D7E), modifier = Modifier.padding(top = 3.dp))
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp).clip(RoundedCornerShape(6.dp)).background(Brush.verticalGradient(listOf(Color(0xFFECF7E4), Color(0xFFCDEAC0)))), contentAlignment = Alignment.BottomCenter) {
                    Mascot(Pose.Standard, 18.dp, Modifier.offset(y = 2.dp))
                }
                Spacer(Modifier.width(6.dp))
                Text("豚豚 · 和家人一起变健康", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFB07A45), letterSpacing = 0.5.sp)
            }
        }
    }
}

/** A QR code drawn as round dots with rounded finder eyes; the middle is left for 豚豚. */
@Composable
fun QrDots(text: String, color: Color, modifier: Modifier) {
    val m = remember(text) { Qr.matrix(text) }
    Canvas(modifier) {
        val n = m.size
        val cell = size.minDimension / n
        fun finder(x: Int, y: Int) = (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7)
        val hole = (n * 0.36f).toInt().let { if ((n - it) % 2 == 1) it + 1 else it }
        val h0 = (n - hole) / 2
        for (y in 0 until n) for (x in 0 until n) {
            if (!m[y][x] || finder(x, y)) continue
            if (x in h0 until h0 + hole && y in h0 until h0 + hole) continue
            drawCircle(color, cell * 0.46f, Offset((x + 0.5f) * cell, (y + 0.5f) * cell))
        }
        listOf(0 to 0, n - 7 to 0, 0 to n - 7).forEach { (fx, fy) ->
            drawRoundRect(color, Offset((fx + 0.5f) * cell, (fy + 0.5f) * cell), Size(6 * cell, 6 * cell), CornerRadius(1.8f * cell), style = Stroke(cell))
            drawRoundRect(color, Offset((fx + 2) * cell, (fy + 2) * cell), Size(3 * cell, 3 * cell), CornerRadius(0.9f * cell))
        }
    }
}
