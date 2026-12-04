package com.familyhealth.app.ui.family

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.Tuntun
import com.familyhealth.app.cloud.Family
import com.familyhealth.app.data.Category
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import org.json.JSONObject
import java.time.LocalDate

/** The card the server puts in meta.summary of 豚豚's 21:00 message (see supabase/functions/daily-summary). */
data class DailySummary(val day: LocalDate?, val members: List<SummaryMember>) {
    companion object {
        fun from(meta: JSONObject): DailySummary? {
            val o = meta.optJSONObject("summary") ?: return null
            val list = o.optJSONArray("members") ?: return null
            val members = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.map { m ->
                val chips = m.optJSONArray("chips")
                SummaryMember(
                    m.optString("uid"), m.optString("name", "家人"), m.optInt("done"), m.optInt("total"),
                    (0 until (chips?.length() ?: 0)).mapNotNull { chips?.optJSONObject(it) }
                        .map { SummaryChip(it.optString("text"), it.optString("state"), it.optString("kind")) },
                )
            }
            return DailySummary(runCatching { LocalDate.parse(o.optString("day")) }.getOrNull(), members)
        }
    }
}

data class SummaryMember(val uid: String, val name: String, val done: Int, val total: Int, val chips: List<SummaryChip>)

data class SummaryChip(val text: String, val state: String, val kind: String)


// Same starry-night palette as the weekly share poster, so the two feel like one family.
private val NightSky = Brush.verticalGradient(listOf(Color(0xFF232A5C), Color(0xFF2C2F66), Color(0xFF3A3172)))
private val Lilac = Color(0xFFB9B0F0)
private val Mist = Color(0xFFC9C3F2)
private val Dim = Color(0xFF9F98D6)
private val Gold = Color(0xFFFFD58A)
private val GoldRing = listOf(Color(0xFFFFD58A), Color(0xFFFF9C6B))
private val LilacRing = listOf(Color(0xFFB9B0F0), Color(0xFF7E70DE))
private const val WEEK = "一二三四五六日"
private val stars = listOf(18 to 14, 96 to 30, 150 to 10, 60 to 64, 128 to 84, 14 to 92, 176 to 54, 220 to 20)

/** 每日小结 in the family chat: a starry-night card with everyone's ring, their day in little 豚豚 pills, then 豚豚's words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailySummaryCard(summary: DailySummary, words: String, family: Family, onLongPress: () -> Unit = {}) {
    val shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
    val shared = summary.members.filter { it.total > 0 }
    val full = shared.filter { it.done >= it.total }
    val title = when {
        shared.isEmpty() -> "今天大家\n都辛苦啦"
        full.size == shared.size && shared.size > 1 -> "今天全家\n都完成啦"
        full.size == 1 -> "${nameOf(full[0], family)}今天\n全部完成啦"
        full.size > 1 -> "${full.size} 位家人\n今天全部完成"
        else -> "今天大家\n都很努力"
    }
    Box(
        Modifier
            .fillMaxWidth()
            .shadow(6.dp, shape, ambientColor = Color(0xFF2C2F66), spotColor = Color(0xFF2C2F66))
            .clip(shape)
            .background(NightSky)
            .pointerInput(words) { detectTapGestures(onLongPress = { onLongPress() }) },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val glow = Offset(size.width - 58.dp.toPx(), 62.dp.toPx())
            drawCircle(Brush.radialGradient(listOf(Color(0xFF6A5BB0), Color(0x006A5BB0)), Offset(size.width * 0.85f, 0f), size.width * 0.8f), size.width * 0.8f, Offset(size.width * 0.85f, 0f))
            drawCircle(Brush.radialGradient(listOf(Color(0x66FFECB4), Color(0x00FFECB4)), glow, 56.dp.toPx()), 56.dp.toPx(), glow)
            stars.forEachIndexed { i, (x, y) ->
                drawCircle(Color.White.copy(alpha = if (i % 3 == 0) 0.35f else 0.7f), (if (i == 4) 1.5f else 1f).dp.toPx(), Offset(x.dp.toPx(), y.dp.toPx()))
            }
        }
        Tuntun(Pose.Goodnight, 104.dp, Modifier.align(Alignment.TopEnd).offset(x = 2.dp, y = 8.dp))
        Column(Modifier.fillMaxWidth()) {
            Text("DAILY · 每日小结", fontSize = 9.5.sp, letterSpacing = 2.5.sp, color = Lilac, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, top = 16.dp))
            Text(
                title, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 28.sp, color = Color.White,
                modifier = Modifier.padding(start = 16.dp, top = 6.dp, end = 110.dp),
            )
            summary.day?.let { d ->
                Text(
                    "${d.monthValue}月${d.dayOfMonth}日 星期${WEEK[d.dayOfWeek.value - 1]}", fontSize = 11.5.sp, color = Mist, letterSpacing = 0.5.sp,
                    modifier = Modifier.padding(start = 16.dp, top = 4.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier.padding(horizontal = 10.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.13f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                summary.members.forEachIndexed { i, m ->
                    if (i > 0) Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                    MemberLine(m, family, i)
                }
            }
            if (words.isNotBlank()) {
                Row(
                    Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp).fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.1f))
                        .padding(start = 6.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
                ) {
                    Tuntun(Pose.Bust, 34.dp, Modifier.align(Alignment.Bottom), still = true)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = Gold, fontWeight = FontWeight.Bold))
                            append("豚豚：")
                            pop()
                            append(words)
                        },
                        color = Color(0xFFECE9FF), fontSize = 14.sp, lineHeight = 22.sp,
                    )
                }
            }
            Text(
                "只统计大家设为「家人可见」的打卡", fontSize = 10.5.sp, color = Dim,
                modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 13.dp),
            )
        }
    }
}

private fun nameOf(m: SummaryMember, family: Family) = family.member(m.uid)?.name ?: m.name

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberLine(m: SummaryMember, family: Family, index: Int) {
    val member = family.member(m.uid)
    val name = member?.name ?: m.name
    val ratio = if (m.total > 0) m.done.toFloat() / m.total else 0f
    val isFull = m.total > 0 && m.done >= m.total
    val sweep = remember(m.uid) { Animatable(0f) }
    LaunchedEffect(ratio) { sweep.animateTo(ratio, tween(800, delayMillis = 150 + 140 * index, easing = FastOutSlowInEasing)) }
    Row(verticalAlignment = Alignment.Top) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(46.dp)) {
            val colors = if (isFull) GoldRing else LilacRing
            Canvas(Modifier.fillMaxSize()) {
                val w = 4.dp.toPx()
                val d = size.minDimension - w
                val tl = Offset((size.width - d) / 2, (size.height - d) / 2)
                drawArc(Color.White.copy(alpha = 0.1f), 0f, 360f, false, tl, Size(d, d), style = Stroke(w))
                if (sweep.value > 0f) rotate(-90f) {
                    drawArc(Brush.sweepGradient(listOf(colors[0], colors[1], colors[1]), center), 0f, 360f * sweep.value, false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
                }
            }
            Avatar(name, m.uid, 34.dp, member?.color.orEmpty())
            if (isFull) Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.BottomEnd).size(16.dp).clip(CircleShape)
                    .background(Brush.linearGradient(GoldRing)).border(1.5.dp, Color(0xFF2C2F66), CircleShape),
            ) { Text("✓", fontSize = 9.sp, color = Color(0xFF5A2606), fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 2.dp)) {
                Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (m.total > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text("${m.done}", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = if (isFull) Gold else Color.White)
                    Text(" / ${m.total} 项", fontSize = 11.sp, color = Lilac, modifier = Modifier.padding(bottom = 1.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (m.chips.isEmpty()) Text(
                    "今天还没有分享打卡", fontSize = 11.5.sp, color = Dim,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = 0.05f)).padding(horizontal = 9.dp, vertical = 5.dp),
                )
                m.chips.forEach { PosePill(it) }
            }
        }
    }
}

private fun poseOf(c: SummaryChip): Pose = when {
    c.kind == "wake" -> Pose.Wakeup
    c.kind == "sleep" -> Pose.Sleep
    c.kind == "meal" -> Pose.Eat
    c.kind == "water" -> Pose.Drink
    c.kind == "mood" -> Pose.Love
    "康复" in c.text || "训练" in c.text -> Pose.Rehab
    "药" in c.text -> Pose.Medicine
    "刷牙" in c.text || "洗漱" in c.text || "洗脸" in c.text -> Pose.Brush
    else -> Pose.Exercise
}

/** One fact of someone's day, led by a tiny 豚豚 doing that thing. Done ones glow, missed ones stay dim. */
@Composable
private fun PosePill(c: SummaryChip) {
    val ok = c.state == "ok"
    val todo = c.state == "todo"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (ok) Color.White.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.06f))
            .then(if (ok) Modifier.border(1.dp, Gold.copy(alpha = 0.35f), RoundedCornerShape(12.dp)) else Modifier)
            .padding(start = 2.dp, end = 8.dp, top = 1.dp, bottom = 1.dp),
    ) {
        Tuntun(poseOf(c), 20.dp, still = true, modifier = Modifier.alpha(if (todo) 0.55f else 1f))
        Spacer(Modifier.width(3.dp))
        Text(
            c.text, fontSize = 11.sp, maxLines = 1,
            color = when { ok -> Color.White; todo -> Dim; else -> Mist },
            fontWeight = if (ok) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}


/** The sample 每日小结 card for the debug screenshot, shaped like the server's meta.summary. */
internal fun demoSummary(): org.json.JSONObject {
    fun chip(text: String, state: String, kind: String) = org.json.JSONObject().put("text", text).put("state", state).put("kind", kind)
    fun member(uid: String, name: String, done: Int, total: Int, vararg chips: org.json.JSONObject) = org.json.JSONObject()
        .put("uid", uid).put("name", name).put("done", done).put("total", total).put("chips", org.json.JSONArray(chips.toList()))
    return org.json.JSONObject().put("day", java.time.LocalDate.now().toString()).put(
        "members",
        org.json.JSONArray(
            listOf(
                member(
                    "mom", "妈妈", 6, 7,
                    chip("昨晚 22:30 睡", "info", "sleep"), chip("7:20 起床", "ok", "wake"), chip("三餐 3/3", "ok", "meal"),
                    chip("喝水 1.4/1.6L", "todo", "water"), chip("开心", "info", "mood"), chip("康复训练 2/2", "ok", "other"),
                ),
                member(
                    "me", "我", 3, 6,
                    chip("8:05 起床", "ok", "wake"), chip("三餐 2/3", "todo", "meal"), chip("喝水 0.8/1.6L", "todo", "water"), chip("运动", "todo", "other"),
                ),
                member("dad", "爸爸", 0, 0),
            ),
        ),
    )
}

/** Debug screenshot route "summarydemo": the 每日小结 card on its own, as it sits in the chat. */
@Composable
internal fun SummaryPreview() {
    val family = Family(
        "demo", "我们家", "",
        listOf(
            com.familyhealth.app.cloud.Member("me", "我", "owner", ""),
            com.familyhealth.app.cloud.Member("mom", "妈妈", "member", ""),
            com.familyhealth.app.cloud.Member("dad", "爸爸", "member", ""),
        ),
    )
    val words = "妈妈今天太棒啦！康复训练两次都做完了，三餐也按时吃，再多喝两杯水就满分了 💪 我今天有点忙，午饭好像漏掉了，明天记得按时吃饭哦。爸爸今天也辛苦啦～大家早点休息，晚安 🌙"
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(12.dp),
    ) {
        Row {
            com.familyhealth.app.ui.components.TuntunAvatar(34.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.widthIn(max = 300.dp)) {
                Text("豚豚 · 每日小结", style = Type.Tiny, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
                DailySummaryCard(DailySummary.from(JSONObject().put("summary", demoSummary()))!!, words, family)
            }
        }
    }
}
