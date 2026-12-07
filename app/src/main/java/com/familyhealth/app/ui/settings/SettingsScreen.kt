package com.familyhealth.app.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.familyhealth.app.AppContainer
import com.familyhealth.app.cloud.CloudException
import com.familyhealth.app.cloud.FamilyState
import com.familyhealth.app.cloud.Photos
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.FontSize
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.data.Remind
import com.familyhealth.app.data.Settings
import com.familyhealth.app.reminder.Permissions
import com.familyhealth.app.reminder.PhoneBrand
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.components.AvatarPicture
import com.familyhealth.app.ui.components.Avatars
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.InputBox
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.Segmented
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.TopBar
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type
import kotlinx.coroutines.launch
import java.io.File

/** One square entry in the settings grid. */
private data class Tile(val label: String, val icon: String, val cat: Category?, val badge: Boolean = false, val onClick: () -> Unit)

/**
 * Settings, opened from the avatar at the top right of every tab: a profile card,
 * then three groups of small square entries, four to a row.
 */
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onLogin: () -> Unit,
) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val session by container.cloud.session.collectAsStateWithLifecycle()
    val family by container.cloud.family.collectAsStateWithLifecycle()
    val familyName = (family as? FamilyState.In)?.family?.name
    val context = LocalContext.current
    var showMemory by remember { mutableStateOf(false) }
    var showAvatar by remember { mutableStateOf(false) }
    val resume = rememberResumeTick()
    val permsMissing = remember(resume) { !Permissions.notifications(context) || !Reminders.canScheduleExact(context) }

    if (showMemory) com.familyhealth.app.ui.assistant.MemorySheet(container) { showMemory = false }
    if (showAvatar) AvatarSheet(container) { showAvatar = false }

    val groups = listOf(
        "打卡与提醒" to listOf(
            Tile("打卡项目", IconPaths.STAR, Category.Med) { onOpen("habits") },
            Tile("提醒", IconPaths.BELL, Category.Meal) { onOpen("settings/reminders") },
            Tile("喝水", IconPaths.DROP, Category.Water) { onOpen("water") },
            Tile("统计", IconPaths.CHART, Category.Gut) { onOpen("stats") },
        ),
        "豚豚" to listOf(
            Tile("和豚豚聊", IconPaths.SPARK, Category.Fruit) { onOpen("assistant") },
            Tile("小结和关心", IconPaths.SUN, Category.Sun) { onOpen("settings/tuntun") },
            Tile("豚豚记忆", IconPaths.HEART, Category.Mood) { showMemory = true },
            Tile("使用指南", IconPaths.BOOK, Category.Sleep) { onOpen("guide") },
        ),
        "通用" to listOf(
            Tile("字体大小", FONT_ICON, null) { onOpen("settings/display") },
            Tile("权限检查", SHIELD, null, badge = permsMissing) { onOpen("settings/permissions") },
            Tile("账号", IconPaths.ME, null) { if (session == null) onLogin() else onOpen("settings/account") },
            Tile("关于", INFO_ICON, null) { onOpen("settings/about") },
        ),
    )

    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar("设置", onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "profile") {
                Card(Modifier.appear(0)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                            .pressable(pressedScale = 0.98f) { if (session == null) onLogin() else onOpen("settings/account") }
                            .padding(16.dp),
                    ) {
                        Box(Modifier.pressable(pressedScale = 0.9f) { showAvatar = true }) {
                            MyAvatar(container, 58.dp)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(Palette.Ink)
                                    .border(2.dp, Color.White, CircleShape),
                            ) { SvgIcon(IconPaths.CAMERA, Color.White, size = 11.dp, stroke = 2.2f) }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(settings.name.ifEmpty { "给自己起个称呼" }, style = Type.Label.copy(fontSize = 18.sp))
                            Text(
                                when {
                                    session == null -> "还没登录 · 点这里登录或注册"
                                    familyName != null -> "${maskPhone(session?.phone.orEmpty())} · $familyName"
                                    else -> "${maskPhone(session?.phone.orEmpty())} · 还没加入家庭"
                                },
                                style = Type.Small,
                            )
                        }
                        SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 18.dp)
                    }
                }
            }
            groups.forEachIndexed { gi, (title, tiles) ->
                item(key = "g$gi") {
                    Column(Modifier.appear(gi + 1)) {
                        Text(title, style = Type.Small, modifier = Modifier.padding(start = 6.dp, top = 6.dp, bottom = 8.dp))
                        Card {
                            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 6.dp)) {
                                tiles.forEach { t -> GridTile(t, Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            item(key = "foot") {
                Text(
                    if (session == null) "豚豚 · 记录保存在这台手机上" else "豚豚 · 记录同步在云端，换手机登录就能找回",
                    style = Type.Tiny.copy(color = Palette.Faint),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp).appear(5),
                )
            }
        }
    }
}

@Composable
private fun GridTile(t: Tile, modifier: Modifier) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.pressable(pressedScale = 0.88f, onClick = t.onClick).padding(vertical = 4.dp),
    ) {
        Box {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(t.cat?.tint ?: Palette.Field),
            ) { SvgIcon(t.icon, t.cat?.color ?: Palette.Ink, size = 22.dp) }
            if (t.badge) Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(CircleShape).background(Palette.Danger).border(2.dp, Color.White, CircleShape))
        }
        Spacer(Modifier.height(7.dp))
        Text(t.label, fontSize = 12.sp, color = Palette.Ink, maxLines = 1)
    }
}

/** The signed-in person's avatar, or a 豚豚 seat-warmer before they pick one. */
@Composable
fun MyAvatar(container: AppContainer, size: Dp) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val session by container.cloud.session.collectAsStateWithLifecycle()
    val byUser by Avatars.byUser.collectAsStateWithLifecycle()
    val spec = settings.avatar.ifEmpty { session?.userId?.let { byUser[it] }.orEmpty() }
    AvatarPicture(spec, size) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(Palette.StreakTint),
        ) {
            Text(settings.name.take(1).ifBlank { "我" }, color = Palette.StreakInk, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.4f).sp)
        }
    }
}

/**
 * The little avatar at the top right of every tab. Tapping it opens settings; it gives a
 * small wobble when the page appears so people notice it is tappable.
 */
@Composable
fun SettingsButton(container: AppContainer, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val wobble = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        wobble.snapTo(-8f)
        wobble.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = 300f))
    }
    Box(modifier.graphicsLayer { rotationZ = wobble.value }.pressable(pressedScale = 0.88f, onClick = onClick)) {
        MyAvatar(container, 40.dp)
    }
}

/** Pick a 豚豚 avatar or upload a photo. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AvatarSheet(container: AppContainer, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    var busy by remember { mutableStateOf(false) }

    fun apply(spec: String) {
        scope.launch {
            container.settings.setAvatar(spec)
            val uid = container.cloud.session.value?.userId
            if (uid != null) {
                Avatars.put(uid, spec)
                runCatching { container.cloud.updateAvatar(spec) }
            }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            try {
                val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Photos.avatar(context, uri) }
                val local = File(context.filesDir, "avatar-${System.currentTimeMillis()}.jpg").apply { writeBytes(bytes) }
                val spec = if (container.cloud.session.value != null) {
                    try { container.cloud.uploadAvatar(bytes) } catch (e: CloudException) {
                        Toast.makeText(context, "头像先存在手机上，联网后再换一次就能同步给家人", Toast.LENGTH_LONG).show()
                        "file:${local.absolutePath}"
                    }
                } else "file:${local.absolutePath}"
                apply(spec)
                onDismiss()
            } catch (e: Exception) {
                Toast.makeText(context, "读不了这张照片", Toast.LENGTH_SHORT).show()
            }
            busy = false
        }
    }

    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Color.White, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding()) {
            Text("换个头像", style = Type.Title.copy(fontSize = 20.sp))
            Text("选一只豚豚，或者用自己的照片", style = Type.Small)
            Spacer(Modifier.height(16.dp))
            val rows = Avatars.presets.chunked(4)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                rows.forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { p ->
                            val spec = "pose:${p.id}"
                            val on = settings.avatar == spec
                            val ring by animateColorAsState(if (on) Palette.Ink else Color.Transparent, label = "ring")
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.weight(1f).aspectRatio(1f)
                                    .pressable(pressedScale = 0.86f) { apply(spec); onDismiss() }
                                    .border(2.5.dp, ring, RoundedCornerShape(22.dp)).padding(4.dp),
                            ) { AvatarPicture(spec, 64.dp) {} }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(if (busy) "正在处理…" else "从相册选一张照片", Modifier.fillMaxWidth(), enabled = !busy) {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            if (settings.avatar.isNotEmpty()) {
                Text(
                    "用回名字头像",
                    style = Type.Small, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp).pressable { apply(""); onDismiss() },
                )
            }
        }
    }
}

/** Counts up whenever the screen comes back, so permission states are read again. */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    return tick
}

/** The second-level settings pages: account, display, 豚豚, permissions, about. */
@Composable
fun SettingsPage(container: AppContainer, page: String, onBack: () -> Unit) {
    val title = when (page) {
        "account" -> "账号与家庭"; "tuntun" -> "小结和关心"; "permissions" -> "权限检查"; "about" -> "关于豚豚"; else -> "字体大小"
    }
    Column(Modifier.fillMaxSize().background(Palette.Bg)) {
        TopBar(title, onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = page) {
                when (page) {
                    "account" -> AccountPage(container, onBack)
                    "tuntun" -> TuntunPage(container)
                    "permissions" -> PermissionsPage(container)
                    "about" -> AboutPage()
                    else -> DisplayPage(container)
                }
            }
        }
    }
}

@Composable
private fun AccountPage(container: AppContainer, onBack: () -> Unit) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val session by container.cloud.session.collectAsStateWithLifecycle()
    val family by container.cloud.family.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var name by rememberSaveable(settings.name) { mutableStateOf(settings.name) }
    var showAvatar by remember { mutableStateOf(false) }
    var confirmSignOut by remember { mutableStateOf(false) }
    if (showAvatar) AvatarSheet(container) { showAvatar = false }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(Modifier.appear(0)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                Box(Modifier.pressable(pressedScale = 0.9f) { showAvatar = true }) { MyAvatar(container, 84.dp) }
                Text("点头像可以更换", style = Type.Tiny, modifier = Modifier.padding(top = 8.dp))
            }
        }
        Card(Modifier.appear(1)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("称呼", style = Type.Label)
                InputBox(name, { name = it }, "比如：妈妈", maxLength = 12)
                AnimatedVisibility(name.trim() != settings.name && name.isNotBlank()) {
                    PrimaryButton("保存称呼", Modifier.fillMaxWidth()) {
                        scope.launch {
                            container.settings.setName(name)
                            if (session != null) runCatching { container.cloud.updateName(name) }
                            Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                HorizontalDivider(color = Palette.Hairline)
                InfoRow("手机号", maskPhone(session?.phone.orEmpty()))
                InfoRow("家庭", (family as? FamilyState.In)?.family?.name ?: "还没加入")
            }
        }
        if (session != null) Text(
            "退出登录",
            color = Palette.Danger, fontSize = 15.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().appear(2).pressable(pressedScale = 0.97f) { confirmSignOut = true }
                .clip(RoundedCornerShape(18.dp)).background(Color.White).padding(vertical = 15.dp),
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
                        if (container.personalSync.signOutAndWipe()) { container.cloud.signOut(); onBack() }
                        else Toast.makeText(context, "网络不太好，记录还没传完，联网后再退出吧", Toast.LENGTH_LONG).show()
                    }
                }) { Text("退出", color = Palette.Danger, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("取消", color = Palette.Muted) } },
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Type.Body.copy(fontSize = 15.sp), modifier = Modifier.weight(1f))
        Text(value, style = Type.Small)
    }
}

@Composable
private fun DisplayPage(container: AppContainer) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val scope = rememberCoroutineScope()
    Card(Modifier.appear(0)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("给长辈用可以调大一点", style = Type.Small)
            Segmented(
                FontSize.entries.map { it.label },
                FontSize.entries.indexOf(settings.fontSize),
                { scope.launch { container.settings.setFontSize(FontSize.entries[it]) } },
                height = 38.dp,
            )
            Text(
                "早饭要吃好，记得多喝水。",
                style = Type.Body,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Field).padding(14.dp).animateContentSize(),
            )
        }
    }
}

@Composable
private fun TuntunPage(container: AppContainer) {
    val context = LocalContext.current
    val session by container.cloud.session.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.appear(0)) {
        com.familyhealth.app.ui.assistant.BriefingSettings { c ->
            com.familyhealth.app.reminder.Briefing.save(context.applicationContext, c)
            container.scope.launch { Reminders.rescheduleAll(context.applicationContext) }
        }
        Text(
            if (session == null) "登录后由豚豚根据你的记录来写；没登录时是简短的本机小结。"
            else "豚豚会根据你的打卡、饮食、心情和记忆来写，也会出现在和豚豚的聊天里。",
            style = Type.Tiny, modifier = Modifier.padding(horizontal = 6.dp),
        )
    }
}

/** Only what reminders really need: notifications, exact time and, for ring mode, full screen. */
@Composable
private fun PermissionsPage(container: AppContainer) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val habits by container.plan.allHabits.collectAsStateWithLifecycle(emptyList())
    val settings by container.settings.settings.collectAsStateWithLifecycle(Settings())
    val notif = remember(tick) { Permissions.notifications(context) }
    val exact = remember(tick) { Reminders.canScheduleExact(context) }
    val full = remember(tick) { Reminders.canFullScreen(context) }
    val usesRing = settings.defaultRemind == Remind.RING || habits.any { it.enabled && it.remind == Remind.RING }
    val brand = remember { PhoneBrand.current() }
    var tips by remember { mutableStateOf(false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(Modifier.appear(0)) {
            Column(Modifier.padding(vertical = 6.dp)) {
                PermRow("允许通知", "提醒和家人消息都靠它", notif) {
                    if (android.os.Build.VERSION.SDK_INT >= 33 && !notif) notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    else Permissions.openNotificationSettings(context)
                }
                if (android.os.Build.VERSION.SDK_INT >= 31) PermRow("准时提醒", "到点准时响，不会晚", exact) { Permissions.openExactAlarm(context) }
                if (android.os.Build.VERSION.SDK_INT >= 34 && usesRing) PermRow("全屏响铃", "响铃时在锁屏上亮屏", full) { Permissions.openFullScreen(context) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.appear(1)) {
            PrimaryButton("测试通知", Modifier.weight(1f)) {
                Reminders.scheduleTest(context)
                Toast.makeText(context, "5 秒后会收到一条测试提醒", Toast.LENGTH_SHORT).show()
            }
            PrimaryButton("测试响铃", Modifier.weight(1f), color = Category.Meal.color) {
                Reminders.scheduleTest(context, ring = true)
                val audio = context.getSystemService(android.media.AudioManager::class.java)
                val msg = if (audio.getStreamVolume(android.media.AudioManager.STREAM_ALARM) == 0)
                    "闹钟音量现在是 0，先把闹钟音量调大再试" else "5 秒后会响铃，可以先锁屏试试"
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
        Card(Modifier.appear(2)) {
            Column(Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) { tips = !tips }.padding(16.dp).animateContentSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("提醒不准时？", style = Type.Label, modifier = Modifier.weight(1f))
                    SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 16.dp, modifier = Modifier.graphicsLayer { rotationZ = if (tips) 90f else 0f })
                }
                if (tips) {
                    Spacer(Modifier.height(8.dp))
                    Text("一般不用设置。如果把豚豚从最近任务里划掉后提醒晚到，可以这样做（${brand.label}）：", style = Type.Small)
                    Spacer(Modifier.height(6.dp))
                    Text(brand.tip, style = Type.Body.copy(fontSize = 14.sp))
                }
            }
        }
    }
}

@Composable
private fun PermRow(title: String, sub: String, ok: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (ok) Palette.SwitchOn else Palette.Danger.copy(alpha = 0.1f), label = "perm")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(28.dp).clip(CircleShape).background(bg)) {
            if (ok) SvgIcon(IconPaths.CHECK, Color.White, size = 15.dp, stroke = 3f)
            else Text("!", color = Palette.Danger, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Label.copy(fontSize = 15.sp))
            Text(if (ok) "已开启 · $sub" else "点这里开启 · $sub", style = Type.Tiny.copy(color = if (ok) Palette.Muted else Palette.Danger))
        }
        if (!ok) SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 16.dp)
    }
}

@Composable
private fun AboutPage() {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    Card(Modifier.appear(0)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(24.dp)) {
            com.familyhealth.app.ui.components.Tuntun(com.familyhealth.app.ui.components.Pose.Love, 120.dp)
            Spacer(Modifier.height(10.dp))
            Text("豚豚", style = Type.Title)
            Text("版本 $version", style = Type.Small)
            Spacer(Modifier.height(12.dp))
            Text("一个陪家人好好吃饭、喝水、睡觉的小助手。\n为妈妈做的，也给每个想照顾好自己和家人的人。", style = Type.Small, textAlign = TextAlign.Center)
        }
    }
    Spacer(Modifier.height(12.dp))
    val update by com.familyhealth.app.update.AppUpdate.state.collectAsStateWithLifecycle()
    Card(Modifier.appear(1)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f) {
                when (update) {
                    is com.familyhealth.app.update.AppUpdate.State.Available,
                    is com.familyhealth.app.update.AppUpdate.State.Downloading,
                    is com.familyhealth.app.update.AppUpdate.State.Ready -> com.familyhealth.app.update.AppUpdate.showCard()
                    else -> com.familyhealth.app.update.AppUpdate.checkNow(context)
                }
            }.padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("检查更新", style = Type.Label.copy(fontSize = 15.sp))
                Text(
                    when (val u = update) {
                        is com.familyhealth.app.update.AppUpdate.State.Checking -> "正在问豚豚…"
                        is com.familyhealth.app.update.AppUpdate.State.UpToDate -> "已经是最新版啦"
                        is com.familyhealth.app.update.AppUpdate.State.Available -> "有新版本 v${u.release.name}，点这里更新"
                        is com.familyhealth.app.update.AppUpdate.State.Downloading -> "正在下载 ${(u.progress * 100).toInt()}%"
                        is com.familyhealth.app.update.AppUpdate.State.Ready -> "新版本已下载，点这里安装"
                        is com.familyhealth.app.update.AppUpdate.State.Failed -> u.message
                        else -> "当前 v$version"
                    },
                    style = Type.Tiny,
                )
            }
            val fresh = update is com.familyhealth.app.update.AppUpdate.State.Available || update is com.familyhealth.app.update.AppUpdate.State.Ready
            if (fresh) Box(Modifier.size(8.dp).clip(CircleShape).background(Palette.Danger))
            Spacer(Modifier.width(8.dp))
            SvgIcon(IconPaths.CHEVRON, Palette.Off, size = 16.dp)
        }
    }
}

fun maskPhone(p: String) = if (p.length == 11) p.take(3) + "****" + p.takeLast(4) else p.ifEmpty { "—" }

const val FONT_ICON = "M4 20l5 -14l5 14M6 15h6M15 20l3 -8l3 8M16 17h4"
const val INFO_ICON = "M12 21a9 9 0 1 0 0 -18a9 9 0 1 0 0 18zM12 11v5M12 8h.01"

/** Opens settings from anywhere; provided by the app's navigation. */
val LocalOpenSettings = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }
