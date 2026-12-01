package com.familyhealth.app.ui.me

import android.Manifest
import android.app.TimePickerDialog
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
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.FontSize
import com.familyhealth.app.data.Habits
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Settings
import com.familyhealth.app.reminder.PhoneBrand
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.reminder.ignoresBatteryOptimizations
import com.familyhealth.app.reminder.openAppSettings
import com.familyhealth.app.reminder.requestIgnoreBatteryOptimizations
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
fun MeScreen(
    container: AppContainer,
    contentPadding: PaddingValues,
    onOpenHabits: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenAssistant: () -> Unit,
    onLogin: () -> Unit,
    onOpenGuide: () -> Unit = {},
    showTitle: Boolean = true,
) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var editingName by rememberSaveable { mutableStateOf(false) }
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    val session by container.cloud.session.collectAsStateWithLifecycle()
    val family by container.cloud.family.collectAsStateWithLifecycle()
    val familyName = (family as? com.familyhealth.app.cloud.FamilyState.In)?.family?.name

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
    val fullScreenOk = remember(resumeTick) { Reminders.canFullScreen(context) }
    val batteryOk = remember(resumeTick) { ignoresBatteryOptimizations(context) }
    val overlayOk = remember(resumeTick) { AndroidSettings.canDrawOverlays(context) }
    val brand = remember { PhoneBrand.current() }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { resumeTick++ }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (showTitle) item(key = "title") {
            Text("我的", style = Type.Title, modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp).appear(0))
        }

        item(key = "profile") {
            Card(Modifier.appear(1)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { editingName = true }.padding(16.dp),
                ) {
                    val uid = session?.userId
                    if (uid != null) {
                        com.familyhealth.app.ui.family.Avatar(settings.name.ifEmpty { "我" }, uid, 54.dp)
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(Palette.Ink),
                        ) {
                            Text(
                                settings.name.take(1).ifEmpty { "我" },
                                color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(settings.name.ifEmpty { "点这里填写称呼" }, style = Type.Label.copy(fontSize = 18.sp))
                        Text(
                            when {
                                session == null -> "还没登录 · 记录只保存在这台手机"
                                familyName != null -> "${maskPhone(session?.phone.orEmpty())} · $familyName"
                                else -> "${maskPhone(session?.phone.orEmpty())} · 还没加入家庭"
                            },
                            style = Type.Small,
                        )
                    }
                    SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 18.dp)
                }
                if (session == null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                            .fillMaxWidth()
                            .pressable(pressedScale = 0.97f, onClick = onLogin)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Category.Water.tint)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        SvgIcon(IconPaths.FAMILY, Category.Water.color, size = 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("登录 / 注册", style = Type.Label.copy(fontSize = 15.sp, color = Category.Water.ink))
                            Text("和家人一起打卡、聊天、互相鼓励", style = Type.Tiny.copy(color = Category.Water.ink))
                        }
                        SvgIcon(IconPaths.CHEVRON, Category.Water.color, size = 16.dp)
                    }
                }
            }
        }

        item(key = "nav") {
            Card(Modifier.appear(2)) {
                NavRow(IconPaths.STAR, Category.Med, "打卡项目", "新建、改时间、设置响铃", onOpenHabits)
                NavRow(IconPaths.CHART, Category.Water, "统计", "睡眠、饮水、心情的每周变化", onOpenStats)
                NavRow(IconPaths.SPARK, Category.Mood, "豚豚小助手", "看看最近的状态，给你一点建议", onOpenAssistant)
                NavRow(GUIDE_ICON, Category.Sun, "使用指南", "一封写给你的小信，带你认识每个功能", onOpenGuide)
            }
        }

        item(key = "setup") {
            ReminderSetup(
                brand = brand,
                notifOk = notifOk,
                exactOk = exactOk,
                fullScreenOk = fullScreenOk,
                batteryOk = batteryOk,
                overlayOk = overlayOk,
                onOverlay = { openOverlaySettings(context) },
                onNotif = {
                    if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else openAppSettings(context)
                },
                onExact = { openExactAlarmSettings(context) },
                onFullScreen = { openFullScreenSettings(context) },
                onTestRing = {
                    Reminders.scheduleTest(context, ring = true)
                    val audio = context.getSystemService(android.media.AudioManager::class.java)
                    val msg = if (audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM) == 0)
                        "闹钟音量现在是 0，先把闹钟音量调大再试" else "5 秒后会响铃，可以先锁屏试试"
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                },
                onAutostart = { brand.openAutostart(context) },
                onBattery = { if (batteryOk) openAppSettings(context) else requestIgnoreBatteryOptimizations(context) },
                onTest = {
                    Reminders.scheduleTest(context)
                    Toast.makeText(context, "5 秒后会收到一条测试提醒", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.appear(3),
            )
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

        if (session != null) {
            item(key = "signout") {
                Text(
                    "退出登录",
                    color = Palette.Danger, fontSize = 15.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .appear(6)
                        .pressable(pressedScale = 0.97f) { confirmSignOut = true }
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color.White)
                        .padding(vertical = 15.dp),
                )
            }
        }

        item(key = "about") {
            Text(
                if (session == null) "豚豚 · 记录都保存在这台手机上" else "豚豚 · 打卡记录保存在手机，分享给家人的部分保存在云端",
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
                    scope.launch {
                        container.settings.setName(text)
                        if (session != null && text.isNotBlank()) runCatching { container.cloud.updateName(text) }
                    }
                    editingName = false
                }) { Text("保存", color = Palette.Ink, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { editingName = false }) { Text("取消", color = Palette.Muted) }
            },
        )
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            containerColor = Color.White,
            shape = RoundedCornerShape(24.dp),
            title = { Text("退出登录？", style = Type.Section) },
            text = { Text("你的记录都已保存在云端。退出后这台手机上的记录会清空，重新登录就能全部找回。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmSignOut = false
                    scope.launch {
                        if (container.personalSync.signOutAndWipe()) container.cloud.signOut()
                        else android.widget.Toast.makeText(context, "网络不太好，记录还没传完，联网后再退出吧", android.widget.Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text("退出", color = Palette.Danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("取消", color = Palette.Muted) } },
        )
    }
}

private fun maskPhone(p: String) = if (p.length == 11) p.take(3) + "****" + p.takeLast(4) else p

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
    brand: PhoneBrand,
    notifOk: Boolean,
    exactOk: Boolean,
    fullScreenOk: Boolean,
    batteryOk: Boolean,
    overlayOk: Boolean,
    onOverlay: () -> Unit,
    onNotif: () -> Unit,
    onExact: () -> Unit,
    onFullScreen: () -> Unit,
    onTestRing: () -> Unit,
    onAutostart: () -> Unit,
    onBattery: () -> Unit,
    onTest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier) {
        SectionHeader("让提醒准时响", "${brand.label}需要设置一下，不然锁屏后可能收不到提醒")
        SetupStep(1, "允许通知", if (notifOk) "已开启" else "点这里开启", done = notifOk, onClick = onNotif)
        if (Build.VERSION.SDK_INT >= 31) {
            SetupStep(2, "允许准时提醒", if (exactOk) "已开启" else "点这里，打开「闹钟和提醒」", done = exactOk, onClick = onExact)
        }
        SetupStep(
            3, "不限制后台耗电",
            if (batteryOk) "已允许 · 也可以再看看：${brand.batteryHint}" else "点这里，选「允许」",
            done = batteryOk, onClick = onBattery,
        )
        SetupStep(4, brand.autostartTitle, brand.autostartHint, done = null, onClick = onAutostart)
        SetupStep(
            5, "允许弹出响铃页面",
            if (overlayOk) "已允许" else "点这里打开「悬浮窗 / 显示在其他应用上层」，${brand.popupHint}",
            done = overlayOk, onClick = onOverlay,
        )
        if (Build.VERSION.SDK_INT >= 34) {
            SetupStep(6, "允许全屏响铃", if (fullScreenOk) "已允许" else "响铃提醒要在锁屏时亮屏，点这里打开", done = fullScreenOk, onClick = onFullScreen)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .pressable(pressedScale = 0.97f, onClick = onTest)
                .clip(RoundedCornerShape(23.dp))
                .background(Palette.Ink),
        ) {
            SvgIcon(IconPaths.BELL, Color.White, size = 17.dp)
            Spacer(Modifier.width(6.dp))
            Text("测试通知", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .pressable(pressedScale = 0.97f, onClick = onTestRing)
                .clip(RoundedCornerShape(23.dp))
                .background(Palette.Field),
        ) {
            SvgIcon(IconPaths.ALARM, Palette.Ink, size = 17.dp)
            Spacer(Modifier.width(6.dp))
            Text("测试响铃", color = Palette.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        }
    }
}

@Composable
private fun NavRow(icon: String, cat: Category, title: String, sub: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        IconTile(icon, cat.color, cat.tint, size = 36.dp, iconSize = 18.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Label.copy(fontSize = 15.sp))
            Text(sub, style = Type.Tiny)
        }
        SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 16.dp)
    }
}

private fun openOverlaySettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
}

private fun openFullScreenSettings(context: Context) {
    if (Build.VERSION.SDK_INT < 34) return
    runCatching {
        context.startActivity(
            Intent(AndroidSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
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

private fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < 31) return
    runCatching {
        context.startActivity(
            Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
}



private const val GUIDE_ICON = "M4 7l8 5l8 -5M4 7h16v11h-16z"
