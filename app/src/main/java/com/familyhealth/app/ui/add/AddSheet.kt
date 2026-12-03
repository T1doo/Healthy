package com.familyhealth.app.ui.add

import android.app.DatePickerDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Remind
import com.familyhealth.app.ui.components.Chip
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.SectionLabel
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.ValueRow
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import java.time.LocalDate
import java.time.LocalTime

/** What the "+" sheet should open with. */
data class AddRequest(val date: LocalDate, val kind: String? = null, val entry: Entry? = null)

private const val NEW_HABIT = "habit"

private data class Kind(val id: String, val label: String, val sub: String, val icon: String, val cat: Category)

private val kinds = listOf(
    Kind(Entry.NOTE, "记一笔", "随手记下感受", IconPaths.NOTE, Category.Gut),
    Kind(Entry.TODO, "待办", "做完就勾掉", IconPaths.TODO, Category.Meal),
    Kind(Entry.EVENT, "日程", "几点要做，到点响铃", IconPaths.CALENDAR, Category.Water),
    Kind(NEW_HABIT, "打卡项目", "每天坚持的好习惯", IconPaths.STAR, Category.Med),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(
    request: AddRequest,
    onDismiss: () -> Unit,
    onSave: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
    onNewHabit: () -> Unit,
    onAssistant: () -> Unit = {},
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var kind by remember { mutableStateOf(request.entry?.kind ?: request.kind) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        AnimatedContent(
            kind,
            transitionSpec = {
                if (initialState == null) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
                else (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
            },
            label = "addKind",
        ) { k ->
            if (k == null) {
                Chooser(request.date, onAssistant) { picked -> if (picked == NEW_HABIT) onNewHabit() else kind = picked }
            } else {
                EntryEditor(
                    kind = k, date = request.date, editing = request.entry,
                    onBack = if (request.entry == null && request.kind == null) ({ kind = null }) else null,
                    onSave = onSave, onDelete = onDelete,
                )
            }
        }
    }
}

@Composable
private fun Chooser(date: LocalDate, onAssistant: () -> Unit, onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding()) {
        Text("添加", style = Type.Title.copy(fontSize = 20.sp))
        Text(dateLabel(date), style = Type.Small)
        Spacer(Modifier.height(14.dp))
        // The quickest way in: just tell 豚豚.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .appear(0)
                .pressable(pressedScale = 0.97f, onClick = onAssistant)
                .clip(RoundedCornerShape(18.dp))
                .background(com.familyhealth.app.ui.components.TuntunMint)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            com.familyhealth.app.ui.components.TuntunAvatar(36.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("问问豚豚", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF2F5A2A))
                Text("不知道怎么安排？跟我说说就好", fontSize = 12.sp, color = Color(0xFF2F5A2A).copy(alpha = 0.7f))
            }
            SvgIcon(IconPaths.CHEVRON, Color(0xFF2F5A2A).copy(alpha = 0.6f), size = 16.dp)
        }
        Spacer(Modifier.height(10.dp))
        kinds.chunked(2).forEachIndexed { r, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                row.forEachIndexed { c, k ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .appear(r * 2 + c + 1)
                            .pressable(pressedScale = 0.95f) { onPick(k.id) }
                            .clip(RoundedCornerShape(16.dp))
                            .background(k.cat.tint)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(k.cat.color),
                        ) { SvgIcon(k.icon, Color.White, size = 17.dp, stroke = 2.2f) }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(k.label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = k.cat.ink)
                            Text(
                                k.sub, fontSize = 11.sp, lineHeight = 14.sp, color = k.cat.ink.copy(alpha = 0.72f),
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

fun dateLabel(d: LocalDate): String {
    val today = LocalDate.now()
    val rel = when (d) {
        today -> " · 今天"
        today.plusDays(1) -> " · 明天"
        today.minusDays(1) -> " · 昨天"
        else -> ""
    }
    return "${d.monthValue}月${d.dayOfMonth}日 周${"一二三四五六日"[d.dayOfWeek.value - 1]}$rel"
}

private fun hm(minute: Int) = "%d:%02d".format(minute / 60, minute % 60)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryEditor(
    kind: String,
    date: LocalDate,
    editing: Entry?,
    onBack: (() -> Unit)?,
    onSave: (Entry) -> Unit,
    onDelete: (Entry) -> Unit,
) {
    val context = LocalContext.current
    val k = kinds.first { it.id == kind }
    val base = editing ?: Entry(
        kind = kind,
        date = date.toString(),
        minute = if (kind == Entry.EVENT) (LocalTime.now().hour + 1).coerceAtMost(23) * 60 else null,
        title = "",
        tag = if (kind == Entry.NOTE) "随手记" else "",
        remind = if (kind == Entry.EVENT) Remind.NOTIFY else Remind.OFF,
    )
    var title by remember { mutableStateOf(if (kind == Entry.NOTE) base.body.ifEmpty { base.title } else base.title) }
    var body by remember { mutableStateOf(if (kind == Entry.NOTE) "" else base.body) }
    var day by remember { mutableStateOf(base.date) }
    var minute by remember { mutableStateOf(base.minute) }
    var tag by remember { mutableStateOf(base.tag) }
    var important by remember { mutableStateOf(base.important) }
    var remind by remember { mutableIntStateOf(base.remind) }
    var lead by remember { mutableIntStateOf(base.lead) }
    var shared by remember { mutableStateOf(base.shared) }

    fun pickDate() {
        val d = if (day.isEmpty()) LocalDate.now() else LocalDate.parse(day)
        DatePickerDialog(context, { _, y, m, dd -> day = LocalDate.of(y, m + 1, dd).toString() }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }
    val clock = com.familyhealth.app.ui.components.rememberClockPicker(com.familyhealth.app.data.Category.Meal.color)
    fun pickTime() {
        val m = minute ?: ((LocalTime.now().hour + 1) % 24 * 60)
        clock(LocalTime.of(m / 60, m % 60), "几点") { t -> minute = t.hour * 60 + t.minute }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 16.dp)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(36.dp).pressable(onClick = onBack).clip(RoundedCornerShape(18.dp)).background(Palette.Field),
                ) { SvgIcon(IconPaths.BACK, Palette.Ink, size = 18.dp, stroke = 2.2f) }
                Spacer(Modifier.width(10.dp))
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(k.cat.color),
            ) { SvgIcon(k.icon, Color.White, size = 18.dp, stroke = 2.2f) }
            Spacer(Modifier.width(10.dp))
            Text(if (editing == null) k.label else "编辑${k.label}", style = Type.Title.copy(fontSize = 21.sp), modifier = Modifier.weight(1f))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .pressable { important = !important }
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (important) Color(0xFFFFE8EA) else Palette.Field),
            ) { SvgIcon(IconPaths.FLAG, if (important) Palette.Danger else Palette.Faint, size = 17.dp) }
        }

        when (kind) {
            Entry.NOTE -> {
                InputBox(title, { title = it }, "今天吃了什么、睡得怎么样、身体感觉如何…", singleLine = false, minHeight = 120.dp, cursor = k.cat.color, maxLength = 1000)
                SectionLabel("分类")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Entry.noteTags.forEach { (t, c) -> Chip(t, tag == t, c.color) { tag = t } }
                }
                ValueRow("日期", dateLabel(LocalDate.parse(day)), IconPaths.CALENDAR, ::pickDate)
            }
            Entry.TODO -> {
                InputBox(title, { title = it }, "要做什么？", cursor = k.cat.color, fontSize = 17)
                SectionLabel("什么时候")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = LocalDate.now()
                    Chip("今天", day == today.toString(), k.cat.color) { day = today.toString() }
                    Chip("明天", day == today.plusDays(1).toString(), k.cat.color) { day = today.plusDays(1).toString() }
                    val other = day.isNotEmpty() && day != today.toString() && day != today.plusDays(1).toString()
                    Chip(if (other) dateLabel(LocalDate.parse(day)).substringBefore(" ·") else "选日期", other, k.cat.color, IconPaths.CALENDAR) { pickDate() }
                    Chip("不定日期", day.isEmpty(), k.cat.color) { day = ""; minute = null; remind = Remind.OFF }
                }
                if (day.isNotEmpty()) {
                    ValueRow("时间", minute?.let(::hm) ?: "不设", IconPaths.CLOCK, ::pickTime)
                }
                AnimatedVisibility(minute != null && day.isNotEmpty(), enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    RemindPicker(remind, { remind = it })
                }
                SectionLabel("谁能看到")
                Segmented(listOf("仅自己", "家人可见"), if (shared) 1 else 0, { shared = it == 1 }, Modifier.fillMaxWidth(), height = 38.dp)
                AnimatedVisibility(shared, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Text("会出现在群空间里，家人能看到并互相提醒监督", style = Type.Tiny)
                }
            }
            Entry.EVENT -> {
                InputBox(title, { title = it }, "什么安排？比如：复查、家庭聚餐", cursor = k.cat.color, fontSize = 17)
                InputBox(body, { body = it }, "地点或备注（可不填）", cursor = k.cat.color)
                ValueRow("日期", dateLabel(LocalDate.parse(day.ifEmpty { date.toString() })), IconPaths.CALENDAR, ::pickDate)
                ValueRow("时间", minute?.let(::hm) ?: "全天", IconPaths.CLOCK, ::pickTime)
                if (minute != null) {
                    RemindPicker(remind, { remind = it })
                    AnimatedVisibility(remind != Remind.OFF, enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0 to "准时", 10 to "提前 10 分钟", 30 to "提前半小时", 60 to "提前 1 小时", 1440 to "提前 1 天").forEach { (m, label) ->
                                Chip(label, lead == m, k.cat.color) { lead = m }
                            }
                        }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 4.dp)) {
            if (editing != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(50.dp)
                        .pressable { onDelete(editing) }
                        .clip(RoundedCornerShape(25.dp))
                        .background(Color(0xFFFFE8EA)),
                ) { SvgIcon(IconPaths.TRASH, Palette.Danger, size = 20.dp) }
            }
            PrimaryButton("保存", Modifier.weight(1f), enabled = title.isNotBlank(), color = k.cat.color) {
                val t = title.trim()
                onSave(
                    base.copy(
                        date = if (kind == Entry.TODO) day else day.ifEmpty { date.toString() },
                        minute = if (kind == Entry.TODO && day.isEmpty()) null else minute,
                        title = if (kind == Entry.NOTE) t.lineSequence().first().take(40) else t,
                        body = if (kind == Entry.NOTE) t else body.trim(),
                        tag = tag,
                        important = important,
                        remind = if (minute == null) Remind.OFF else remind,
                        lead = if (kind == Entry.EVENT) lead else 0,
                        shared = kind == Entry.TODO && shared,
                    ),
                )
            }
        }
    }
}

@Composable
private fun RemindPicker(remind: Int, onChange: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("提醒方式")
        Segmented(listOf("不提醒", "通知", "响铃"), remind, onChange, Modifier.fillMaxWidth(), height = 38.dp)
    }
}
