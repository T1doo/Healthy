package com.familyhealth.app.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Entry
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Remind
import com.familyhealth.app.data.Settings
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Every reminder in one place: the master switch, how they alert, quiet hours, then each item. */
@Composable
fun RemindersScreen(container: AppContainer, onBack: () -> Unit, onOpenPermissions: () -> Unit) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val habits by container.plan.allHabits.collectAsStateWithLifecycle(emptyList())
    val today = remember { LocalDate.now() }
    val entries by remember(today) { container.plan.entries(today, today.plusDays(60)) }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Habit?>(null) }
    val clock = com.familyhealth.app.ui.components.rememberClockPicker()

    fun replan() = container.scope.launch { Reminders.rescheduleAll(context.applicationContext) }
    fun saveHabit(h: Habit) = scope.launch { container.plan.saveHabit(h); Reminders.rescheduleAll(context.applicationContext) }

    val items = habits.filter { it.enabled }
    val timed = entries.filter { !it.done && it.time != null && it.kind != Entry.NOTE }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("提醒", onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "master") {
                Card(Modifier.appear(0)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                        IconTile(IconPaths.BELL, Category.Meal.color, Category.Meal.tint, size = 40.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("接收提醒", style = Type.Label.copy(fontSize = 16.sp))
                            Text(if (settings.remindersOn) "到点会提醒你" else "所有提醒已暂停，打开就恢复", style = Type.Tiny)
                        }
                        GreenSwitch(settings.remindersOn) { on ->
                            scope.launch { container.settings.setRemindersOn(on); Reminders.rescheduleAll(context.applicationContext) }
                        }
                    }
                }
            }
            item(key = "general") {
                Card(Modifier.appear(1).alpha(if (settings.remindersOn) 1f else 0.5f)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("默认方式", style = Type.Label)
                                Text("新打开的提醒用这个", style = Type.Tiny)
                            }
                            Segmented(
                                listOf("通知", "响铃"), if (settings.defaultRemind == Remind.RING) 1 else 0,
                                { scope.launch { container.settings.setDefaultRemind(if (it == 1) Remind.RING else Remind.NOTIFY) } },
                                modifier = Modifier.width(150.dp), height = 34.dp,
                            )
                        }
                        HorizontalDivider(color = Palette.Hairline)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("免打扰", style = Type.Label)
                                Text(
                                    if (settings.quietOn) "${minuteText(settings.quietFrom)} – ${minuteText(settings.quietTo)} 不发通知，响铃的照常响"
                                    else "晚上不想被打扰可以打开",
                                    style = Type.Tiny,
                                )
                            }
                            GreenSwitch(settings.quietOn) { on ->
                                scope.launch { container.settings.setQuiet(on, settings.quietFrom, settings.quietTo); replan() }
                            }
                        }
                        AnimatedVisibility(settings.quietOn, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("从", style = Type.Small)
                                QuietTime(settings.quietFrom, "免打扰从几点开始") { m -> scope.launch { container.settings.setQuiet(true, m, settings.quietTo); replan() } }
                                Text("到第二天", style = Type.Small)
                                QuietTime(settings.quietTo, "免打扰到几点结束") { m -> scope.launch { container.settings.setQuiet(true, settings.quietFrom, m); replan() } }
                            }
                        }
                    }
                }
            }

            item(key = "itemsLabel") { Label("打卡", 2) }
            item(key = "items") {
                Card(Modifier.appear(2).alpha(if (settings.remindersOn) 1f else 0.5f)) {
                    if (items.isEmpty()) Text("还没有打卡项目", style = Type.Small, modifier = Modifier.padding(16.dp))
                    items.forEachIndexed { i, h ->
                        if (i > 0) HorizontalDivider(color = Palette.Hairline, modifier = Modifier.padding(start = 64.dp))
                        HabitRow(
                            h,
                            onOpen = { editing = h },
                            onToggle = { on ->
                                when {
                                    !on -> saveHabit(h.copy(remind = Remind.OFF))
                                    // Nothing is preset: turning on an item without a time asks for one.
                                    !h.usesInterval && h.timeList.isEmpty() ->
                                        clock(java.time.LocalTime.now().plusHours(1).withMinute(0), "${h.name} · 提醒时间") { t ->
                                            saveHabit(h.copy(remind = settings.defaultRemind, times = t.toString()))
                                        }
                                    else -> saveHabit(h.copy(remind = settings.defaultRemind))
                                }
                            },
                        )
                    }
                }
            }

            if (timed.isNotEmpty()) {
                item(key = "todoLabel") { Label("待办和日程", 3) }
                item(key = "todos") {
                    Card(Modifier.appear(3).alpha(if (settings.remindersOn) 1f else 0.5f)) {
                        timed.take(30).forEachIndexed { i, e ->
                            if (i > 0) HorizontalDivider(color = Palette.Hairline, modifier = Modifier.padding(start = 16.dp))
                            EntryRow(e, today, settings.defaultRemind) { updated ->
                                scope.launch { container.plan.saveEntry(updated); Reminders.rescheduleAll(context.applicationContext) }
                            }
                        }
                    }
                }
            }

            item(key = "perm") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().appear(4).padding(top = 4.dp)
                        .pressable(pressedScale = 0.98f, onClick = onOpenPermissions)
                        .clip(RoundedCornerShape(16.dp)).background(Palette.Card).padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    SvgIcon(SHIELD, Palette.Muted, size = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("提醒不准时？看看权限和测试", style = Type.Small.copy(color = Palette.Ink), modifier = Modifier.weight(1f))
                    SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 16.dp)
                }
            }
        }
    }

    editing?.let { h ->
        ReminderSheet(h, settings.defaultRemind, onDismiss = { editing = null }) { updated ->
            saveHabit(updated)
            editing = null
        }
    }
}

@Composable
private fun Label(text: String, index: Int) {
    Text(text, style = Type.Small, modifier = Modifier.padding(start = 6.dp, top = 6.dp).appear(index))
}

@Composable
private fun QuietTime(minute: Int, title: String = "免打扰时间", onPick: (Int) -> Unit) {
    val clock = com.familyhealth.app.ui.components.rememberClockPicker(Category.Sleep.color)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.height(34.dp)
            .pressable {
                clock(java.time.LocalTime.of(minute / 60, minute % 60), title) { t -> onPick(t.hour * 60 + t.minute) }
            }
            .clip(RoundedCornerShape(17.dp)).background(Category.Sleep.tint).padding(horizontal = 14.dp),
    ) { Text(minuteText(minute), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Category.Sleep.ink) }
}

@Composable
private fun HabitRow(h: Habit, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    val on = h.remind != Remind.OFF
    val sub by animateColorAsState(if (on) h.category.ink else Palette.Faint, label = "sub")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onOpen).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
    ) {
        IconTile(h.iconPath, h.category.color, h.category.tint, size = 36.dp, iconSize = 18.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(h.name, style = Type.Label.copy(fontSize = 15.sp))
            Text(reminderSummary(h), fontSize = 12.sp, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        GreenSwitch(on, onToggle)
    }
}

@Composable
private fun EntryRow(e: Entry, today: LocalDate, defaultRemind: Int, onChange: (Entry) -> Unit) {
    val on = e.remind != Remind.OFF
    val day = when (e.localDate) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        else -> e.localDate?.let { "${it.monthValue}月${it.dayOfMonth}日" }.orEmpty()
    }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(e.title, style = Type.Label.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val clock = e.time?.let { minuteText(it.hour * 60 + it.minute) }.orEmpty()
                val extra = when {
                    !on -> ""
                    e.remind == Remind.RING -> " · " + leadLabel(e.lead) + " · 响铃"
                    else -> " · " + leadLabel(e.lead)
                }
                Text("$day $clock$extra", style = Type.Tiny)
            }
            GreenSwitch(on) { v -> onChange(e.copy(remind = if (v) defaultRemind else Remind.OFF)) }
        }
        AnimatedVisibility(on) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                listOf(0, 10, 30, 60).forEach { m ->
                    val sel = e.lead == m
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.height(28.dp).pressable { onChange(e.copy(lead = m)) }
                            .clip(RoundedCornerShape(14.dp)).background(if (sel) Palette.Ink else Palette.Field).padding(horizontal = 10.dp),
                    ) { Text(leadLabel(m), fontSize = 12.sp, color = if (sel) androidx.compose.ui.graphics.Color.White else Palette.Muted) }
                }
            }
        }
    }
}

fun leadLabel(m: Int) = when (m) {
    0 -> "准时"
    60 -> "提前 1 小时"
    else -> "提前 $m 分钟"
}

const val SHIELD = "M12 3l7 3v6c0 4.5 -3 7.5 -7 9c-4 -1.5 -7 -4.5 -7 -9V6z"
