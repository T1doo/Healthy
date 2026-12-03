package com.familyhealth.app.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Remind
import com.familyhealth.app.ui.components.Chip
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.hm
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import java.time.LocalTime

/** Choices for "every N minutes". */
val intervalChoices = listOf(30, 60, 90, 120, 180)

fun intervalLabel(min: Int): String = when {
    min % 60 == 0 -> "${min / 60} 小时"
    min > 60 -> "${min / 60}.${(min % 60) * 10 / 60} 小时"
    else -> "$min 分钟"
}

fun minuteText(m: Int) = "%d:%02d".format(m / 60, m % 60)

/** One line describing an item's reminder, like "7:30 · 12:00 · 响铃" or "8:00–21:00 每 2 小时". */
fun reminderSummary(h: Habit): String {
    if (h.remind == Remind.OFF) return "不提醒"
    val mode = if (h.remind == Remind.RING) " · 响铃" else ""
    if (h.usesInterval) {
        val stop = if (h.isWater) " · 喝够就停" else ""
        return "${minuteText(h.fromMin)}–${minuteText(h.toMin)} 每 ${intervalLabel(h.every)}$stop$mode"
    }
    val times = h.timeList
    return if (times.isEmpty()) "还没设时间" else times.joinToString(" · ") { "${it.hour}:%02d".format(it.minute) } + mode
}

private val switchColors
    @Composable get() = SwitchDefaults.colors(
        checkedTrackColor = Palette.SwitchOn, checkedThumbColor = Color.White, checkedBorderColor = Palette.SwitchOn,
        uncheckedTrackColor = Palette.Track, uncheckedThumbColor = Color.White, uncheckedBorderColor = Palette.Off,
    )

@Composable
fun GreenSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(checked = checked, onCheckedChange = onChange, colors = switchColors)
}

/**
 * The whole reminder of one item on one card: a switch, then "at set times" or "every N",
 * then notification or ring. Used in the reminder page, on 今天 and in the item editor.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderPanel(h: Habit, defaultRemind: Int, onChange: (Habit) -> Unit, showSwitch: Boolean = true) {
    val cat = h.category
    val clock = com.familyhealth.app.ui.components.rememberClockPicker(cat.color)
    fun pickTime(start: LocalTime, done: (LocalTime) -> Unit) = clock(start, "${h.name} · 提醒时间", done)
    fun setTimes(list: List<LocalTime>) = onChange(h.copy(times = list.distinct().sorted().joinToString(",") { it.toString() }))

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        fun toggle(on: Boolean) = when {
            !on -> onChange(h.copy(remind = Remind.OFF))
            // No time yet: nothing is preset, the person picks one first.
            !h.usesInterval && h.timeList.isEmpty() -> pickTime(LocalTime.now().plusHours(1).withMinute(0)) { t ->
                onChange(h.copy(remind = defaultRemind, times = t.toString()))
            }
            else -> onChange(h.copy(remind = defaultRemind))
        }
        // The whole row flips the switch, an easier target than the switch alone.
        if (showSwitch) Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.pressable(pressedScale = 0.99f) { toggle(h.remind == Remind.OFF) },
        ) {
            Column(Modifier.weight(1f)) {
                Text("提醒", style = Type.Label)
                Text(reminderSummary(h), style = Type.Tiny)
            }
            GreenSwitch(h.remind != Remind.OFF) { on -> toggle(on) }
        }
        AnimatedVisibility(
            h.remind != Remind.OFF || !showSwitch,
            enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Segmented(
                    listOf("定点提醒", "隔一段时间"), if (h.usesInterval) 1 else 0,
                    { i -> onChange(if (i == 1) h.copy(every = if (h.every > 0) h.every else 90) else h.copy(every = 0)) },
                    height = 36.dp,
                )
                AnimatedContent(
                    h.usesInterval,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "remindKind",
                ) { interval ->
                    if (!interval) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            h.timeList.forEach { t ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(cat.tint)
                                        .pressable { pickTime(t) { n -> setTimes(h.timeList - t + n) } }
                                        .padding(start = 14.dp, end = 6.dp),
                                ) {
                                    Text(t.hm(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = cat.ink)
                                    Spacer(Modifier.width(4.dp))
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.size(24.dp).pressable(pressedScale = 0.8f) { setTimes(h.timeList - t) },
                                    ) { SvgIcon(IconPaths.CLOSE, cat.ink, size = 12.dp, stroke = 2.4f) }
                                }
                            }
                            if (h.timeList.isEmpty()) Text("还没有提醒时间，点「加个时间」选一个", style = Type.Tiny, modifier = Modifier.padding(top = 9.dp))
                            Chip(if (h.timeList.isEmpty()) "加个时间" else "再加一个", h.timeList.isEmpty(), cat.color, IconPaths.PLUS) {
                                val last = h.timeList.lastOrNull()
                                pickTime(last?.plusHours(3) ?: LocalTime.of(9, 0)) { n -> setTimes(h.timeList + n) }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                intervalChoices.forEach { m ->
                                    Chip("每 " + intervalLabel(m), h.every == m, cat.color) { onChange(h.copy(every = m)) }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("从", style = Type.Small)
                                TimeBox(minuteText(h.fromMin), cat.tint, cat.ink) {
                                    pickTime(LocalTime.of(h.fromMin / 60, h.fromMin % 60)) { t ->
                                        val m = t.hour * 60 + t.minute
                                        onChange(h.copy(fromMin = m, toMin = maxOf(h.toMin, m)))
                                    }
                                }
                                Text("到", style = Type.Small)
                                TimeBox(minuteText(h.toMin), cat.tint, cat.ink) {
                                    pickTime(LocalTime.of(h.toMin / 60, h.toMin % 60)) { t ->
                                        val m = t.hour * 60 + t.minute
                                        onChange(h.copy(toMin = m, fromMin = minOf(h.fromMin, m)))
                                    }
                                }
                            }
                            Text(
                                if (h.isWater) "一天大约提醒 ${h.reminderTimes.size} 次，喝够当天目标就不再提醒"
                                else "一天大约提醒 ${h.reminderTimes.size} 次，打完卡就不再提醒",
                                style = Type.Tiny,
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("方式", style = Type.Small, modifier = Modifier.width(44.dp))
                    Segmented(
                        listOf("通知", "响铃"), if (h.remind == Remind.RING) 1 else 0,
                        { onChange(h.copy(remind = if (it == 1) Remind.RING else Remind.NOTIFY)) },
                        modifier = Modifier.weight(1f), height = 34.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimeBox(text: String, bg: Color, ink: Color, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.height(36.dp).pressable(onClick = onClick).clip(RoundedCornerShape(18.dp)).background(bg).padding(horizontal = 16.dp),
    ) { Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink) }
}

/** A bottom sheet with an item's [ReminderPanel] and a save button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderSheet(habit: Habit, defaultRemind: Int, onDismiss: () -> Unit, onSave: (Habit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var h by remember(habit.id) { mutableStateOf(habit) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(h.iconPath, h.category.color, h.category.tint, size = 40.dp, iconSize = 20.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(h.name, style = Type.Section)
                    Text("提醒设置", style = Type.Tiny)
                }
            }
            ReminderPanel(h, defaultRemind, { h = it })
            PrimaryButton("保存", Modifier.fillMaxWidth(), color = h.category.color) { onSave(h) }
        }
    }
}
