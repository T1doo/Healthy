package com.familyhealth.app.ui.family

import com.familyhealth.app.cloud.SharedTodo
import com.familyhealth.app.ui.components.moodColor
import com.familyhealth.app.ui.components.SliderFace
import com.familyhealth.app.data.Habits
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.border
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.Family
import com.familyhealth.app.cloud.Member
import com.familyhealth.app.cloud.SharedCheck
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

private val weekdays = listOf("一", "二", "三", "四", "五", "六", "日")

/** 群空间: everyone's check-ins for one day, picked from the last week. */
@Composable
fun SpacePane(container: AppContainer, family: Family, contentPadding: PaddingValues) {
    val today = remember { LocalDate.now() }
    var day by rememberSaveable { mutableStateOf(today.toString()) }
    val date = LocalDate.parse(day)
    var rows by remember { mutableStateOf<List<SharedCheck>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var todos by remember { mutableStateOf<List<SharedTodo>>(emptyList()) }
    val me = container.cloud.userId.orEmpty()

    LaunchedEffect(family.id) {
        while (true) {
            runCatching { container.cloud.familyTodos() }.onSuccess { todos = it }
            delay(20_000)
        }
    }

    LaunchedEffect(family.id, day) {
        rows = null
        while (true) {
            try {
                rows = container.cloud.checkins(date); error = null
            } catch (e: CloudException) {
                error = e.message
            }
            delay(15_000)
        }
    }

    // The last 7 days for everyone, for the week grid.
    var week by remember { mutableStateOf<List<SharedCheck>?>(null) }
    LaunchedEffect(family.id) {
        while (true) {
            runCatching { container.cloud.checkinsSince(today.minusDays(6)) }.onSuccess { week = it }
            delay(60_000)
        }
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // One reminder per family member per day, remembered on this phone so leaving the page can't resend it.
    val nudgePrefs = remember { context.getSharedPreferences("nudges", android.content.Context.MODE_PRIVATE) }
    var nudged by remember(today) {
        mutableStateOf(family.members.map { it.userId }.filter { nudgePrefs.getBoolean("$today:$it", false) }.toSet())
    }
    fun nudge(m: Member, left: List<String>) {
        if (m.userId in nudged) return
        nudged = nudged + m.userId
        nudgePrefs.edit().putBoolean("$today:${m.userId}", true).apply()
        scope.launch {
            try {
                container.cloud.askTuntunInGroup(
                    "请用温柔可爱的话提醒一下${m.name}：今天还有这些没完成：${left.joinToString("、")}。鼓励一下就好，别说教。", null,
                )
                android.widget.Toast.makeText(context, "豚豚去群里提醒${m.name}啦", android.widget.Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                nudged = nudged - m.userId
                nudgePrefs.edit().remove("$today:${m.userId}").apply()
                android.widget.Toast.makeText(context, e.message ?: "没发出去，再试一次", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    }

    val board = rememberCheerBoard(container, family, date)
    var cheering by remember { mutableStateOf<SharedCheck?>(null) }

    val members = family.members.sortedBy { if (it.userId == me) 0 else 1 }
    val byUser = rows.orEmpty().groupBy { it.userId }
    val todosByUser = todos.groupBy { it.userId }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "days") {
            DateStrip((6 downTo 0).map { today.minusDays(it.toLong()) }, date) { day = it.toString() }
        }
        item(key = "summary") { FamilySummary(members, byUser, date == today) }
        item(key = "week") { WeekGrid(members, week, today, date) { day = it.toString() } }
        if (error != null) {
            item(key = "error") { Text(error.orEmpty(), style = Type.Small, color = Palette.Danger, modifier = Modifier.padding(start = 4.dp)) }
        }
        items(members, key = { it.userId }) { m ->
            MemberDay(
                m, byUser[m.userId].orEmpty(), todosByUser[m.userId].orEmpty(), date, isMe = m.userId == me, loading = rows == null,
                modifier = Modifier.animateItem(),
                nudged = m.userId in nudged,
                onNudge = if (m.userId != me && date == today) { left -> nudge(m, left) } else null,
                cheersOn = { board.on(it.key) },
                onCheer = { cheering = it },
            )
        }
    }

    val open = cheering
    val owner = open?.let { family.member(it.userId) }
    if (open != null && owner != null) {
        CheerSheet(
            check = open, owner = owner, family = family, cheers = board.on(open.key), me = me,
            onToggle = { kind, meta ->
                scope.launch {
                    board.toggle(open, kind, meta)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
                }
                if (kind == com.familyhealth.app.cloud.Cheer.STICKER) {
                    Toast.makeText(context, "贴纸送给${owner.name}啦", Toast.LENGTH_SHORT).show()
                    cheering = null
                }
            },
            onDismiss = { cheering = null },
        )
    }
}

@Composable
private fun DateStrip(days: List<LocalDate>, selected: LocalDate, onPick: (LocalDate) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        days.forEach { d ->
            val on = d == selected
            val isToday = d == LocalDate.now()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .pressable(pressedScale = 0.9f) { onPick(d) }
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (on) Palette.Ink else Color.White)
                    .padding(vertical = 8.dp),
            ) {
                Text(if (isToday) "今" else weekdays[d.dayOfWeek.value - 1], fontSize = 11.sp, color = if (on) Color.White.copy(alpha = 0.7f) else Palette.Faint)
                Spacer(Modifier.height(2.dp))
                Text(d.dayOfMonth.toString(), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.White else Palette.Ink)
            }
        }
    }
}

/** One line for the whole family: everyone's progress side by side. */
@Composable
private fun FamilySummary(members: List<Member>, byUser: Map<String, List<SharedCheck>>, isToday: Boolean) {
    val tasks = byUser.values.flatten().filter { it.detail != Detail.WATER }
    val done = tasks.count { it.done }
    Card(Modifier.appear(0)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(if (isToday) "全家今天" else "全家这天", style = Type.Small)
                Spacer(Modifier.weight(1f))
                Text("$done", style = Type.Number.copy(fontSize = 22.sp))
                Text(" / ${tasks.size} 项", style = Type.Small, modifier = Modifier.padding(bottom = 3.dp))
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                members.forEach { m ->
                    val list = byUser[m.userId].orEmpty().filter { it.detail != Detail.WATER }
                    val p = if (list.isEmpty()) 0f else list.count { it.done }.toFloat() / list.size
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(contentAlignment = Alignment.Center) {
                            ProgressRing(p, memberCategory(m.userId, m.color).color, 46.dp)
                            Avatar(m.name, m.userId, 34.dp, m.color)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(m.name, style = Type.Tiny, maxLines = 1)
                    }
                }
            }
        }
    }
}

/**
 * This week at a glance: a row per person, a square per day, darker the more was done.
 * Tap a day to see it below.
 */
@Composable
private fun WeekGrid(members: List<Member>, week: List<SharedCheck>?, today: LocalDate, selected: LocalDate, onPick: (LocalDate) -> Unit) {
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val byKey = week.orEmpty().filter { it.detail != Detail.WATER }.groupBy { it.userId to it.day }
    Card(Modifier.appear(1)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("这一周", style = Type.Label)
                Spacer(Modifier.weight(1f))
                Text(if (week == null) "正在加载…" else "颜色越深完成越多", style = Type.Tiny)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(60.dp))
                days.forEach { d ->
                    Text(
                        if (d == today) "今" else weekdays[d.dayOfWeek.value - 1],
                        fontSize = 11.sp, color = if (d == selected) Palette.Ink else Palette.Faint,
                        fontWeight = if (d == selected) FontWeight.Bold else FontWeight.Normal,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f),
                    )
                }
            }
            members.forEachIndexed { row, m ->
                val cat = memberCategory(m.userId, m.color)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.width(60.dp)) {
                        Avatar(m.name, m.userId, 22.dp, m.color)
                        Spacer(Modifier.width(5.dp))
                        Text(m.name, style = Type.Tiny.copy(color = Palette.Ink), maxLines = 1)
                    }
                    days.forEachIndexed { col, d ->
                        val list = byKey[m.userId to d].orEmpty()
                        val p = if (list.isEmpty()) -1f else list.count { it.done }.toFloat() / list.size
                        // Cells fill in one after another, row by row.
                        val shown = remember { androidx.compose.animation.core.Animatable(0f) }
                        LaunchedEffect(week != null) {
                            if (week != null) { delay((row * 7 + col) * 18L); shown.animateTo(1f, tween(260)) }
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f).padding(2.dp).height(26.dp)
                                .pressable(pressedScale = 0.85f) { onPick(d) }
                                .clip(RoundedCornerShape(7.dp))
                                .background(Palette.Track)
                                .then(if (d == selected) Modifier.border(1.5.dp, Palette.Ink, RoundedCornerShape(7.dp)) else Modifier),
                        ) {
                            if (p >= 0f) Box(
                                Modifier.matchParentSize().graphicsLayer { alpha = shown.value; scaleX = 0.6f + 0.4f * shown.value; scaleY = 0.6f + 0.4f * shown.value }
                                    .clip(RoundedCornerShape(7.dp)).background(cat.color.copy(alpha = 0.18f + 0.82f * p)),
                            )
                            if (p >= 1f) SvgIcon(IconPaths.CHECK, Color.White, size = 12.dp, stroke = 3f)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ProgressRing(progress: Float, color: Color, size: androidx.compose.ui.unit.Dp, stroke: androidx.compose.ui.unit.Dp = 3.dp) {
    val p by animateFloatAsState(progress, tween(700), label = "ring")
    Canvas(Modifier.size(size)) {
        val w = stroke.toPx()
        val arc = Size(this.size.width - w, this.size.height - w)
        val tl = Offset(w / 2, w / 2)
        drawArc(Palette.Track, 0f, 360f, false, tl, arc, style = Stroke(w))
        drawArc(color, -90f, 360f * p, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MemberDay(
    m: Member, rows: List<SharedCheck>, todos: List<SharedTodo>, date: LocalDate, isMe: Boolean, loading: Boolean, modifier: Modifier,
    nudged: Boolean = false,
    onNudge: ((List<String>) -> Unit)? = null,
    cheersOn: (SharedCheck) -> List<com.familyhealth.app.cloud.Cheer> = { emptyList() },
    onCheer: ((SharedCheck) -> Unit)? = null,
) {
    val water = rows.firstOrNull { it.detail == Detail.WATER }
    val mood = rows.firstOrNull { it.detail == Detail.MOOD }?.value
    // To-dos for the chosen day, plus undated open ones; overdue open ones show on today.
    val isToday = date == LocalDate.now()
    val dayTodos = todos.filter { t ->
        when {
            t.day == date -> true
            t.day == null -> !t.done && isToday
            t.day < date -> !t.done && isToday
            else -> false
        }
    }.sortedWith(compareBy({ it.done }, { it.minute ?: Int.MAX_VALUE }))
    val tasks = rows.filter { it.detail != Detail.WATER }
    val done = tasks.count { it.done }
    val color = memberCategory(m.userId, m.color)
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(m.name, m.userId, 42.dp, m.color)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(m.name, style = Type.Label)
                        if (isMe) {
                            Spacer(Modifier.width(6.dp))
                            Text("我", fontSize = 11.sp, color = Palette.Muted, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Palette.Field).padding(horizontal = 6.dp, vertical = 1.dp))
                        }
                    }
                    Text(
                        when {
                            loading -> "正在加载…"
                            tasks.isEmpty() -> "这天还没有打卡记录"
                            done == tasks.size -> "全部完成，真棒 🎉"
                            else -> "完成 $done / ${tasks.size} 项"
                        },
                        style = Type.Small,
                    )
                }
                if (mood != null) {
                    MoodBadge(mood)
                    Spacer(Modifier.width(8.dp))
                }
                if (tasks.isNotEmpty()) {
                    Box(contentAlignment = Alignment.Center) {
                        ProgressRing(done.toFloat() / tasks.size, color.color, 44.dp, 4.dp)
                        Text("${done * 100 / tasks.size}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                    }
                }
            }
            if (tasks.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tasks.forEach { t -> TaskPill(t, cheersOn(t), onCheer?.let { f -> { f(t) } }) }
                }
                if (!isMe && onCheer != null && !loading) {
                    Spacer(Modifier.height(6.dp))
                    Text("点一下打卡，可以给${m.name}点赞、加油或送贴纸", style = Type.Tiny.copy(color = Palette.Faint))
                }
            }
            if (water != null) {
                Spacer(Modifier.height(12.dp))
                WaterLine(water, cheersOn(water), onCheer?.let { f -> { f(water) } })
            }
            val left = tasks.filter { !it.done }.map { it.name }
            if (onNudge != null && left.isNotEmpty() && !loading) {
                Spacer(Modifier.height(12.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .pressable(pressedScale = 0.94f) { if (!nudged) onNudge(left) }
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (nudged) Palette.Field else Color(0xFFE9F8EE))
                        .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    com.familyhealth.app.ui.components.TuntunAvatar(24.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (nudged) "豚豚已经去提醒啦" else "让豚豚提醒${m.name}",
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = if (nudged) Palette.Faint else Color(0xFF1F8A4C),
                    )
                }
            }
            if (dayTodos.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(if (isMe) "我公开的待办" else "${m.name}的待办", style = Type.Tiny.copy(color = Palette.Faint))
                Spacer(Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    dayTodos.take(6).forEach { TodoLine(it, date) }
                    if (dayTodos.size > 6) Text("还有 ${dayTodos.size - 6} 项…", style = Type.Tiny)
                }
            }
            val notes = tasks.filter { it.note.isNotBlank() }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Field).padding(12.dp),
                ) {
                    notes.forEach { n ->
                        val c = runCatching { Category.valueOf(n.color) }.getOrDefault(Category.Med)
                        Row(verticalAlignment = Alignment.Top) {
                            Box(Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(c.color))
                            Spacer(Modifier.width(8.dp))
                            Text("${n.name}：${n.note}", style = Type.Small.copy(color = Palette.Ink))
                        }
                    }
                }
            }
        }
    }
}

/** The person's mood that day: a small face in the mood's colour. */
@Composable
private fun MoodBadge(level: Int) {
    val c = moodColor(level.toFloat())
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(30.dp)) {
            drawCircle(c, size.minDimension / 2)
            with(SliderFace) { face(center, size.minDimension / 2, level.toFloat()) }
        }
        Text(Habits.moodLabel(level), fontSize = 10.sp, color = Palette.Faint, maxLines = 1)
    }
}

@Composable
private fun TodoLine(t: SharedTodo, date: LocalDate) {
    val overdue = !t.done && t.day != null && t.day < date
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Palette.Field).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(18.dp).clip(CircleShape)
                .background(if (t.done) Palette.SwitchOn else Color.White),
        ) { if (t.done) SvgIcon(IconPaths.CHECK, Color.White, size = 12.dp, stroke = 2.6f) }
        Spacer(Modifier.width(8.dp))
        Text(
            t.title, fontSize = 14.sp, maxLines = 1,
            color = if (t.done) Palette.Faint else Palette.Ink,
            textDecoration = if (t.done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            modifier = Modifier.weight(1f),
        )
        if (t.important && !t.done) {
            Spacer(Modifier.width(4.dp))
            SvgIcon(IconPaths.FLAG, Palette.Danger, size = 14.dp)
        }
        val time = t.minute?.let { "%02d:%02d".format(it / 60, it % 60) }
        val label = when {
            overdue -> "已逾期"
            time != null -> time
            else -> null
        }
        if (label != null) {
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 12.sp, color = if (overdue) Palette.Danger else Palette.Muted)
        }
    }
}

@Composable
private fun TaskPill(t: SharedCheck, cheers: List<com.familyhealth.app.cloud.Cheer> = emptyList(), onClick: (() -> Unit)? = null) {
    val c = runCatching { Category.valueOf(t.color) }.getOrDefault(Category.Med)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .then(if (onClick != null) Modifier.pressable(pressedScale = 0.9f, onClick = onClick) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .background(if (t.done) c.tint else Palette.Field)
            .padding(horizontal = 9.dp, vertical = 6.dp),
    ) {
        SvgIcon(IconPaths.byKey(t.icon), if (t.done) c.color else Palette.Off, size = 15.dp)
        Spacer(Modifier.width(5.dp))
        Text(t.name, fontSize = 13.sp, color = if (t.done) c.ink else Palette.Faint, fontWeight = if (t.done) FontWeight.Medium else FontWeight.Normal)
        if (t.target > 1) {
            Text(" ${t.count}/${t.target}", fontSize = 12.sp, color = if (t.done) c.ink else Palette.Faint)
        }
        if (cheers.isNotEmpty()) {
            Spacer(Modifier.width(5.dp))
            CheerCounts(cheers)
        }
    }
}

@Composable
private fun WaterLine(w: SharedCheck, cheers: List<com.familyhealth.app.cloud.Cheer> = emptyList(), onClick: (() -> Unit)? = null) {
    val p by animateFloatAsState((w.count.toFloat() / w.target.coerceAtLeast(1)).coerceIn(0f, 1f), tween(700), label = "water")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = if (onClick != null) Modifier.pressable(pressedScale = 0.97f, onClick = onClick) else Modifier,
    ) {
        SvgIcon(IconPaths.DROP, Category.Water.color, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Category.Water.tint)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(p).clip(RoundedCornerShape(4.dp)).background(Category.Water.color))
        }
        Spacer(Modifier.width(8.dp))
        Text("${w.count} / ${w.target} ml", fontSize = 12.sp, color = Category.Water.ink)
        if (cheers.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            CheerCounts(cheers)
        }
    }
}

/** Invite code, members, family name, sharing switch and leaving. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FamilySheet(container: AppContainer, family: Family, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = container.cloud.userId
    var name by remember(family.name) { mutableStateOf(family.name) }
    var share by remember { mutableStateOf(container.cloud.shareCards) }
    var summary by remember(family.dailySummary) { mutableStateOf(family.dailySummary) }
    var confirmLeave by remember { mutableStateOf(false) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Palette.Bg) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding(),
        ) {
            Card {
                Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("邀请家人加入", style = Type.Section)
                    Spacer(Modifier.height(4.dp))
                    Text("家人注册登录后，在「家庭」里输入这个邀请码", style = Type.Small)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        family.inviteCode.forEach { ch ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(width = 38.dp, height = 48.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Field),
                            ) { Text(ch.toString(), fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace, color = Palette.Ink) }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        SheetButton("复制", Palette.Field, Palette.Ink, Modifier.weight(1f)) {
                            context.getSystemService(ClipboardManager::class.java)
                                ?.setPrimaryClip(ClipData.newPlainText("邀请码", family.inviteCode))
                            Toast.makeText(context, "邀请码已复制", Toast.LENGTH_SHORT).show()
                        }
                        SheetButton("发给家人", Palette.Ink, Color.White, Modifier.weight(1f)) {
                            val text = "来「${family.name}」一起健康打卡吧！打开 App → 家庭 → 输入邀请码：${family.inviteCode}"
                            runCatching {
                                context.startActivity(
                                    Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "发给家人")
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        }
                    }
                }
            }
            Card {
                Column(Modifier.padding(vertical = 8.dp)) {
                    family.members.forEach { m ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Avatar(m.name, m.userId, 36.dp, m.color)
                            Spacer(Modifier.width(12.dp))
                            Text(m.name + if (m.userId == me) "（我）" else "", style = Type.Body, modifier = Modifier.weight(1f))
                            if (m.role == "owner") Text("创建者", style = Type.Tiny)
                        }
                    }
                }
            }
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("家庭名字", style = Type.Small)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        InputBox(name, { name = it }, "家庭名字", modifier = Modifier.weight(1f), maxLength = 16)
                        if (name.isNotBlank() && name.trim() != family.name) {
                            Spacer(Modifier.width(8.dp))
                            SheetButton("保存", Palette.Ink, Color.White, Modifier.width(72.dp)) {
                                scope.launch { runCatching { container.cloud.renameFamily(name) } }
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("打卡完成自动发到群里", style = Type.Body)
                            Text("家人能看到并点赞", style = Type.Tiny)
                        }
                        Switch(
                            checked = share,
                            onCheckedChange = { share = it; container.cloud.shareCards = it },
                            colors = SwitchDefaults.colors(checkedTrackColor = Palette.SwitchOn, checkedThumbColor = Color.White, uncheckedBorderColor = Palette.Off),
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("每日小结", style = Type.Body)
                            Text("每晚 9 点豚豚在群里总结大家的一天，只看家人可见的打卡", style = Type.Tiny)
                        }
                        Switch(
                            checked = summary,
                            onCheckedChange = { on ->
                                summary = on
                                scope.launch {
                                    if (runCatching { container.cloud.setDailySummary(on) }.isFailure) {
                                        summary = !on
                                        Toast.makeText(context, "没改成，检查一下网络", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            colors = SwitchDefaults.colors(checkedTrackColor = Palette.SwitchOn, checkedThumbColor = Color.White, uncheckedBorderColor = Palette.Off),
                        )
                    }
                }
            }
            Text(
                "退出这个家庭",
                color = Palette.Danger, fontSize = 15.sp,
                modifier = Modifier.fillMaxWidth().pressable { confirmLeave = true }.padding(vertical = 12.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("退出「${family.name}」？") },
            text = { Text("退出后看不到群消息和家人的打卡，以后可以用邀请码重新加入。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = false
                    scope.launch { runCatching { container.cloud.leaveFamily() }; onDismiss() }
                }) { Text("退出", color = Palette.Danger) }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("取消", color = Palette.Ink) } },
            containerColor = Color.White,
        )
    }
}

@Composable
private fun SheetButton(label: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(44.dp).pressable(pressedScale = 0.95f, onClick = onClick).clip(RoundedCornerShape(22.dp)).background(bg),
    ) { Text(label, color = fg, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
}
