package com.familyhealth.app.ui.habits

import android.app.Activity
import android.app.TimePickerDialog
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.Days
import com.familyhealth.app.data.Detail
import com.familyhealth.app.data.Habit
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Remind
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.Chip
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.SectionLabel
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.Stepper
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.ValueRow
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.hm
import com.familyhealth.app.ui.scheduleText
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalTime

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HabitEditorScreen(container: AppContainer, habitId: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = habitId == "new"
    var loaded by remember { mutableStateOf<Habit?>(null) }
    LaunchedEffect(habitId) {
        loaded = if (isNew) Habit(
            id = "c" + System.currentTimeMillis().toString(36),
            name = "", icon = "star", color = Category.Med.name, times = "09:00",
        ) else container.plan.habit(habitId)
    }
    val start = loaded ?: run {
        Box(Modifier.fillMaxSize().background(Palette.Bg))
        return
    }

    var h by remember(start.id) { mutableStateOf(start) }
    val cat = h.category

    // Ring sound preview and picker.
    var playing by remember { mutableStateOf<Ringtone?>(null) }
    DisposableEffect(Unit) { onDispose { playing?.stop() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = if (Build.VERSION.SDK_INT >= 33) {
                r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION") r.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            h = h.copy(ringtone = uri?.toString())
        }
    }
    val ringName = remember(h.ringtone) {
        runCatching {
            if (h.ringtone == null) "默认闹铃"
            else RingtoneManager.getRingtone(context, Uri.parse(h.ringtone)).getTitle(context)
        }.getOrDefault("默认闹铃")
    }

    fun addTime() {
        val last = h.timeList.lastOrNull() ?: LocalTime.of(8, 0)
        val suggest = last.plusHours(3)
        TimePickerDialog(context, { _, hh, mm ->
            val t = LocalTime.of(hh, mm)
            h = h.copy(times = (h.timeList + t).distinct().sorted().joinToString(",") { it.toString() })
        }, suggest.hour, suggest.minute, true).show()
    }
    fun editTime(old: LocalTime) {
        TimePickerDialog(context, { _, hh, mm ->
            val t = LocalTime.of(hh, mm)
            h = h.copy(times = (h.timeList - old + t).distinct().sorted().joinToString(",") { it.toString() })
        }, old.hour, old.minute, true).show()
    }

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar(if (isNew) "新建打卡" else "编辑打卡", onBack)
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp),
        ) {
            // Live preview of how the item will look on 今天.
            Card(Modifier.appear(0)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                    val bounce by animateFloatAsState(1f, spring(dampingRatio = 0.4f), label = "b")
                    Box(Modifier.graphicsLayer { scaleX = bounce; scaleY = bounce }) {
                        IconTile(h.iconPath, cat.color, cat.tint, size = 48.dp, iconSize = 24.dp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.name.ifBlank { "给它起个名字" }, style = Type.Label.copy(fontSize = 18.sp, color = if (h.name.isBlank()) Palette.Faint else Palette.Ink))
                        Text(scheduleText(h), style = Type.Small)
                    }
                }
            }

            Section("名称", 1) {
                InputBox(h.name, { h = h.copy(name = it) }, "比如：散步、吃钙片、背单词", cursor = cat.color, maxLength = 16)
            }

            Section("图标和颜色", 2) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconPaths.choices.forEach { (key, path) ->
                        val on = h.icon == key
                        val bg by animateColorAsState(if (on) cat.color else Palette.Field, label = "icon")
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(40.dp).pressable(pressedScale = 0.85f) { h = h.copy(icon = key) }
                                .clip(RoundedCornerShape(12.dp)).background(bg),
                        ) { SvgIcon(path, if (on) Color.White else Palette.Muted, size = 20.dp) }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Category.entries.forEach { c ->
                        val on = h.color == c.name
                        val ring by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = 0.5f), label = "color")
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f).height(30.dp).pressable(pressedScale = 0.8f) { h = h.copy(color = c.name) },
                        ) {
                            Box(Modifier.size(28.dp).graphicsLayer { scaleX = ring; scaleY = ring }.border(2.dp, c.color, CircleShape))
                            Box(Modifier.size(20.dp).clip(CircleShape).background(c.color))
                        }
                    }
                }
            }

            Section("重复", 3) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("每天", h.days == Days.EVERY, cat.color) { h = h.copy(days = Days.EVERY) }
                    Chip("工作日", h.days == Days.WORKDAYS, cat.color) { h = h.copy(days = Days.WORKDAYS) }
                    Chip("周末", h.days == Days.WEEKEND, cat.color) { h = h.copy(days = Days.WEEKEND) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    DayOfWeek.entries.forEach { d ->
                        val on = Days.has(h.days, d)
                        val bg by animateColorAsState(if (on) cat.color else Palette.Field, label = "day")
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.weight(1f).height(38.dp)
                                .pressable(pressedScale = 0.85f) { h = h.copy(days = Days.toggle(h.days, d)) }
                                .clip(CircleShape).background(bg),
                        ) {
                            Text("一二三四五六日"[d.value - 1].toString(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (on) Color.White else Palette.Muted)
                        }
                    }
                }
            }

            Section("每天几次", 4) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (h.target == 1) "完成一次就算打卡" else "要完成 ${h.target} 次", style = Type.Body.copy(fontSize = 15.sp), modifier = Modifier.weight(1f))
                    Stepper(h.target, { h = h.copy(target = it) }, min = 1, max = 12, color = cat.color, suffix = "次")
                }
            }

            Section("提醒", 5) {
                Segmented(listOf("不提醒", "通知", "响铃"), h.remind, { h = h.copy(remind = it) }, Modifier.fillMaxWidth(), height = 38.dp)
                AnimatedVisibility(h.remind != Remind.OFF, enter = expandVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                        SectionLabel("提醒时间")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            h.timeList.forEach { t ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(cat.tint)
                                        .pressable { editTime(t) }.padding(start = 14.dp, end = 6.dp),
                                ) {
                                    Text(t.hm(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = cat.ink)
                                    Spacer(Modifier.width(4.dp))
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.size(24.dp).pressable(pressedScale = 0.8f) {
                                            h = h.copy(times = (h.timeList - t).joinToString(",") { it.toString() })
                                        },
                                    ) { SvgIcon(IconPaths.CLOSE, cat.ink, size = 12.dp, stroke = 2.4f) }
                                }
                            }
                            Chip("添加时间", false, cat.color, IconPaths.PLUS) { addTime() }
                        }
                        if (h.timeList.isEmpty()) Text("加一个时间，到点才会提醒", style = Type.Tiny)
                        AnimatedVisibility(h.remind == Remind.RING, enter = fadeIn() + scaleIn(initialScale = 0.95f), exit = fadeOut() + scaleOut(targetScale = 0.95f)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("响铃会像闹钟一样亮屏响起，直到你点完成、稍后或关闭", style = Type.Tiny)
                                ValueRow("铃声", ringName, IconPaths.BELL) {
                                    picker.launch(
                                        Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM or RingtoneManager.TYPE_RINGTONE)
                                            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "选择铃声")
                                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, h.ringtone?.let(Uri::parse)),
                                    )
                                }
                                Chip(if (playing != null) "停止试听" else "试听", playing != null, cat.color, IconPaths.ALARM) {
                                    val p = playing
                                    if (p != null) { p.stop(); playing = null } else {
                                        val uri = h.ringtone?.let(Uri::parse) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                                        playing = runCatching { RingtoneManager.getRingtone(context, uri).also { it.play() } }.getOrNull()
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Section("打卡时问一句", 6) {
                InputBox(h.prompt, { h = h.copy(prompt = it) }, "比如：昨晚睡得怎么样？今天感觉如何？", cursor = cat.color, maxLength = 30)
                Text("打卡时会出现这个问题，回答会记在日历里", style = Type.Tiny)
            }

            if (!h.builtIn || h.detail == Detail.NONE || h.detail == Detail.MOOD || h.detail == Detail.MEAL) {
                Section("记录方式", 7) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(Detail.NONE to "打卡 + 一句话", Detail.MOOD to "心情滑块", Detail.MEAL to "饮食记录").forEach { (d, label) ->
                            Chip(label, h.detail == d, cat.color) { h = h.copy(detail = d) }
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (!isNew && !h.builtIn) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(50.dp).pressable {
                            scope.launch { container.plan.deleteHabit(h.id); onBack() }
                        }.clip(RoundedCornerShape(25.dp)).background(Color(0xFFFFE8EA)),
                    ) { SvgIcon(IconPaths.TRASH, Palette.Danger, size = 20.dp) }
                }
                PrimaryButton("保存", Modifier.weight(1f), enabled = h.name.isNotBlank() && h.days != 0, color = cat.color) {
                    scope.launch {
                        container.plan.saveHabit(h.copy(name = h.name.trim(), prompt = h.prompt.trim()))
                        Reminders.rescheduleAll(context.applicationContext)
                        onBack()
                    }
                }
            }
        }
    }
}

@Composable
private fun Section(title: String, index: Int, content: @Composable () -> Unit) {
    Card(Modifier.appear(index)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
            Text(title, style = Type.Label.copy(fontSize = 15.sp))
            content()
        }
    }
}
