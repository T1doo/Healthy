package com.familyhealth.app.ui.me

import android.Manifest
import android.app.TimePickerDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.rotate
import com.familyhealth.app.AppContainer
import com.familyhealth.app.data.FontSize
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Settings
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.hm
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch
import java.time.LocalTime

@Composable
fun MeScreen(container: AppContainer, contentPadding: PaddingValues) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var editingName by rememberSaveable { mutableStateOf(false) }
    var showTimes by rememberSaveable { mutableStateOf(false) }

    // Re-read permission state whenever the user comes back from system settings.
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) resumeTick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val notifOk = remember(resumeTick) { notificationsAllowed(context) }
    val exactOk = remember(resumeTick) { Reminders.canScheduleExact(context) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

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
            Text("我的", style = Type.Title, modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp).appear(0))
        }

        item(key = "profile") {
            Card(Modifier.appear(1)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { editingName = true }.padding(16.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(Palette.Ink),
                    ) {
                        Text(
                            settings.name.take(1).ifEmpty { "我" },
                            color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(settings.name.ifEmpty { "点这里填写称呼" }, style = Type.Label.copy(fontSize = 18.sp))
                        Text("本机记录 · 家庭群即将上线", style = Type.Small)
                    }
                    SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 18.dp)
                }
            }
        }

        item(key = "setup") {
            ReminderSetup(
                notifOk = notifOk,
                exactOk = exactOk,
                onNotif = {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else openAppSettings(context)
                },
                onExact = { openExactAlarmSettings(context) },
                onAutostart = { openAutostart(context) },
                onBattery = { openAppSettings(context) },
                onTest = {
                    Reminders.scheduleTest(context)
                    Toast.makeText(context, "5 秒后会收到一条测试提醒", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.appear(2),
            )
        }

        item(key = "habits") {
            Card(Modifier.appear(3)) {
                SectionHeader("每天打卡哪些", "关掉的项目不会提醒，也不显示在今天")
                Habits.groups.forEachIndexed { i, g ->
                    if (i > 0) HorizontalDivider(color = Palette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(start = 66.dp))
                    val on = g.id in settings.enabledGroups
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressable(pressedScale = 0.98f) { scope.launch { container.settings.setGroupEnabled(g.id, !on) } }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        IconTile(g.icon, g.category.color, g.category.tint, size = 36.dp, iconSize = 18.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.label, style = Type.Label.copy(fontSize = 15.sp))
                            Text(g.sub, style = Type.Tiny, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Switch(
                            checked = on,
                            onCheckedChange = { scope.launch { container.settings.setGroupEnabled(g.id, it) } },
                            colors = SwitchDefaults.colors(
                                checkedTrackColor = Palette.SwitchOn,
                                checkedThumbColor = Color.White,
                                checkedBorderColor = Palette.SwitchOn,
                                uncheckedTrackColor = Palette.Track,
                                uncheckedThumbColor = Color.White,
                                uncheckedBorderColor = Palette.Off,
                            ),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }

        item(key = "times") {
            Card(Modifier.appear(4).animateContentSize(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow))) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { showTimes = !showTimes }.padding(16.dp),
                ) {
                    IconTile(IconPaths.CLOCK, Palette.Ink, Palette.Track, size = 36.dp, iconSize = 18.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("提醒时间", style = Type.Label.copy(fontSize = 15.sp))
                        Text("点一项就能改时间", style = Type.Tiny)
                    }
                    val rot by androidx.compose.animation.core.animateFloatAsState(if (showTimes) 90f else 0f, label = "chev")
                    SvgIcon(IconPaths.CHEVRON, Palette.Faint, size = 18.dp, modifier = Modifier.rotate(rot))
                }
                AnimatedVisibility(showTimes, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    Column(Modifier.padding(bottom = 8.dp)) {
                        settings.activeItems.forEach { item ->
                            val t = settings.timeOf(item)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressable(pressedScale = 0.98f) {
                                        TimePickerDialog(context, { _, h, m ->
                                            scope.launch { container.settings.setTime(item.id, LocalTime.of(h, m)) }
                                        }, t.hour, t.minute, true).show()
                                    }
                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                            ) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(item.category.color))
                                Spacer(Modifier.width(12.dp))
                                Text(item.label, style = Type.Body.copy(fontSize = 15.sp), modifier = Modifier.weight(1f))
                                Text(
                                    t.hm(),
                                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Palette.Field).padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        if (settings.waterEnabled) {
                            Text(
                                "饮水：8:30 起每 1.5 小时提醒一次，喝够 ${settings.waterGoalMl} ml 就停",
                                style = Type.Tiny,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }

        item(key = "font") {
            Card(Modifier.appear(5)) {
                SectionHeader("字体大小", "给长辈用可以调大一点")
                Segmented(
                    FontSize.entries.map { it.label },
                    FontSize.entries.indexOf(settings.fontSize),
                    { scope.launch { container.settings.setFontSize(FontSize.entries[it]) } },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    height = 38.dp,
                )
                Text(
                    "早饭要吃好，记得多喝水。",
                    style = Type.Body,
                    modifier = Modifier
                        .padding(16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Palette.Field)
                        .padding(14.dp)
                        .animateContentSize(),
                )
            }
        }

        item(key = "about") {
            Text(
                "家庭健康打卡 · 记录都保存在这台手机上",
                style = Type.Tiny.copy(color = Palette.Faint),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).appear(6),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }

    if (editingName) {
        var text by remember { mutableStateOf(settings.name) }
        AlertDialog(
            onDismissRequest = { editingName = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(24.dp),
            title = { Text("怎么称呼你", style = Type.Section) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 12) text = it },
                    singleLine = true,
                    placeholder = { Text("比如：妈妈") },
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Palette.Ink,
                        unfocusedBorderColor = Palette.Off,
                        cursorColor = Palette.Ink,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { container.settings.setName(text) }
                    editingName = false
                }) { Text("保存", color = Palette.Ink, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { editingName = false }) { Text("取消", color = Palette.Muted) }
            },
        )
    }
}

@Composable
private fun SectionHeader(title: String, sub: String) {
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)) {
        Text(title, style = Type.Label)
        Text(sub, style = Type.Tiny)
    }
}

/** The Redmi checklist: MIUI kills background apps unless these are set. */
@Composable
private fun ReminderSetup(
    notifOk: Boolean,
    exactOk: Boolean,
    onNotif: () -> Unit,
    onExact: () -> Unit,
    onAutostart: () -> Unit,
    onBattery: () -> Unit,
    onTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier) {
        SectionHeader("让提醒准时响", "红米手机需要设置一下，不然锁屏后可能收不到提醒")
        SetupStep(1, "允许通知", if (notifOk) "已开启" else "点这里开启", done = notifOk, onClick = onNotif)
        if (Build.VERSION.SDK_INT >= 31) {
            SetupStep(2, "允许准时提醒", if (exactOk) "已开启" else "点这里，打开「闹钟和提醒」", done = exactOk, onClick = onExact)
        }
        SetupStep(3, "允许自启动", "在设置里打开「自启动」", done = null, onClick = onAutostart)
        SetupStep(4, "省电策略选「无限制」", "应用信息 → 省电策略 → 无限制", done = null, onClick = onBattery)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth()
                .height(46.dp)
                .pressable(pressedScale = 0.97f, onClick = onTest)
                .clip(RoundedCornerShape(23.dp))
                .background(Palette.Ink),
        ) {
            SvgIcon(IconPaths.BELL, Color.White, size = 17.dp)
            Spacer(Modifier.width(6.dp))
            Text("发一条测试提醒", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SetupStep(n: Int, title: String, sub: String, done: Boolean?, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        val ok = done == true
        val bg by androidx.compose.animation.animateColorAsState(if (ok) Palette.SwitchOn else Palette.Track, label = "step")
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(26.dp).clip(CircleShape).background(bg)) {
            if (ok) SvgIcon(IconPaths.CHECK, Color.White, size = 14.dp, stroke = 3f)
            else Text("$n", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Palette.Muted)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Label.copy(fontSize = 15.sp))
            Text(sub, style = Type.Tiny.copy(color = if (ok) Palette.SwitchOn else Palette.Muted))
        }
        if (!ok) SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 16.dp)
    }
}

private fun notificationsAllowed(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 33)
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    else androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()

private fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < 31) return
    runCatching {
        context.startActivity(
            Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
}

/** MIUI's autostart manager; falls back to the app's settings page on other phones. */
private fun openAutostart(context: Context) {
    val candidates = listOf(
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ComponentName("com.miui.securitycenter", "com.miui.powercenter.PowerSettings"),
    )
    for (c in candidates) {
        val ok = runCatching {
            context.startActivity(Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (ok) return
    }
    openAppSettings(context)
}
