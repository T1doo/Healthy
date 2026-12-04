package com.familyhealth.app.share

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.FamilyState
import com.familyhealth.app.cloud.Member
import com.familyhealth.app.cloud.SharedCheck
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Habits
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.family.Avatar
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

private sealed interface ViewState {
    data object Loading : ViewState
    data object NeedLogin : ViewState
    data object NotFamily : ViewState
    data class Failed(val message: String) : ViewState
    data class Ready(val owner: Member, val kind: String, val day: LocalDate, val days: Int, val habitId: String?, val rows: List<SharedCheck>) : ViewState
}

private const val WEEK = "一二三四五六日"

/**
 * What a family member sees after scanning a poster's QR code: the sharer's family-visible
 * check-ins for that day, week or streak. Anyone outside the family only gets a friendly no.
 */
@Composable
fun ShareViewScreen(container: AppContainer, token: String, onBack: () -> Unit, onLogin: () -> Unit, onOpenFamily: () -> Unit, demo: String? = null) {
    var state by remember { mutableStateOf<ViewState>(ViewState.Loading) }
    val session = container.cloud.session.value
    LaunchedEffect(token, session?.userId) {
        if (demo != null) {
            val day = LocalDate.now()
            val days = when (demo) { "week" -> 7; "streak" -> 28; "day" -> 1; else -> 0 }
            state = if (days == 0) ViewState.NotFamily
            else ViewState.Ready(ShareDemo.owner, demo, day, days, if (demo == "streak") "rehab" else null, ShareDemo.rows(day.minusDays(days - 1L), day))
            return@LaunchedEffect
        }
        if (container.cloud.userId == null) { state = ViewState.NeedLogin; return@LaunchedEffect }
        val fam = withTimeoutOrNull(10_000) { container.cloud.family.first { it !is FamilyState.Unknown } }
        val family = (fam as? FamilyState.In)?.family
        if (family == null) { state = if (fam == null) ViewState.Failed("网络不太好，稍后再试") else ViewState.NotFamily; return@LaunchedEffect }
        state = try {
            val link = container.cloud.shareLink(token)
            val owner = link?.let { family.member(it.getString("user_id")) }
            if (link == null || owner == null) ViewState.NotFamily
            else {
                val day = LocalDate.parse(link.getString("day"))
                val days = link.optInt("days", 1).coerceIn(1, 60)
                val rows = container.cloud.checkinsOf(owner.userId, day.minusDays((days - 1).toLong()), day)
                ViewState.Ready(owner, link.optString("kind", "day"), day, days, link.optString("habit_id").takeIf { it.isNotEmpty() && it != "null" }, rows)
            }
        } catch (e: CloudException) {
            ViewState.Failed(e.message ?: "网络不太好，稍后再试")
        }
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("家人的分享", onBack)
        when (val s = state) {
            ViewState.Loading -> Message(Pose.Think, "豚豚正在打开…", null)
            ViewState.NeedLogin -> Message(Pose.Hello, "登录后才能看家人的分享", "为了保护隐私，打卡记录只给同一个家庭的人看。") {
                PrimaryButton("去登录", Modifier.fillMaxWidth(), onClick = onLogin)
            }
            ViewState.NotFamily -> Message(Pose.Think, "这是别人家的分享", "只有同一个家庭的成员才能看到哦。分享的人也可能已经把它作废了。") {
                PrimaryButton("去我的家庭", Modifier.fillMaxWidth(), onClick = onOpenFamily)
            }
            is ViewState.Failed -> Message(Pose.Think, "没打开", s.message)
            is ViewState.Ready -> Ready(s, onOpenFamily)
        }
    }
}

@Composable
private fun Message(pose: Pose, title: String, sub: String?, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.height(40.dp))
        Image(painterResource(pose.res), pose.label, Modifier.size(150.dp))
        Text(title, style = Type.Title, textAlign = TextAlign.Center)
        if (sub != null) Text(sub, style = Type.Small, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(8.dp)); action() }
    }
}

@Composable
private fun Ready(s: ViewState.Ready, onOpenFamily: () -> Unit) {
    val name = s.owner.name
    val dates = (0 until s.days).map { s.day.minusDays((s.days - 1 - it).toLong()) }
    val scores = dates.map { DayScore.fromShared(it, s.rows) }
    var picked by remember { mutableStateOf(s.day) }
    val title = when (s.kind) {
        "week" -> "${name}这一周"
        "streak" -> s.habitId?.let { id -> s.rows.firstOrNull { it.habitId == id }?.name }?.let { "${name}坚持$it" } ?: "${name}的连续打卡"
        else -> "${name}的今天"
    }
    val today = scores.last()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Header: who, what, and a 豚豚 in the matching mood.
        Box(
            Modifier.fillMaxWidth().appear(0).clip(RoundedCornerShape(22.dp))
                .background(Brush.linearGradient(listOf(Color(0xFFF6FBEF), Color(0xFFD6EECB)))),
        ) {
            Column(Modifier.padding(18.dp).padding(end = 96.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name, s.owner.userId, 30.dp, s.owner.color)
                    Spacer(Modifier.width(8.dp))
                    Text("${s.day.monthValue}月${s.day.dayOfMonth}日 分享", fontSize = 12.sp, color = Color(0xFF4E7A3E))
                }
                Spacer(Modifier.height(10.dp))
                Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF1F2E18))
                Text(
                    when (s.kind) {
                        "week" -> "平均完成 ${avg(scores)}%，${scores.count { it.full }} 天全部完成"
                        else -> if (today.total == 0) "这天还没有打卡记录" else "完成 ${today.done}/${today.total} 项"
                    },
                    fontSize = 13.sp, color = Color(0xFF4E6B44), modifier = Modifier.padding(top = 4.dp),
                )
            }
            Image(
                painterResource((if (s.kind == "week") Pose.Goodnight else if (today.full) Pose.Cheer else Pose.Hello).res), null,
                Modifier.align(Alignment.BottomEnd).padding(end = 8.dp).size(104.dp).offset(y = 8.dp),
            )
        }

        if (s.kind == "streak") {
            Card(Modifier.appear(1)) {
                Column(Modifier.padding(16.dp)) {
                    Text("最近 ${s.days} 天", style = Type.Section)
                    Spacer(Modifier.height(10.dp))
                    scores.chunked(14).forEach { row ->
                        Row(Modifier.padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            row.forEach { d ->
                                val ok = if (s.habitId == null) d.done > 0 else d.items.firstOrNull { it.habitId == s.habitId }?.done
                                Box(
                                    Modifier.weight(1f).height(18.dp).clip(CircleShape).background(
                                        when (ok) { true -> Palette.Streak; false -> Palette.StreakTint; null -> Palette.Field },
                                    ).pressable { picked = d.date },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (s.kind == "week") {
            Card(Modifier.appear(1)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    scores.forEach { d ->
                        val on = d.date == picked
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.pressable { picked = d.date }.clip(RoundedCornerShape(12.dp))
                                .background(if (on) Palette.Field else Color.Transparent).padding(horizontal = 4.dp, vertical = 6.dp),
                        ) {
                            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                Ring(d.ratio, if (d.full) listOf(Color(0xFFFFC46B), Color(0xFFFF8A00)) else listOf(Color(0xFFB9B0F0), Color(0xFF6D5FD0)), 4.dp, Color.White, Modifier.fillMaxSize(), track = Palette.Track)
                                if (d.full) Image(painterResource(Pose.Bust.res), null, Modifier.size(26.dp))
                                else Text(if (d.total == 0) "–" else "${(d.ratio * 100).toInt()}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                            }
                            Text(WEEK[d.date.dayOfWeek.value - 1].toString(), style = Type.Tiny, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }

        val shown = scores.firstOrNull { it.date == picked } ?: today
        Card(Modifier.appear(2)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${shown.date.monthValue}月${shown.date.dayOfMonth}日 周${WEEK[shown.date.dayOfWeek.value - 1]}", style = Type.Section, modifier = Modifier.weight(1f))
                    if (shown.total > 0) Text("${shown.done}/${shown.total}", style = Type.Label.copy(color = if (shown.full) Color(0xFF1F8A4C) else Palette.Muted))
                }
                if (shown.items.isEmpty()) Text("这天没有打卡记录", style = Type.Small)
                shown.items.forEach { it -> ItemRow(it) }
            }
        }
        Text("只显示${name}设为「家人可见」的打卡", style = Type.Tiny.copy(color = Palette.Faint), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        AnimatedVisibility(true) {
            PrimaryButton("去家庭群给${name}加油", Modifier.fillMaxWidth().padding(top = 6.dp), color = Palette.Streak, onClick = onOpenFamily)
        }
    }
}

private fun avg(scores: List<DayScore>): Int {
    val c = scores.filter { it.total > 0 }
    return if (c.isEmpty()) 0 else (c.sumOf { it.ratio.toDouble() } / c.size * 100).toInt()
}

@Composable
private fun ItemRow(it: DayItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(it.category.tint), contentAlignment = Alignment.BottomCenter) {
            Image(painterResource(poseFor(it).res), null, Modifier.size(44.dp).offset(y = 5.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(it.name, style = Type.Label)
            val detail = when {
                it.isWater -> "${it.count} / ${it.target} ml"
                it.detail == Detail.MOOD && it.value != null -> "${Habits.moodLabel(it.value)} · ${it.value} 分"
                it.target > 1 -> "${it.count.coerceAtMost(it.target)} / ${it.target} 次"
                else -> ""
            }
            val line = listOf(detail, it.note).filter { s -> s.isNotBlank() }.joinToString(" · ")
            if (line.isNotEmpty()) Text(line, style = Type.Small, maxLines = 2)
        }
        Text(
            if (it.done) "完成" else "未完成",
            fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
            color = if (it.done) Color(0xFF1F8A4C) else Palette.Faint,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (it.done) Color(0xFFE9F8EE) else Palette.Field).padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
