package com.familyhealth.app.ui.todo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Remind
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.CheckCircle
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.hm
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch
import java.time.LocalDate

private val TodoColor = Category.Meal
private const val LOCK = "M6.5 10.5h11a1.5 1.5 0 0 1 1.5 1.5v7a1.5 1.5 0 0 1 -1.5 1.5h-11A1.5 1.5 0 0 1 5 19v-7a1.5 1.5 0 0 1 1.5 -1.5zM8.5 10.5V7.5a3.5 3.5 0 0 1 7 0v3"

private enum class Filter(val label: String) { All("全部"), Today("今天"), Important("重要"), Shared("家人可见") }

private data class Section(val key: String, val title: String, val tint: Color, val items: List<Entry>)

/** The 待办 tab: everything to do, grouped by when, with a quick-add box on top. */
@Composable
fun TodoScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onEdit: (Entry) -> Unit,
    onAdd: () -> Unit,
) {
    val todos by container.plan.todos.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var filter by rememberSaveable { mutableStateOf(Filter.All) }
    var showDone by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()

    val visible = todos.filter {
        when (filter) {
            Filter.All -> true
            Filter.Today -> it.localDate?.let { d -> d <= today } == true
            Filter.Important -> it.important
            Filter.Shared -> it.shared
        }
    }
    val open = visible.filter { !it.done }
    val done = visible.filter { it.done }
    val sections = listOf(
        Section("overdue", "已逾期", Palette.Danger, open.filter { it.localDate?.isBefore(today) == true }),
        Section("today", "今天", TodoColor.color, open.filter { it.localDate == today }),
        Section("tomorrow", "明天", Category.Water.color, open.filter { it.localDate == today.plusDays(1) }),
        Section("later", "以后", Category.Sleep.color, open.filter { it.localDate?.isAfter(today.plusDays(1)) == true }),
        Section("someday", "不定日期", Palette.Muted, open.filter { it.localDate == null }),
    ).filter { it.items.isNotEmpty() }

    val todayAll = todos.filter { it.localDate == today || (it.localDate?.isBefore(today) == true && !it.done) }
    val todayDone = todayAll.count { it.done }

    fun toggle(e: Entry) = scope.launch { container.plan.setDone(e.id, !e.done) }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "title") {
            Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(start = 4.dp, top = 6.dp).appear(0)) {
                Text("待办", style = Type.Title, modifier = Modifier.weight(1f))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(38.dp).pressable(pressedScale = 0.88f, onClick = onAdd).clip(CircleShape).background(Palette.Ink),
                ) { SvgIcon(IconPaths.PLUS, Color.White, size = 20.dp, stroke = 2.6f) }
            }
        }
        item(key = "hero") {
            Hero(todayDone, todayAll.size, open.count { it.localDate?.isBefore(today) == true }, Modifier.appear(1))
        }
        item(key = "quick") {
            QuickAdd(Modifier.appear(2)) { title ->
                scope.launch { container.plan.saveEntry(Entry(kind = Entry.TODO, date = today.toString(), title = title)) }
            }
        }
        item(key = "filters") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).appear(3),
            ) {
                Filter.entries.forEach { f ->
                    val on = f == filter
                    val bg by animateColorAsState(if (on) Palette.Ink else Color.White, label = "filter")
                    Text(
                        f.label, fontSize = 14.sp,
                        color = if (on) Color.White else Palette.Ink,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.pressable(pressedScale = 0.92f) { filter = f }
                            .clip(RoundedCornerShape(17.dp)).background(bg).padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
        if (sections.isEmpty() && done.isEmpty()) {
            item(key = "empty") { Empty(Modifier.appear(4)) }
        }
        sections.forEach { sec ->
            item(key = "h_${sec.key}") {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, top = 4.dp).animateItem()) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(sec.tint))
                    Spacer(Modifier.width(8.dp))
                    Text(sec.title, style = Type.Label.copy(fontSize = 15.sp))
                    Spacer(Modifier.width(6.dp))
                    Text("${sec.items.size}", style = Type.Small)
                }
            }
            items(sec.items, key = { it.id }) { e ->
                TodoRow(e, today, overdue = sec.key == "overdue", onToggle = { toggle(e) }, onOpen = { onEdit(e) }, modifier = Modifier.animateItem())
            }
        }
        if (done.isNotEmpty()) {
            item(key = "doneHeader") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 6.dp, top = 6.dp).animateItem(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).pressable { showDone = !showDone }) {
                        val turn by animateFloatAsState(if (showDone) 90f else 0f, label = "chev")
                        Box(Modifier.graphicsLayer { rotationZ = turn }) { SvgIcon(IconPaths.CHEVRON, Palette.Muted, size = 14.dp) }
                        Spacer(Modifier.width(6.dp))
                        Text("已完成 ${done.size}", style = Type.Small.copy(fontWeight = FontWeight.Medium))
                    }
                    AnimatedVisibility(showDone) {
                        Text(
                            "清空", style = Type.Small.copy(color = Palette.Danger),
                            modifier = Modifier.pressable { scope.launch { container.plan.clearDoneTodos() } }.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            if (showDone) {
                items(done.take(50), key = { "d${it.id}" }) { e ->
                    TodoRow(e, today, overdue = false, onToggle = { toggle(e) }, onOpen = { onEdit(e) }, modifier = Modifier.animateItem())
                }
            }
        }
    }
}

@Composable
private fun Hero(done: Int, total: Int, overdue: Int, modifier: Modifier) {
    val p by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, tween(800), label = "hero")
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(listOf(Color(0xFFFFB347), TodoColor.color, Color(0xFFFF6B3D))))
            .padding(18.dp),
    ) {
        // Soft circles in the corner for depth.
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(alpha = 0.10f), size.height * 0.9f, Offset(size.width * 0.95f, -size.height * 0.1f))
            drawCircle(Color.White.copy(alpha = 0.08f), size.height * 0.5f, Offset(size.width * 0.75f, size.height * 1.05f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("今天的待办", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("$done", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Text(" / $total 完成", color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
                Text(
                    when {
                        total == 0 -> "今天还没有待办，轻松的一天 ☕"
                        done == total -> "全部搞定，奖励自己一下吧 🎉"
                        overdue > 0 -> "有 $overdue 项已经逾期，先处理它们"
                        else -> "还差 ${total - done} 项，加油"
                    },
                    color = Color.White, fontSize = 13.sp,
                )
            }
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(70.dp)) {
                Canvas(Modifier.fillMaxSize()) {
                    val w = 7.dp.toPx()
                    drawCircle(Color.White.copy(alpha = 0.25f), size.minDimension / 2 - w / 2, style = Stroke(w))
                    drawArc(Color.White, -90f, 360f * p, false, Offset(w / 2, w / 2), androidx.compose.ui.geometry.Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
                }
                SvgIcon(IconPaths.TODO, Color.White, size = 26.dp, stroke = 2.2f)
            }
        }
    }
}

@Composable
private fun QuickAdd(modifier: Modifier, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    fun submit() {
        if (text.isBlank()) return
        onAdd(text.trim()); text = ""
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
    ) {
        SvgIcon(IconPaths.PLUS, TodoColor.color, size = 18.dp, stroke = 2.4f)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (text.isEmpty()) Text("快速添加今天的待办，回车保存", fontSize = 15.sp, color = Palette.Faint)
            BasicTextField(
                value = text, onValueChange = { if (it.length <= 100) text = it },
                singleLine = true,
                textStyle = TextStyle(fontSize = 15.sp, color = Palette.Ink),
                cursorBrush = SolidColor(TodoColor.color),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AnimatedVisibility(text.isNotBlank()) {
            Text(
                "添加", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.pressable(pressedScale = 0.9f) { submit() }.clip(RoundedCornerShape(14.dp)).background(TodoColor.color).padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
        if (text.isBlank()) Spacer(Modifier.height(36.dp))
    }
}

@Composable
fun TodoRow(e: Entry, today: LocalDate, overdue: Boolean, onToggle: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val fade by animateFloatAsState(if (e.done) 0.55f else 1f, spring(stiffness = Spring.StiffnessLow), label = "fade")
    Card(modifier.graphicsLayer { alpha = fade }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onOpen).padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        ) {
            CheckCircle(e.done, if (overdue) Palette.Danger else TodoColor.color, highlight = false, onClick = onToggle, label = e.title)
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    e.title,
                    style = Type.Body.copy(textDecoration = if (e.done) TextDecoration.LineThrough else null),
                    color = if (e.done) Palette.Muted else Palette.Ink,
                    maxLines = 2,
                )
                val parts = buildList {
                    e.localDate?.let { d ->
                        if (d != today) add(if (d == today.plusDays(1)) "明天" else if (d == today.minusDays(1)) "昨天" else "${d.monthValue}月${d.dayOfMonth}日")
                    }
                    e.time?.let { add(it.hm()) }
                    if (e.remind == Remind.RING) add("响铃") else if (e.remind == Remind.NOTIFY) add("提醒")
                    if (e.body.isNotBlank()) add(e.body.lineSequence().first().take(20))
                }
                if (parts.isNotEmpty() || e.shared) {
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (parts.isNotEmpty()) Text(parts.joinToString(" · "), style = Type.Tiny.copy(color = if (overdue) Palette.Danger else Palette.Muted))
                        if (e.shared) {
                            if (parts.isNotEmpty()) Spacer(Modifier.width(6.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Category.Water.tint).padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                SvgIcon(IconPaths.FAMILY, Category.Water.color, size = 11.dp)
                                Spacer(Modifier.width(2.dp))
                                Text("家人可见", fontSize = 10.sp, color = Category.Water.ink)
                            }
                        }
                    }
                }
            }
            if (e.important) SvgIcon(IconPaths.FLAG, Palette.Danger, size = 16.dp)
            else if (!e.shared) SvgIcon(LOCK, Palette.Off, size = 14.dp)
        }
    }
}

@Composable
private fun Empty(modifier: Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth().padding(vertical = 40.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(84.dp).clip(RoundedCornerShape(28.dp)).background(TodoColor.tint),
        ) { SvgIcon(IconPaths.TODO, TodoColor.color, size = 40.dp, stroke = 1.8f) }
        Spacer(Modifier.height(14.dp))
        Text("清清爽爽，没有待办", style = Type.Section)
        Spacer(Modifier.height(4.dp))
        Text("在上面输入框里写一句，或点右上角 ＋", style = Type.Small)
    }
}
