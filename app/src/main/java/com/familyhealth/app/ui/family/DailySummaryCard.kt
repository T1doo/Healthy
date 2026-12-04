package com.familyhealth.app.ui.family

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.R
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

private val Night = Brush.linearGradient(listOf(Color(0xFF2E3A66), Color(0xFF5B4E8C)))
private val Ring = Color(0xFF34C759)
private const val WEEK = "一二三四五六日"

/** 每日小结: a night-sky header with 豚豚, one row per family member, then 豚豚's words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailySummaryCard(summary: DailySummary, words: String, family: Family, onLongPress: () -> Unit = {}) {
    val shape = RoundedCornerShape(topStart = 5.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(1.dp, shape)
            .clip(shape)
            .background(Color.White)
            .pointerInput(words) { detectTapGestures(onLongPress = { onLongPress() }) },
    ) {
        Box(Modifier.fillMaxWidth().height(70.dp).background(Night)) {
            Column(Modifier.padding(start = 14.dp, top = 13.dp)) {
                Text("今天的家庭小结", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                summary.day?.let { d ->
                    Text("${d.monthValue}月${d.dayOfMonth}日 星期${WEEK[d.dayOfWeek.value - 1]}", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                }
            }
            Image(
                painterResource(R.drawable.tuntun_goodnight), contentDescription = null,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp).size(76.dp).offset(y = 8.dp),
            )
        }
        summary.members.forEachIndexed { i, m ->
            if (i > 0) Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(Palette.Hairline))
            MemberLine(m, family, i)
        }
        Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(Palette.Hairline))
        if (words.isNotBlank()) Text(
            words, color = Palette.Ink, fontSize = 15.sp, lineHeight = 23.sp,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 11.dp),
        )
        Text(
            "只统计大家设为「家人可见」的打卡", style = Type.Tiny, color = Palette.Faint,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 11.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemberLine(m: SummaryMember, family: Family, index: Int) {
    val member = family.member(m.uid)
    val name = member?.name ?: m.name
    val target = if (m.total > 0) m.done.toFloat() / m.total else 0f
    val sweep = remember(m.uid) { Animatable(0f) }
    LaunchedEffect(target) { sweep.animateTo(target, tween(700, delayMillis = 120 * index, easing = FastOutSlowInEasing)) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 3.5.dp.toPx()
                drawArc(Palette.Track, 0f, 360f, false, style = Stroke(w))
                if (sweep.value > 0f) drawArc(Ring, -90f, 360f * sweep.value, false, style = Stroke(w, cap = StrokeCap.Round))
            }
            Avatar(name, m.uid, 33.dp, member?.color.orEmpty())
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
                if (m.total > 0) {
                    Spacer(Modifier.width(6.dp))
                    Text("完成 ${m.done}/${m.total}", fontSize = 11.sp, color = Palette.Faint)
                }
            }
            Spacer(Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (m.chips.isEmpty()) Pill("今天还没有分享打卡", Palette.Track, Palette.Muted)
                m.chips.forEach { c ->
                    val cat = when (c.kind) {
                        "sleep", "wake" -> Category.Sleep
                        "meal" -> Category.Meal
                        "water" -> Category.Water
                        "mood" -> Category.Mood
                        else -> Category.Fruit
                    }
                    when (c.state) {
                        "ok" -> Pill("✓ " + c.text, cat.tint, cat.ink)
                        "todo" -> Pill(c.text, Palette.Field, Palette.Muted)
                        else -> Pill(c.text, cat.tint, cat.ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, bg: Color, fg: Color) {
    Text(
        text, color = fg, fontSize = 11.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 7.dp, vertical = 3.dp),
    )
}
