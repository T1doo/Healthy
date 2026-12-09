package com.familyhealth.app.ui.today

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Settings
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.DayPart
import com.familyhealth.app.ui.TaskState
import com.familyhealth.app.ui.answerOf
import com.familyhealth.app.ui.cnDate
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.CheckCircle
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.RollingNumber
import com.familyhealth.app.ui.components.SegmentRing
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.WaterGlass
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.components.tick
import com.familyhealth.app.ui.greeting
import com.familyhealth.app.ui.hm
import com.familyhealth.app.ui.partOf
import com.familyhealth.app.ui.rememberNow
import com.familyhealth.app.ui.tasksFor
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import com.familyhealth.app.ui.timeText
import com.familyhealth.app.ui.clock
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.random.Random

@Composable
fun TodayScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onOpenWater: () -> Unit,
    onOpenMe: () -> Unit,
    onShare: (kind: String) -> Unit = {},
    onOpenAssistant: () -> Unit,
    onOpenHabits: () -> Unit,
    onAdd: (kind: String?, date: LocalDate) -> Unit,
    onEditEntry: (Entry) -> Unit,
    onOpenFamily: () -> Unit = {},
    onOpenTodos: () -> Unit = {},
    onOpenTuntun: (quick: String?) -> Unit = { onOpenAssistant() },
) {
    val now by rememberNow()
    val today = now.toLocalDate()
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val habits by container.plan.allHabits.collectAsStateWithLifecycle(emptyList())
    val checks by remember(today) { container.repository.day(today) }.collectAsStateWithLifecycle(emptyList())
    val entries by remember(today) { container.plan.entries(today, today) }.collectAsStateWithLifecycle(emptyList())
    val openTodos by remember(today) { container.plan.openTodos(today) }.collectAsStateWithLifecycle(emptyList())
    val activeDates by remember(today) { container.repository.activeDates(today.minusDays(400)) }
        .collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val familyState by container.cloud.family.collectAsStateWithLifecycle()
    val inFamily = (familyState as? com.familyhealth.app.cloud.FamilyState.In)?.family?.members?.let { it.size > 1 } == true

    val tasks = tasksFor(habits, checks, today)
    val water = habits.firstOrNull { it.isWater && it.enabled }
    val waterMl = checks.filter { it.itemId == Habits.WATER }.sumOf { it.value }
    val waterDone = water != null && waterMl >= settings.waterGoalMl
    val total = tasks.size + if (water != null) 1 else 0
    val done = tasks.count { it.done } + if (waterDone) 1 else 0
    val nextId = tasks.firstOrNull { !it.done }?.habit?.id
    val streak = streakOf(activeDates.toSet(), today)

    var celebrate by remember { mutableIntStateOf(0) }
    var lastDone by remember { mutableIntStateOf(-1) }
    LaunchedEffect(done, total) {
        if (lastDone in 0 until total && done == total && total > 0) celebrate++
        lastDone = done
    }

    var sheetFor by rememberSaveable { mutableStateOf<String?>(null) }
    var bellFor by remember { mutableStateOf<com.familyhealth.app.data.Habit?>(null) }
    bellFor?.let { h ->
        com.familyhealth.app.ui.settings.ReminderSheet(h, settings.defaultRemind, onDismiss = { bellFor = null }) { updated ->
            scope.launch {
                container.plan.saveHabit(updated)
                Reminders.rescheduleAll(context.applicationContext)
            }
            bellFor = null
        }
    }

    fun tapCircle(t: TaskState) {
        scope.launch {
            val h = t.habit
            when {
                h.target > 1 && !t.done -> container.repository.addOne(today, h.id)
                h.target > 1 -> container.repository.undoLatest(today, h.id)
                t.done -> container.repository.undo(today, h.id)
                else -> {
                    container.repository.checkIn(today, h.id, if (h.detail == Detail.MOOD || h.detail == Detail.GUT) -1 else 0)
                    if (h.detail in Detail.asks) sheetFor = h.id
                }
            }
            if (!t.done) Reminders.dismissHabit(context, h.id)
        }
    }

    val agenda = (entries.filter { it.kind != Entry.NOTE } + openTodos.filter { it.date.isNotEmpty() })
        .distinctBy { it.id }
        .sortedWith(compareBy({ it.done }, { it.minute ?: 9999 }, { it.createdAt }))
    val notes = entries.filter { it.kind == Entry.NOTE }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = contentPadding.calculateTopPadding() + 14.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") {
                Header(container, today, greeting(now), settings.name, Modifier.appear(0), onOpenMe, onOpenAssistant)
            }
            item(key = "say") { SayBar(container, onOpenTuntun, Modifier.appear(1)) }
            if (inFamily) {
                item(key = "cheers") {
                    com.familyhealth.app.ui.family.CheersInbox(container, Modifier.animateItem())
                }
            }
            item(key = "summary") {
                SummaryCard(
                    segments = tasks.map { it.habit.category.color to it.done } +
                        (if (water != null) listOf(Category.Water.color to waterDone) else emptyList()),
                    done = done, total = total, streak = streak,
                    categories = (tasks.map { it.habit.category } + if (water != null) listOf(Category.Water) else emptyList()).distinct(),
                    modifier = Modifier.appear(1),
                    onShare = onShare,
                )
            }
            if (water != null) {
                item(key = "water") {
                    WaterCard(
                        ml = waterMl, goal = settings.waterGoalMl, cupMl = settings.cupMl,
                        onOpen = onOpenWater,
                        onAdd = {
                            scope.launch {
                                container.repository.addWater(today, settings.cupMl)
                                Reminders.dismiss(context, Habits.WATER)
                            }
                        },
                        modifier = Modifier.appear(3),
                    )
                }
            }
            item(key = "tasks") {
                TasksCard(
                    tasks = tasks, nextId = nextId,
                    onCircle = ::tapCircle,
                    onOpen = { sheetFor = it.habit.id },
                    onBell = { bellFor = it.habit },
                    onManage = onOpenHabits,
                    modifier = Modifier.appear(4),
                    onReorder = { ids -> scope.launch { container.plan.reorderHabits(ids) } },
                )
            }
            item(key = "agenda") {
                AgendaCard(
                    agenda, today,
                    onToggle = { e -> scope.launch { container.plan.setDone(e.id, !e.done) } },
                    onOpen = onEditEntry,
                    onAdd = { onAdd(null, today) },
                    onOpenTodos = onOpenTodos,
                    modifier = Modifier.appear(5),
                )
            }
            if (inFamily) {
                item(key = "family") {
                    com.familyhealth.app.ui.family.FamilyPulse(container, onOpenFamily, Modifier.appear(6))
                }
            }
        }
        Confetti(trigger = celebrate)
    }

    val sheetTask = tasks.firstOrNull { it.habit.id == sheetFor }
    if (sheetTask != null) {
        CheckInSheet(
            task = sheetTask,
            onDismiss = { sheetFor = null },
            onCheck = { tapCircle(sheetTask) },
            onAddOne = { scope.launch { container.repository.addOne(today, sheetTask.habit.id); Reminders.dismissHabit(context, sheetTask.habit.id) } },
            onRemoveOne = { scope.launch { container.repository.undoLatest(today, sheetTask.habit.id) } },
            onSave = { value, note ->
                scope.launch {
                    val h = sheetTask.habit
                    if (sheetTask.count == 0) {
                        container.repository.checkIn(today, h.id, value)
                        Reminders.dismissHabit(context, h.id)
                    }
                    container.repository.updateDetail(today, h.id, value, note)
                }
            },
        )
    }
}

@Composable
private fun Header(
    container: AppContainer,
    today: LocalDate,
    hello: String,
    name: String,
    modifier: Modifier,
    onOpenMe: () -> Unit,
    onOpenAssistant: () -> Unit,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(today.cnDate(), style = Type.Small)
            Text(if (name.isBlank()) hello else "$name，$hello", style = Type.Title)
        }
        com.familyhealth.app.ui.settings.SettingsButton(container, onOpenMe)
    }
}

@Composable
private fun CardTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = Type.Section, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action, style = Type.Small.copy(color = Palette.Ink, fontWeight = FontWeight.Medium),
                modifier = Modifier
                    .pressable(onClick = onAction)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Palette.Field)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun AgendaCard(
    items: List<Entry>,
    today: LocalDate,
    onToggle: (Entry) -> Unit,
    onOpen: (Entry) -> Unit,
    onAdd: () -> Unit,
    onOpenTodos: () -> Unit,
    modifier: Modifier,
) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val todos = items.filter { it.kind == Entry.TODO }
    Card(modifier.animateContentSize(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow))) {
        CardTitle("待办与日程", "全部待办 ›", onOpenTodos)
        if (todos.isNotEmpty()) {
            val done = todos.count { it.done }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)) {
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Category.Meal.tint)) {
                    val p by androidx.compose.animation.core.animateFloatAsState(done.toFloat() / todos.size, label = "todoBar")
                    Box(Modifier.fillMaxWidth(p).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Category.Meal.color))
                }
                Spacer(Modifier.width(10.dp))
                Text("待办 $done/${todos.size}", style = Type.Tiny.copy(color = Category.Meal.ink))
            }
        }
        if (items.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 14.dp)
                    .fillMaxWidth()
                    .pressable(pressedScale = 0.98f, onClick = onAdd)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Palette.Field)
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                SvgIcon(IconPaths.PLUS, Category.Meal.color, size = 18.dp, stroke = 2.4f)
                Spacer(Modifier.width(8.dp))
                Text("今天还没有安排，点这里加一个待办或日程", style = Type.Small)
            }
            return@Card
        }
        val shown = if (showAll) items else items.take(4)
        shown.forEach { e -> key(e.id) { AgendaRow(e, today, onToggle, onOpen) } }
        if (items.size > 4) {
            Text(
                if (showAll) "收起" else "还有 ${items.size - 4} 项",
                style = Type.Small,
                modifier = Modifier.fillMaxWidth().pressable { showAll = !showAll }.padding(start = 16.dp, top = 4.dp, bottom = 12.dp),
            )
        } else Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().pressable(onClick = onAdd).padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp),
        ) {
            SvgIcon(IconPaths.PLUS, Palette.Faint, size = 16.dp, stroke = 2.2f)
            Spacer(Modifier.width(8.dp))
            Text("添加", style = Type.Small)
        }
    }
}

@Composable
private fun AgendaRow(e: Entry, today: LocalDate, onToggle: (Entry) -> Unit, onOpen: (Entry) -> Unit) {
    val isTodo = e.kind == Entry.TODO
    val color = if (isTodo) Category.Meal.color else Category.Water.color
    val textColor by animateColorAsState(if (e.done) Palette.Faint else Palette.Ink, label = "agendaText")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pressable(pressedScale = 0.98f) { onOpen(e) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (isTodo) {
            CheckCircle(done = e.done, color = color, highlight = false, onClick = { onToggle(e) }, label = e.title)
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp),
            ) {
                Text(
                    e.timeText(), color = Category.Water.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Category.Water.tint).padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.important) {
                    SvgIcon(IconPaths.FLAG, Palette.Danger, size = 14.dp)
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    e.title, fontSize = 15.sp, color = textColor, fontWeight = FontWeight.Medium,
                    textDecoration = if (e.done) TextDecoration.LineThrough else null,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            val sub = buildList {
                if (isTodo) add("待办")
                val d = e.localDate
                if (isTodo && d != null && d.isBefore(today)) add("${d.monthValue}月${d.dayOfMonth}日 · 已过期")
                if (isTodo && e.minute != null) add(e.timeText())
                if (e.remind > 0) add(if (e.remind == 2) "响铃" else "提醒")
                if (e.body.isNotBlank() && !isTodo) add(e.body)
            }.joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TasksCard(
    tasks: List<TaskState>,
    nextId: String?,
    onCircle: (TaskState) -> Unit,
    onOpen: (TaskState) -> Unit,
    onBell: (TaskState) -> Unit,
    onManage: () -> Unit,
    modifier: Modifier,
    onReorder: (List<String>) -> Unit = {},
) {
    val context = LocalContext.current
    Card(modifier) {
        CardTitle("打卡", "管理", onManage)
        if (tasks.isEmpty()) {
            Text("今天没有要打卡的项目，点“管理”添加", style = Type.Small, modifier = Modifier.padding(14.dp))
            return@Card
        }
        val groups = tasks.groupBy { partOf(it.habit.firstTime) }
        val anyTime = tasks.any { it.habit.firstTime != null }
        // Nothing reminds yet (items start without preset times): show where to set one.
        if (tasks.none { it.habit.remind != com.familyhealth.app.data.Remind.OFF }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 2.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Category.Sun.tint)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                SvgIcon(IconPaths.BELL, Category.Sun.ink, size = 15.dp, stroke = 2.2f)
                Spacer(Modifier.width(8.dp))
                Text("想到点被提醒？点项目右边的小铃铛，自己选个时间", style = Type.Tiny.copy(color = Category.Sun.ink))
            }
        }
        DayPart.entries.forEach { part ->
            val list = groups[part] ?: return@forEach
            // One untimed group needs no "随时" heading.
            if (groups.size > 1 || part != DayPart.Anytime) Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 2.dp),
            ) {
                Text(part.label, style = Type.Tiny.copy(fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f).height(1.dp).background(Palette.Bg))
                Spacer(Modifier.width(8.dp))
                Text("${list.count { it.done }}/${list.size}", style = Type.Tiny)
            }
            // Long-press a row and drag it to change the order; it stays in its part of the day.
            com.familyhealth.app.ui.components.ReorderColumn(
                items = list,
                key = { it.habit.id },
                onReorder = { moved ->
                    context.getSharedPreferences("today_ui", android.content.Context.MODE_PRIVATE).edit().putBoolean("reordered", true).apply()
                    onReorder(moved.map { it.habit.id })
                },
            ) { t, lifted ->
                TaskRow(
                    t, isNext = t.habit.id == nextId, showTime = anyTime, lifted = lifted,
                    onCircle = { onCircle(t) },
                    onOpen = { if (!justDropped()) onOpen(t) },
                    onBell = { if (!justDropped()) onBell(t) },
                )
            }
        }
        // Until the first drag, tell people the rows can be moved.
        val prefs = remember { context.getSharedPreferences("today_ui", android.content.Context.MODE_PRIVATE) }
        var hint by remember { mutableStateOf(!prefs.getBoolean("reordered", false)) }
        LaunchedEffect(tasks.map { it.habit.sort }) {
            if (prefs.getBoolean("reordered", false)) hint = false
        }
        AnimatedVisibility(hint && tasks.size > 1) {
            Text(
                "长按一项上下拖动，可以调整顺序",
                style = Type.Tiny.copy(color = Palette.Faint),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun TaskRow(t: TaskState, isNext: Boolean, showTime: Boolean, lifted: Boolean = false, onCircle: () -> Unit, onOpen: () -> Unit, onBell: () -> Unit) {
    val h = t.habit
    val rowBg by animateColorAsState(if (isNext && !lifted) Color(0xFFFAFAFB) else Color.White, label = "row")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(if (lifted) 14.dp else 0.dp))
            .background(rowBg)
            .pressable(pressedScale = 0.98f, onClick = onOpen)
            .padding(start = 16.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
    ) {
        if (showTime) Text(h.firstTime?.hm() ?: "", style = Type.Small, modifier = Modifier.width(46.dp))
        IconTile(h.iconPath, h.category.color, h.category.tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(h.name, style = Type.Label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AnimatedVisibility(isNext && !t.done, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                    Text(
                        "下一项",
                        color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Palette.Ink)
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                }
            }
            val answer = answerOf(t)
            val sub = when {
                t.count == 0 -> h.prompt.ifEmpty { if (h.target > 1) "每天 ${h.target} 次" else "点圆圈完成" }
                h.target > 1 -> "已完成 ${t.count}/${h.target} 次" + (answer?.let { " · $it" } ?: "")
                answer != null -> "${t.latest!!.createdAt.clock()} · $answer"
                h.detail in Detail.asks -> "${t.latest!!.createdAt.clock()} · 点这里记一下"
                else -> "${t.latest!!.createdAt.clock()} 已完成 · 记一句"
            }
            Text(
                sub, style = Type.Small, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (t.count > 0 && answer == null && h.target == 1) Palette.Faint else Palette.Muted,
            )
        }
        // Bell: lit when this item reminds; tap to change the reminder right here.
        val ringing = h.remind != com.familyhealth.app.data.Remind.OFF
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .semantics { contentDescription = "${h.name}的提醒" }
                .pressable(pressedScale = 0.8f, onClick = onBell),
        ) {
            SvgIcon(IconPaths.BELL, if (ringing) h.category.color else Palette.Off, size = 17.dp, stroke = if (ringing) 2.2f else 1.8f)
            if (!ringing) Box(Modifier.size(20.dp, 1.6.dp).graphicsLayer { rotationZ = -40f }.background(Palette.Off))
        }
        if (h.target > 1) {
            CountCircle(t.count, h.target, h.category.color, isNext, onCircle)
        } else {
            CheckCircle(done = t.done, color = h.category.color, highlight = isNext, onClick = onCircle, label = h.name)
        }
    }
}

/** A check circle split into [target] arcs that fill one by one; shows the count inside. */
@Composable
private fun CountCircle(count: Int, target: Int, color: Color, highlight: Boolean, onClick: () -> Unit) {
    val progress by animateFloatAsState(
        (count.toFloat() / target).coerceAtMost(1f),
        spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow), label = "count",
    )
    val done = count >= target
    val bg by animateColorAsState(if (done) color else Color.White, label = "countBg")
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .pressable(pressedScale = 0.85f, role = Role.Button, onClick = onClick)
                .clip(CircleShape)
                .background(bg),
        ) {
            Canvas(Modifier.size(32.dp)) {
                val sw = 2.5.dp.toPx()
                val gap = if (target > 1) 18f else 0f
                val per = 360f / target
                for (i in 0 until target) {
                    drawArc(
                        if (done) color else if (highlight) Palette.Ink.copy(alpha = 0.25f) else Palette.Off,
                        -90f + i * per + gap / 2, per - gap, false,
                        Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round),
                    )
                }
                val filled = progress * target
                for (i in 0 until target) {
                    val f = (filled - i).coerceIn(0f, 1f)
                    if (f > 0f) drawArc(
                        color, -90f + i * per + gap / 2, (per - gap) * f, false,
                        Offset(sw / 2, sw / 2), Size(size.width - sw, size.height - sw), style = Stroke(sw, cap = StrokeCap.Round),
                    )
                }
            }
            if (done) SvgIcon(IconPaths.CHECK, Color.White, size = 18.dp, stroke = 3.2f)
            else Text("$count", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (count > 0) color else Palette.Faint)
        }
    }
}

@Composable
private fun JournalCard(
    notes: List<Entry>,
    answers: List<Pair<TaskState, String>>,
    onAdd: () -> Unit,
    onOpenNote: (Entry) -> Unit,
    onOpenTask: (TaskState) -> Unit,
    modifier: Modifier,
) {
    Card(modifier) {
        CardTitle("今天的记录", "＋ 记一笔", onAdd)
        if (notes.isEmpty() && answers.isEmpty()) {
            Text(
                "吃了什么、睡得怎样、身体感觉，都可以随手记下来",
                style = Type.Small, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            )
            return@Card
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
            val rows = notes.map { Triple(it.createdAt, it as Any, 0) } + answers.map { Triple(it.first.latest!!.createdAt, it as Any, 1) }
            val sorted = rows.sortedBy { it.first }
            sorted.forEachIndexed { i, (at, item, kind) ->
                val (color, title, text, click) = if (kind == 0) {
                    val e = item as Entry
                    Quad(Entry.tagCategory(e.tag).color, e.tag.ifEmpty { "随手记" }, e.body.ifEmpty { e.title }, { onOpenNote(e) })
                } else {
                    @Suppress("UNCHECKED_CAST")
                    val pair = item as Pair<TaskState, String>
                    val (t, a) = pair
                    Quad(t.habit.category.color, t.habit.name, a, { onOpenTask(t) })
                }
                TimelineRow(at.clock(), color, title, text, last = i == sorted.lastIndex, onClick = click)
            }
        }
    }
}

private data class Quad(val color: Color, val title: String, val text: String, val click: () -> Unit)

/** A dot on a thin line, then the time, a colored label and the text. */
@Composable
fun TimelineRow(time: String, color: Color, title: String, text: String, last: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onClick)) {
        Box(Modifier.width(14.dp).height(if (last) 22.dp else 48.dp)) {
            Box(Modifier.padding(top = 6.dp).size(9.dp).clip(CircleShape).background(color).align(Alignment.TopCenter))
            if (!last) Box(Modifier.padding(top = 18.dp).width(1.5.dp).fillMaxSize().background(Palette.Hairline).align(Alignment.TopCenter))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
                Spacer(Modifier.width(6.dp))
                Text(time, style = Type.Tiny)
            }
            Text(text, style = Type.Body.copy(fontSize = 14.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun streakOf(dates: Set<String>, today: LocalDate): Int {
    var day = if (today.toString() in dates) today else today.minusDays(1)
    var n = 0
    while (day.toString() in dates) {
        n++
        day = day.minusDays(1)
    }
    return n
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SummaryCard(
    segments: List<Pair<Color, Boolean>>,
    done: Int,
    total: Int,
    streak: Int,
    categories: List<Category>,
    modifier: Modifier,
    onShare: (String) -> Unit = {},
) {
    val allDone = total > 0 && done >= total
    // 豚豚 peeks up from the card's bottom edge, and pops up to cheer once everything is done.
    Card(modifier) {
        Box {
            Row(Modifier.padding(start = 14.dp, top = 14.dp, bottom = 14.dp, end = 76.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(80.dp)) {
                    SegmentRing(segments, Modifier.fillMaxSize(), strokeWidth = 8.dp)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            RollingNumber(done, Type.Number.copy(fontSize = 22.sp))
                            Text("/$total", style = Type.Small.copy(fontSize = 13.sp), modifier = Modifier.padding(bottom = 3.dp))
                        }
                        Text("今日完成", style = Type.Tiny.copy(fontSize = 11.sp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val cheer = when {
                        total == 0 -> "去“我的”里选几项开始吧"
                        done >= total -> "今天全部完成，真棒！"
                        done * 2 >= total -> "已经过半，继续加油"
                        done > 0 -> "开了个好头"
                        else -> "新的一天，慢慢来"
                    }
                    Text(cheer, style = Type.Label.copy(fontSize = 16.sp))
                    if (streak > 0) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .pressable(pressedScale = 0.92f) { onShare("streak") }
                                .clip(RoundedCornerShape(10.dp))
                                .background(Palette.StreakTint)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            SvgIcon(IconPaths.FLAME, Palette.Streak, size = 13.dp)
                            Spacer(Modifier.width(4.dp))
                            Text("连续打卡 $streak 天", color = Palette.StreakInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            if (streak in shareMilestones) {
                                Text(" · 分享", color = Palette.Streak, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        categories.take(4).forEach { c ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(c.color))
                                Spacer(Modifier.width(4.dp))
                                Text(categoryName(c), style = Type.Tiny.copy(fontSize = 11.sp))
                            }
                        }
                    }
                }
            }
            ShareChip(Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp)) { onShare("day") }
            androidx.compose.animation.Crossfade(allDone, label = "mascot", modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp)) { cheer ->
                if (cheer) com.familyhealth.app.ui.components.Tuntun(com.familyhealth.app.ui.components.Pose.Cheer, 86.dp, Modifier.offset(y = 4.dp))
                else com.familyhealth.app.ui.components.Tuntun(com.familyhealth.app.ui.components.Pose.Peek, 72.dp, Modifier.offset(y = 8.dp), still = true)
            }
        }
    }
}

/** Streak lengths worth a "share it" nudge on the streak chip. */
private val shareMilestones = setOf(3, 7, 14, 21, 30, 50, 100, 200, 365)

/** Small "分享" pill in the summary card's corner; opens the poster page. */
@Composable
private fun ShareChip(modifier: Modifier, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .semantics { contentDescription = "分享海报"; role = Role.Button }
            .pressable(pressedScale = 0.9f, onClick = onClick)
            .clip(RoundedCornerShape(12.dp))
            .background(Palette.Field)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        SvgIcon(SHARE_ICON, Palette.Muted, size = 13.dp, stroke = 2.2f)
        Spacer(Modifier.width(3.dp))
        Text("分享", fontSize = 12.sp, color = Palette.Muted, fontWeight = FontWeight.SemiBold)
    }
}

private const val SHARE_ICON = "M12 15V4M7.5 8.5L12 4l4.5 4.5M5 13v6h14v-6"

private fun categoryName(c: Category) = when (c) {
    Category.Sleep -> "作息"
    Category.Meal -> "饮食"
    Category.Water -> "饮水"
    Category.Gut -> "通畅"
    Category.Wash -> "洗漱"
    Category.Mood -> "心情"
    Category.Med -> "吃药"
    Category.Sun -> "晒太阳"
    Category.Fruit -> "蔬果"
    Category.Weight -> "体重"
}

@Composable
private fun WaterCard(ml: Int, goal: Int, cupMl: Int, onOpen: () -> Unit, onAdd: () -> Unit, modifier: Modifier) {
    val cups = (goal + cupMl - 1) / cupMl
    val filled = ml / cupMl
    Card(modifier.pressable(pressedScale = 0.98f, onClick = onOpen)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("今日饮水", style = Type.Small)
                Row(verticalAlignment = Alignment.Bottom) {
                    RollingNumber(ml, Type.Number)
                    Text(" / $goal ml", style = Type.Small.copy(fontSize = 14.sp), modifier = Modifier.padding(bottom = 4.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(cups.coerceAtMost(10)) { i ->
                        val c by animateColorAsState(if (i < filled) Category.Water.color else Color(0xFFE3EEFA), tween(400), label = "cup")
                        Box(Modifier.width(18.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(c))
                    }
                }
            }
            WaterGlass(ml.toFloat() / goal, Modifier.width(46.dp).height(62.dp))
            Spacer(Modifier.width(14.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .semantics { contentDescription = "喝了一杯"; role = Role.Button }
                    .pressable(pressedScale = 0.85f, onClick = onAdd)
                    .clip(CircleShape)
                    .background(Category.Water.color),
            ) { SvgIcon(IconPaths.PLUS, Color.White, size = 22.dp, stroke = 2.6f) }
        }
    }
}

@Composable
private fun Confetti(trigger: Int) {
    if (trigger == 0) return
    val view = LocalView.current
    val progress = remember(trigger) { Animatable(0f) }
    val pieces = remember(trigger) {
        val colors = Category.entries.map { it.color }
        List(70) {
            Triple(Random.nextFloat(), Random.nextFloat() * 0.6f + 0.4f, colors[it % colors.size]) to Random.nextFloat()
        }
    }
    LaunchedEffect(trigger) {
        view.tick()
        progress.animateTo(1f, tween(1800, easing = FastOutSlowInEasing))
    }
    if (progress.value >= 1f) return
    Canvas(Modifier.fillMaxSize()) {
        val p = progress.value
        pieces.forEach { (spec, drift) ->
            val (x, speed, color) = spec
            val y = -40f + p * size.height * speed * 1.2f
            val dx = (drift - 0.5f) * 160f * p
            drawCircle(color.copy(alpha = 1f - p * 0.8f), radius = 5f + drift * 5f, center = Offset(x * size.width + dx, y))
        }
    }
}
