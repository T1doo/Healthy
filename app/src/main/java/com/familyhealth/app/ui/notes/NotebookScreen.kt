package com.familyhealth.app.ui.notes

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Remind
import com.familyhealth.app.data.Settings
import com.familyhealth.app.data.WhenParser
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.clock
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.Tuntun
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.settings.LocalOpenSettings
import com.familyhealth.app.ui.settings.SettingsButton
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import com.familyhealth.app.ui.todo.TodoRow
import com.familyhealth.app.ui.weekChar
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

private data class Group(val key: String, val title: String, val tint: Color, val items: List<Entry>)

/**
 * 笔记: to-dos and the diary in one tab. To-dos group themselves by when they are due;
 * the diary shows each day's page (which 豚豚 can write) and the quick notes of that day.
 * One box on top takes either: 「明天下午三点复查」 becomes a to-do with a reminder.
 */
@Composable
fun NotebookScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onEdit: (Entry) -> Unit,
    onAdd: (kind: String, date: LocalDate) -> Unit,
    onTuntun: (String?) -> Unit,
) {
    // Follows the clock, so a notebook left open overnight moves on to the new day.
    val now by com.familyhealth.app.ui.rememberNow()
    val today = now.toLocalDate()
    val todos by container.plan.todos.collectAsStateWithLifecycle(emptyList())
    val days by remember(today) { container.plan.entries(today.minusDays(60), today) }.collectAsStateWithLifecycle(emptyList())
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    var tab by rememberSaveable { mutableStateOf(0) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val openSettings = LocalOpenSettings.current
    val context = androidx.compose.ui.platform.LocalContext.current

    val open = todos.filter { !it.done }
    val done = todos.filter { it.done }
    val endOfWeek = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
    val groups = listOf(
        Group("overdue", "过期没做", Palette.Danger, open.filter { it.localDate?.isBefore(today) == true }),
        Group("today", "今天", Category.Meal.color, open.filter { it.localDate == today }),
        Group("tomorrow", "明天", Category.Water.color, open.filter { it.localDate == today.plusDays(1) }),
        Group("week", "这周", Category.Gut.color, open.filter { d -> d.localDate?.let { it.isAfter(today.plusDays(1)) && !it.isAfter(endOfWeek) } == true }),
        Group("later", "以后", Category.Sleep.color, open.filter { d -> d.localDate?.isAfter(maxOf(endOfWeek, today.plusDays(1))) == true }),
        Group("anytime", "随时", Palette.Muted, open.filter { it.localDate == null }),
    ).filter { it.items.isNotEmpty() }

    fun addTodo(text: String) {
        val r = WhenParser.parse(text, today)
        scope.launch {
            container.plan.saveEntry(
                Entry(
                    kind = Entry.TODO, date = r.date?.toString().orEmpty(), minute = r.minute, title = r.title.take(60),
                    remind = if (r.minute != null) settings.defaultRemind else Remind.OFF,
                ),
            )
            Reminders.rescheduleAll(context.applicationContext)
        }
        tab = 0
    }
    fun addNote(text: String) {
        scope.launch {
            container.plan.saveEntry(Entry(kind = Entry.NOTE, date = today.toString(), title = text.lineSequence().first().take(40), body = text, tag = "随手记"))
        }
        tab = 1
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 40.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, top = 6.dp).appear(0)) {
                Column(Modifier.weight(1f)) {
                    Text("笔记", style = Type.Title)
                    Text("待办和日记都在这里", style = Type.Small)
                }
                SettingsButton(container, openSettings)
            }
        }
        item(key = "input") { QuickInput(Modifier.appear(1), onTodo = ::addTodo, onNote = ::addNote) }
        item(key = "tabs") {
            Segmented(
                listOf("待办 ${open.size}", "日记"), tab, { tab = it },
                modifier = Modifier.appear(2), height = 38.dp,
            )
        }
        if (tab == 0) {
            if (groups.isEmpty()) item(key = "empty") { EmptyTodos(Modifier.appear(3)) }
            groups.forEach { g ->
                item(key = "h_${g.key}") {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, top = 6.dp).animateItem()) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(g.tint))
                        Spacer(Modifier.width(8.dp))
                        Text(g.title, style = Type.Label.copy(fontSize = 15.sp, color = if (g.key == "overdue") Palette.Danger else Palette.Ink))
                        Spacer(Modifier.width(6.dp))
                        Text("${g.items.size}", style = Type.Small)
                        if (g.key == "anytime") Text("  没有期限，想到就做", style = Type.Tiny)
                    }
                }
                items(g.items, key = { it.id }) { e ->
                    TodoRow(
                        e, today, overdue = g.key == "overdue",
                        onToggle = { scope.launch { container.plan.setDone(e.id, !e.done) } },
                        onOpen = { onEdit(e) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            if (done.isNotEmpty()) {
                item(key = "doneHeader") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 8.dp).animateItem(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).pressable { showDone = !showDone }) {
                            val turn by animateFloatAsState(if (showDone) 90f else 0f, label = "chev")
                            Box(Modifier.graphicsLayer { rotationZ = turn }) { SvgIcon(IconPaths.CHEVRON, Palette.Muted, size = 14.dp) }
                            Spacer(Modifier.width(6.dp))
                            Text("做完的 ${done.size}", style = Type.Small.copy(fontWeight = FontWeight.Medium))
                        }
                        // Clearing cannot be undone, so it takes a second tap to confirm.
                        var confirmClear by remember { mutableStateOf(false) }
                        LaunchedEffect(confirmClear) { if (confirmClear) { kotlinx.coroutines.delay(3000); confirmClear = false } }
                        AnimatedVisibility(showDone) {
                            Text(
                                if (confirmClear) "再点一下清空" else "清空", style = Type.Small.copy(color = Palette.Danger, fontWeight = if (confirmClear) FontWeight.SemiBold else FontWeight.Normal),
                                modifier = Modifier
                                    .pressable {
                                        if (confirmClear) { confirmClear = false; scope.launch { container.plan.clearDoneTodos() } } else confirmClear = true
                                    }
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (confirmClear) Palette.Danger.copy(alpha = 0.1f) else Color.Transparent)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
                if (showDone) items(done.take(50), key = { "d${it.id}" }) { e ->
                    TodoRow(e, today, overdue = false, onToggle = { scope.launch { container.plan.setDone(e.id, false) } }, onOpen = { onEdit(e) }, modifier = Modifier.animateItem())
                }
            }
        } else {
            val notes = days.filter { it.kind == Entry.NOTE }
            val byDay = notes.groupBy { it.date }
            val dates = (byDay.keys + today.toString()).distinct().sortedDescending()
            dates.forEachIndexed { i, d ->
                val date = LocalDate.parse(d)
                val list = byDay[d].orEmpty()
                item(key = "day_$d") {
                    DayPage(
                        date, today,
                        diary = list.firstOrNull { it.tag == Entry.DIARY },
                        notes = list.filter { it.tag != Entry.DIARY }.sortedByDescending { it.createdAt },
                        onOpen = onEdit,
                        onWrite = { onAdd(Entry.NOTE, date) },
                        onTuntun = { onTuntun("diary") },
                        modifier = Modifier.appear(3 + i.coerceAtMost(4)).animateItem(),
                    )
                }
            }
        }
    }
}

/** The box on top: type once, then keep it as a note or turn it into a to-do. */
@Composable
private fun QuickInput(modifier: Modifier, onTodo: (String) -> Unit, onNote: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val parsed = remember(text) { if (text.isBlank()) null else WhenParser.parse(text) }
    Card(modifier.animateContentSize()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            InputBox(
                text, { text = it }, "随手记点什么，或者写「明天下午三点复查」",
                singleLine = false, minHeight = 46.dp, maxLength = 1000,
                leading = { SvgIcon(IconPaths.NOTE, Palette.Muted, size = 18.dp) },
            )
            AnimatedVisibility(text.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("记一笔", Palette.Field, Palette.Ink, Modifier.weight(1f)) { onNote(text.trim()); text = "" }
                    val whenText = parsed?.let { p ->
                        listOfNotNull(p.date?.let { dayLabel(it) }, p.minute?.let { "%d:%02d".format(it / 60, it % 60) }).joinToString(" ")
                    }.orEmpty()
                    Pill(if (whenText.isEmpty()) "加待办" else "加待办 · $whenText", Category.Meal.color, Color.White, Modifier.weight(1.4f)) {
                        onTodo(text.trim()); text = ""
                    }
                }
            }
        }
    }
}

@Composable
private fun Pill(label: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.height(40.dp).pressable(pressedScale = 0.95f, onClick = onClick).clip(RoundedCornerShape(20.dp)).background(bg),
    ) { Text(label, color = fg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

private fun dayLabel(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (d) {
    today -> "今天"
    today.plusDays(1) -> "明天"
    today.plusDays(2) -> "后天"
    today.minusDays(1) -> "昨天"
    else -> "${d.monthValue}月${d.dayOfMonth}日"
}

/** One day of the diary: the day's page, then its quick notes. */
@Composable
private fun DayPage(
    date: LocalDate,
    today: LocalDate,
    diary: Entry?,
    notes: List<Entry>,
    onOpen: (Entry) -> Unit,
    onWrite: () -> Unit,
    onTuntun: () -> Unit,
    modifier: Modifier,
) {
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${date.dayOfMonth}", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
                Spacer(Modifier.width(6.dp))
                Text("${date.monthValue}月 · 周${date.weekChar()}", style = Type.Small, modifier = Modifier.padding(bottom = 4.dp))
                Spacer(Modifier.weight(1f))
                if (date == today || date == today.minusDays(1)) Text(dayLabel(date, today), style = Type.Tiny, modifier = Modifier.padding(bottom = 5.dp))
            }
            if (diary != null) {
                Column(
                    Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { onOpen(diary) }
                        .clip(RoundedCornerShape(14.dp)).background(Category.Sleep.tint).padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SvgIcon(IconPaths.BOOK, Category.Sleep.color, size = 15.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("今日日记", fontSize = 12.sp, color = Category.Sleep.ink, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(diary.body.ifEmpty { diary.title }, style = Type.Body.copy(fontSize = 15.sp), maxLines = 8)
                }
            } else if (date == today) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.weight(1.3f).height(42.dp).pressable(pressedScale = 0.95f, onClick = onTuntun)
                            .clip(RoundedCornerShape(21.dp)).background(Category.Sleep.tint),
                    ) {
                        com.familyhealth.app.ui.components.TuntunAvatar(26.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("让豚豚写今天的日记", fontSize = 13.sp, color = Category.Sleep.ink, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.weight(0.7f).height(42.dp).pressable(pressedScale = 0.95f, onClick = onWrite)
                            .clip(RoundedCornerShape(21.dp)).background(Palette.Field),
                    ) { Text("自己写", fontSize = 13.sp, color = Palette.Ink, fontWeight = FontWeight.SemiBold) }
                }
            }
            notes.forEach { n ->
                val cat = Entry.tagCategory(n.tag)
                Row(
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { onOpen(n) }.padding(vertical = 2.dp),
                ) {
                    Text(n.createdAt.clock(), style = Type.Tiny, modifier = Modifier.width(42.dp).padding(top = 2.dp))
                    Box(Modifier.padding(top = 6.dp).size(7.dp).clip(CircleShape).background(cat.color))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n.body.ifEmpty { n.title }, style = Type.Body.copy(fontSize = 15.sp), maxLines = 4)
                        if (n.tag.isNotEmpty() && n.tag != "随手记") Text(n.tag, fontSize = 11.sp, color = cat.ink)
                    }
                }
            }
            if (notes.isEmpty() && diary == null && date != today) Text("这天没有记录", style = Type.Tiny)
            if (notes.isEmpty() && date == today) Text("在上面的框里随手记一句，就会出现在这里", style = Type.Tiny)
        }
    }
}

@Composable
private fun EmptyTodos(modifier: Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth().padding(vertical = 30.dp)) {
        Tuntun(Pose.Reminder, 130.dp)
        Spacer(Modifier.height(6.dp))
        Text("清清爽爽，没有待办", style = Type.Section)
        Spacer(Modifier.height(4.dp))
        Text("在上面写一句，或者告诉豚豚，到点我来提醒你", style = Type.Small)
    }
}
