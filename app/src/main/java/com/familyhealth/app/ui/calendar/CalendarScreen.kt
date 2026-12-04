package com.familyhealth.app.ui.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.CheckIn
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.ui.answerOf
import com.familyhealth.app.ui.clock
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.CheckCircle
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.rememberNow
import com.familyhealth.app.ui.tasksFor
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import com.familyhealth.app.ui.timeText
import com.familyhealth.app.ui.today.TimelineRow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

private const val START_PAGE = 600

@Composable
fun CalendarScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onOpenStats: () -> Unit,
    onAdd: (kind: String?, date: LocalDate) -> Unit,
    onEditEntry: (Entry) -> Unit,
) {
    val now by rememberNow()
    val today = now.toLocalDate()
    val thisMonth = YearMonth.from(today)
    val habits by container.plan.allHabits.collectAsStateWithLifecycle(emptyList())
    var selectedText by rememberSaveable { mutableStateOf(today.toString()) }
    val selected = LocalDate.parse(selectedText)
    val pager = rememberPagerState(initialPage = START_PAGE) { START_PAGE * 2 }
    var lens by rememberSaveable { mutableStateOf(0) } // 0 overview, 1 mood, 2 to-dos
    val scope = rememberCoroutineScope()
    val month = thisMonth.plusMonths((pager.currentPage - START_PAGE).toLong())

    fun select(d: LocalDate) {
        selectedText = d.toString()
        val target = START_PAGE + (YearMonth.from(d).let { (it.year - thisMonth.year) * 12 + it.monthValue - thisMonth.monthValue })
        if (target != pager.currentPage) scope.launch { pager.animateScrollToPage(target) }
    }

    val dayChecks by remember(selected) { container.repository.day(selected) }.collectAsStateWithLifecycle(emptyList())
    val dayEntries by remember(selected) { container.plan.entries(selected, selected) }.collectAsStateWithLifecycle(emptyList())
    val waterGoal by remember { container.settings.settings }.collectAsStateWithLifecycle(com.familyhealth.app.data.Settings())

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "head") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp).appear(0),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("日历", style = Type.Title)
                    AnimatedContent(
                        month,
                        transitionSpec = {
                            val up = targetState > initialState
                            (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith fadeOut()
                        },
                        label = "month",
                    ) { m -> Text("${m.year}年${m.monthValue}月", style = Type.Small) }
                }
                if (month != thisMonth || selected != today) {
                    HeadButton("今天", null) { select(today) }
                    Spacer(Modifier.width(8.dp))
                }
                HeadButton("统计", IconPaths.CHART, onOpenStats)
                Spacer(Modifier.width(8.dp))
                com.familyhealth.app.ui.settings.SettingsButton(container, com.familyhealth.app.ui.settings.LocalOpenSettings.current)
            }
        }
        item(key = "lens") {
            com.familyhealth.app.ui.components.Segmented(
                listOf("总览", "心情", "待办"), lens, { lens = it },
                Modifier.fillMaxWidth().appear(1).clip(RoundedCornerShape(12.dp)).background(Color.White),
                height = 36.dp,
            )
        }
        item(key = "month") {
            Card(Modifier.appear(1)) {
                Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 12.dp)) {
                    "一二三四五六日".forEach { c ->
                        Text(c.toString(), style = Type.Tiny, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                    }
                }
                HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().height(54.dp * 6 + 12.dp)) { page ->
                    val m = thisMonth.plusMonths((page - START_PAGE).toLong())
                    MonthGrid(container, m, habits, today, selected, lens, onSelect = ::select)
                }
                AnimatedContent(lens, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "legend") { l ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(start = 16.dp, bottom = 14.dp),
                    ) {
                        when (l) {
                            1 -> {
                                listOf(15f to "低落", 50f to "平静", 90f to "开心", 120f to "超棒").forEach { (v, t) ->
                                    Legend(com.familyhealth.app.ui.components.moodColor(v), t)
                                }
                            }
                            2 -> {
                                Legend(Category.Meal.color, "未完成待办")
                                Legend(Palette.SwitchOn, "全部完成")
                                Legend(Palette.Danger, "逾期")
                            }
                            else -> {
                                Legend(Palette.SwitchOn, "打卡完成度", ring = true)
                                Legend(Category.Water.color, "日程")
                                Legend(Category.Meal.color, "待办")
                                Legend(Category.Mood.color, "心情")
                            }
                        }
                    }
                }
            }
        }
        item(key = "day") {
            AnimatedContent(
                selected,
                // A later day slides in from the right, an earlier one from the left.
                transitionSpec = {
                    val dir = if (targetState.isAfter(initialState)) 1 else -1
                    (fadeIn(tween(220, 60)) + slideInHorizontally(tween(320, easing = com.familyhealth.app.ui.components.Motion.Emphasized)) { dir * it / 8 }) togetherWith
                        (fadeOut(tween(120)) + slideOutHorizontally(tween(320, easing = com.familyhealth.app.ui.components.Motion.Emphasized)) { -dir * it / 8 })
                },
                label = "day",
            ) { d ->
                DayDetail(
                    date = d, today = today, habits = habits,
                    checks = if (d == selected) dayChecks else emptyList(),
                    entries = if (d == selected) dayEntries else emptyList(),
                    onToggleTodo = { e -> scope.launch { container.plan.setDone(e.id, !e.done) } },
                    onOpenEntry = onEditEntry,
                    onAdd = { onAdd(null, d) },
                    waterGoal = waterGoal.waterGoalMl,
                )
            }
        }
    }
}

@Composable
private fun HeadButton(label: String, icon: String?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .height(34.dp)
            .pressable(onClick = onClick)
            .clip(RoundedCornerShape(17.dp))
            .background(Color.White)
            .padding(horizontal = 12.dp),
    ) {
        if (icon != null) {
            SvgIcon(icon, Palette.Ink, size = 16.dp, stroke = 2.2f)
            Spacer(Modifier.width(5.dp))
        }
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    }
}

@Composable
private fun Legend(color: Color, text: String, ring: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(8.dp).clip(CircleShape).let { if (ring) it.border(1.5.dp, color, CircleShape) else it.background(color) },
        )
        Spacer(Modifier.width(4.dp))
        Text(text, style = Type.Tiny)
    }
}

@Composable
private fun MonthGrid(
    container: AppContainer,
    month: YearMonth,
    habits: List<Habit>,
    today: LocalDate,
    selected: LocalDate,
    lens: Int,
    onSelect: (LocalDate) -> Unit,
) {
    val first = month.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val end = start.plusDays(41)
    val checks by remember(month) { container.repository.range(start, end) }.collectAsStateWithLifecycle(emptyList())
    val entries by remember(month) { container.plan.entries(start, end) }.collectAsStateWithLifecycle(emptyList())
    val checksByDay = remember(checks) { checks.groupBy { it.date } }
    val entriesByDay = remember(entries) { entries.groupBy { it.date } }
    val moodIds = remember(habits) { habits.filter { it.detail == com.familyhealth.app.data.Detail.MOOD }.map { it.id }.toSet() }

    Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
        for (row in 0 until 6) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val d = start.plusDays((row * 7 + col).toLong())
                    val key = d.toString()
                    val dayChecks = checksByDay[key].orEmpty()
                    val tasks = if (d.isAfter(today)) emptyList() else tasksFor(habits, dayChecks, d)
                    val fraction = if (tasks.isEmpty()) 0f else tasks.count { it.done }.toFloat() / tasks.size
                    val e = entriesByDay[key].orEmpty()
                    val mood = dayChecks.lastOrNull { it.itemId in moodIds && it.value >= 0 }?.value
                    val todos = e.filter { it.kind == Entry.TODO }
                    DayCell(
                        date = d,
                        inMonth = d.month == month.month,
                        isToday = d == today,
                        isSelected = d == selected,
                        fraction = fraction,
                        lens = lens,
                        mood = mood,
                        todoOpen = todos.count { !it.done },
                        todoDone = todos.count { it.done },
                        overdue = d.isBefore(today) && todos.any { !it.done },
                        dots = listOfNotNull(
                            Category.Water.color.takeIf { e.any { it.kind == Entry.EVENT } },
                            Category.Meal.color.takeIf { todos.isNotEmpty() },
                            mood?.let { com.familyhealth.app.ui.components.moodColor(it.toFloat()) },
                        ),
                        onClick = { onSelect(d) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    fraction: Float,
    lens: Int,
    mood: Int?,
    todoOpen: Int,
    todoDone: Int,
    overdue: Boolean,
    dots: List<Color>,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val ring by animateFloatAsState(if (lens == 0) fraction else 0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessVeryLow), label = "ring")
    val moodFill = lens == 1 && mood != null && inMonth
    val bg by animateColorAsState(
        when {
            isSelected -> Palette.Ink
            moodFill -> com.familyhealth.app.ui.components.moodColor(mood!!.toFloat())
            else -> Color.Transparent
        },
        tween(260), label = "cellBg",
    )
    val fg by animateColorAsState(
        when {
            isSelected || moodFill -> Color.White
            !inMonth -> Palette.Off
            else -> Palette.Ink
        },
        tween(200), label = "cellFg",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.height(54.dp).pressable(pressedScale = 0.88f, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(38.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val sw = 2.5.dp.toPx()
                if (ring > 0.01f && inMonth) {
                    drawArc(
                        if (ring >= 0.999f) Palette.SwitchOn else Palette.SwitchOn.copy(alpha = 0.75f),
                        -90f, 360f * ring, false, Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw),
                        style = Stroke(sw, cap = StrokeCap.Round),
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(bg)
                    .let { if (isToday && !isSelected) it.border(1.5.dp, Palette.Ink, CircleShape) else it },
            ) {
                Text(
                    "${date.dayOfMonth}", color = fg, fontSize = 14.sp,
                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
        Box(contentAlignment = Alignment.Center, modifier = Modifier.height(12.dp)) {
            when (lens) {
                1 -> if (mood != null && inMonth) {
                    Canvas(Modifier.size(11.dp)) {
                        drawCircle(com.familyhealth.app.ui.components.moodColor(mood.toFloat()), size.minDimension / 2)
                        with(com.familyhealth.app.ui.components.SliderFace) { face(center, size.minDimension / 2, mood.toFloat()) }
                    }
                }
                2 -> if (inMonth && (todoOpen + todoDone) > 0) {
                    if (todoOpen == 0) SvgIcon(IconPaths.CHECK, Palette.SwitchOn, size = 11.dp, stroke = 3f)
                    else Text(
                        "$todoOpen", fontSize = 9.sp, color = Color.White, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(5.dp))
                            .background(if (overdue) Palette.Danger else Category.Meal.color)
                            .padding(horizontal = 4.dp),
                    )
                }
                else -> Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 2.dp)) {
                    dots.forEach { c -> Box(Modifier.size(4.dp).clip(CircleShape).background(if (inMonth) c else c.copy(alpha = 0.3f))) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayDetail(
    date: LocalDate,
    today: LocalDate,
    habits: List<Habit>,
    checks: List<CheckIn>,
    entries: List<Entry>,
    onToggleTodo: (Entry) -> Unit,
    onOpenEntry: (Entry) -> Unit,
    onAdd: () -> Unit,
    waterGoal: Int,
) {
    val tasks = tasksFor(habits, checks, date)
    val future = date.isAfter(today)
    // Water counts as one check-in, the same way the Today page counts it.
    val water = habits.firstOrNull { it.isWater && it.enabled }
    val waterMl = checks.filter { it.itemId == com.familyhealth.app.data.Habits.WATER }.sumOf { it.value }
    val waterDone = water != null && waterMl >= waterGoal
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 14.dp)) {
                Column(Modifier.weight(1f)) {
                    val rel = when (date) {
                        today -> "今天"
                        today.minusDays(1) -> "昨天"
                        today.plusDays(1) -> "明天"
                        else -> ""
                    }
                    Text("${date.monthValue}月${date.dayOfMonth}日 周${"一二三四五六日"[date.dayOfWeek.value - 1]}", style = Type.Section)
                    if (rel.isNotEmpty()) Text(rel, style = Type.Tiny)
                }
                Text(
                    "＋ 在这天添加", style = Type.Small.copy(color = Palette.Ink, fontWeight = FontWeight.Medium),
                    modifier = Modifier.pressable(onClick = onAdd).clip(RoundedCornerShape(12.dp)).background(Palette.Field)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            val moodIds = habits.filter { it.detail == com.familyhealth.app.data.Detail.MOOD }.map { it.id }.toSet()
            val mood = checks.lastOrNull { it.itemId in moodIds && it.value >= 0 }?.value
            if (mood != null) {
                val mc = com.familyhealth.app.ui.components.moodColor(mood.toFloat())
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Brush.horizontalGradient(listOf(mc.copy(alpha = 0.18f), Color.White)))
                        .padding(10.dp),
                ) {
                    Canvas(Modifier.size(30.dp)) {
                        drawCircle(mc, size.minDimension / 2)
                        with(com.familyhealth.app.ui.components.SliderFace) { face(center, size.minDimension / 2, mood.toFloat()) }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text("心情 ${com.familyhealth.app.data.Habits.moodLabel(mood)}", style = Type.Label.copy(fontSize = 15.sp))
                    Spacer(Modifier.weight(1f))
                    Text("$mood%", style = Type.Label.copy(color = mc))
                }
            }
            // Check-ins: filled chips for done, outlined for missed or upcoming.
            val doneCount = tasks.count { it.done } + if (waterDone) 1 else 0
            val total = tasks.size + if (water != null) 1 else 0
            Text(
                if (future) "这天要打卡 $total 项" else "打卡 $doneCount/$total",
                style = Type.Small, modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 8.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            ) {
                tasks.forEach { t ->
                    val c = t.habit.category
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (t.done) c.tint else Palette.Field)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        if (t.done) {
                            SvgIcon(IconPaths.CHECK, c.color, size = 12.dp, stroke = 3f)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            t.habit.name + if (t.habit.target > 1) " ${t.count}/${t.habit.target}" else "",
                            fontSize = 12.sp, color = if (t.done) c.ink else Palette.Faint,
                            fontWeight = if (t.done) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
                if (water != null) {
                    val c = Category.Water
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (waterDone) c.tint else Palette.Field)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        if (waterDone) {
                            SvgIcon(IconPaths.CHECK, c.color, size = 12.dp, stroke = 3f)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            if (waterMl > 0) "喝水 $waterMl ml" else "喝水",
                            fontSize = 12.sp, color = if (waterDone || waterMl > 0) c.ink else Palette.Faint,
                            fontWeight = if (waterDone) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
                if (tasks.isEmpty() && water == null) Text("这天没有打卡项目", style = Type.Tiny)
            }
        }

        val plans = entries.filter { it.kind != Entry.NOTE }
        if (plans.isNotEmpty()) {
            Card {
                Text("日程和待办", style = Type.Label, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 4.dp))
                plans.forEach { e ->
                    key(e.id) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { onOpenEntry(e) }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            if (e.kind == Entry.TODO) {
                                CheckCircle(e.done, Category.Meal.color, false, { onToggleTodo(e) }, e.title)
                            } else {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
                                    Text(
                                        e.timeText(), fontSize = 12.sp, color = Category.Water.ink, fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Category.Water.tint).padding(horizontal = 6.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    e.title, fontSize = 15.sp, color = if (e.done) Palette.Faint else Palette.Ink,
                                    textDecoration = if (e.done) TextDecoration.LineThrough else null,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (e.body.isNotBlank()) Text(e.body, style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (e.important) SvgIcon(IconPaths.FLAG, Palette.Danger, size = 14.dp)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        val notes = entries.filter { it.kind == Entry.NOTE }
        val answers = tasks.mapNotNull { t -> answerOf(t)?.let { t to it } }
        Card {
            Text("这天的记录", style = Type.Label, modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp))
            if (notes.isEmpty() && answers.isEmpty()) {
                Text(if (future) "还没到这天" else "这天没有记录", style = Type.Small, modifier = Modifier.padding(start = 16.dp, bottom = 16.dp))
            } else {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                    val rows = notes.map { it.createdAt to it as Any } + answers.map { it.first.latest!!.createdAt to it as Any }
                    val sorted = rows.sortedBy { it.first }
                    sorted.forEachIndexed { i, (at, item) ->
                        if (item is Entry) {
                            TimelineRow(at.clock(), Entry.tagCategory(item.tag).color, item.tag.ifEmpty { "随手记" }, item.body.ifEmpty { item.title }, i == sorted.lastIndex) { onOpenEntry(item) }
                        } else {
                            @Suppress("UNCHECKED_CAST")
                            val pair = item as Pair<com.familyhealth.app.ui.TaskState, String>
                            val (t, a) = pair
                            TimelineRow(at.clock(), t.habit.category.color, t.habit.name, a, i == sorted.lastIndex) {}
                        }
                    }
                }
            }
        }
    }
}
