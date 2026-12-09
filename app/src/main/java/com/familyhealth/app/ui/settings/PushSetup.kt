package com.familyhealth.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.push.FamilyLink
import com.familyhealth.app.reminder.PhoneBrand
import com.familyhealth.app.reminder.Permissions
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.Tuntun
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type

/** What to tap on this phone brand, in the words its settings use. */
private data class BrandSteps(val notify: String, val battery: String, val autostart: String, val lock: String)

private fun stepsFor(brand: PhoneBrand) = when (brand) {
    PhoneBrand.Xiaomi -> BrandSteps("打开「悬浮通知」「锁屏通知」，息屏也会亮屏提示", "「省电策略」选「无限制」", "打开豚豚的「自启动」", "在最近任务里长按豚豚，点小锁锁住")
    PhoneBrand.Oppo -> BrandSteps("打开「横幅通知」和「锁屏通知」，息屏也会亮屏提示", "「耗电管理」里打开「允许完全后台行为」", "打开「允许自启动」", "在最近任务里点豚豚右上角的「⋮」，选「锁定」")
    PhoneBrand.Huawei -> BrandSteps("打开「横幅通知」和「锁屏通知」", "「电池」里把豚豚设为不受限制", "「应用启动管理」改成手动，三项都打开", "在最近任务里下拉豚豚锁住")
    PhoneBrand.Vivo -> BrandSteps("打开「悬浮通知」和「锁屏通知」", "「电池」里允许豚豚后台高耗电", "打开豚豚的「自启动」", "在最近任务里下拉豚豚锁住")
    else -> BrandSteps("允许通知弹出和锁屏显示", "电池优化里选「不优化」", "允许豚豚自动启动", "不要在最近任务里把豚豚划掉")
}

private fun prefs(c: android.content.Context) = c.getSharedPreferences("family-link", android.content.Context.MODE_PRIVATE)

/**
 * The few phone settings that keep family messages coming while the screen is off. Steps the
 * app can check show a real tick; the ones it can't read (自启动) tick once the user has been there.
 */
@Composable
fun PushSteps() {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val brand = remember { PhoneBrand.current() }
    val words = remember(brand) { stepsFor(brand) }
    // Xiaomi and OPPO switch off pop-up and lock-screen display for apps not from their store, so being allowed isn't enough.
    val notif = remember(tick) { Permissions.notifications(context) && prefs(context).getBoolean("notify_visited", false) }
    val battery = remember(tick) { FamilyLink.unrestricted(context) || prefs(context).getBoolean("battery_visited", false) }
    val autostart = remember(tick) { prefs(context).getBoolean("autostart_visited", false) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Column(Modifier.padding(vertical = 4.dp)) {
        StepRow(1, "通知要能弹出来", words.notify, notif) {
            if (!Permissions.notifications(context) && android.os.Build.VERSION.SDK_INT >= 33) {
                notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } else {
                prefs(context).edit().putBoolean("notify_visited", true).apply()
                openChatChannel(context)
            }
        }
        StepRow(2, "不限制豚豚省电", words.battery, battery) {
            prefs(context).edit().putBoolean("battery_visited", true).apply()
            FamilyLink.openBattery(context)
        }
        StepRow(3, "允许自启动", words.autostart, autostart) {
            prefs(context).edit().putBoolean("autostart_visited", true).apply()
            FamilyLink.openAutostart(context)
        }
        Text(
            "再${words.lock}，就和微信一样稳了。（${brand.label}）",
            style = Type.Tiny,
            modifier = Modifier.padding(start = 56.dp, end = 16.dp, top = 2.dp, bottom = 10.dp),
        )
    }
}

/** The settings of the 家庭群消息 channel itself, where pop-up and lock-screen switches live. */
private fun openChatChannel(c: android.content.Context) {
    val ok = android.os.Build.VERSION.SDK_INT >= 26 && runCatching {
        c.startActivity(
            android.content.Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, c.packageName)
                .putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, "family-chat")
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
    if (!ok) Permissions.openNotificationSettings(c)
}

@Composable
private fun StepRow(n: Int, title: String, how: String, ok: Boolean, onClick: () -> Unit) {
    val bg by animateColorAsState(if (ok) Palette.SwitchOn else Palette.Field, label = "step")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().pressable(pressedScale = 0.98f, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(28.dp).clip(CircleShape).background(bg)) {
            if (ok) SvgIcon(IconPaths.CHECK, Color.White, size = 15.dp, stroke = 3f)
            else Text("$n", color = Palette.Ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.Label.copy(fontSize = 15.sp))
            Text(how, style = Type.Tiny.copy(color = if (ok) Palette.Muted else Palette.Ink.copy(alpha = 0.75f)))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (ok) "已设置" else "去设置",
            style = Type.Tiny.copy(color = if (ok) Palette.Faint else Color.White, fontWeight = FontWeight.SemiBold),
            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(if (ok) Palette.Field else Palette.Ink)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** The 家人消息 card at the top of 权限检查: an on/off switch and the steps. */
@Composable
fun FamilyPushCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(FamilyLink.enabled(context)) }
    Card(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text("息屏也能收到家人消息", style = Type.Label)
                Text(
                    if (on) "通知栏会有一条安静的「豚豚在帮你接收家人消息」" else "关掉后，豚豚被系统清理时就收不到家人消息了",
                    style = Type.Tiny,
                )
            }
            GreenSwitch(on) { v -> on = v; FamilyLink.setEnabled(context, v) }
        }
        if (on) PushSteps()
    }
}

/** A one-time card above the family chat, until the user sets it up or says later. */
@Composable
fun PushIntroBanner(onSetup: () -> Unit, onLater: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, end = 14.dp, top = 10.dp, bottom = 10.dp)) {
            Tuntun(Pose.Reminder, 52.dp, still = true)
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text("息屏也能马上收到家人消息", style = Type.Label.copy(fontSize = 14.sp))
                Text("手机里设置一次，大约 1 分钟", style = Type.Tiny)
            }
            Text(
                "以后",
                style = Type.Tiny,
                modifier = Modifier.pressable(pressedScale = 0.9f, onClick = onLater).padding(horizontal = 8.dp, vertical = 6.dp),
            )
            Text(
                "去设置",
                style = Type.Tiny.copy(color = Color.White, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.pressable(pressedScale = 0.92f, onClick = onSetup).clip(RoundedCornerShape(14.dp))
                    .background(Palette.SwitchOn).padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
    }
}

/** The steps in a sheet, opened from [PushIntroBanner]. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PushSetupSheet(onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Palette.Bg) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding(),
        ) {
            Tuntun(Pose.Reminder, 96.dp, modifier = Modifier.appear(0))
            Text("让家人的消息及时到达", style = Type.Title, modifier = Modifier.appear(0))
            Text(
                "手机为了省电，会把后台的豚豚关掉。\n按下面三步设置一次，息屏也能像微信一样马上收到。",
                style = Type.Small, textAlign = TextAlign.Center, modifier = Modifier.appear(1),
            )
            Card(Modifier.appear(2)) { PushSteps() }
            Spacer(Modifier.height(2.dp))
            PrimaryButton("好了", Modifier.fillMaxWidth().appear(3), onClick = onDismiss)
        }
    }
}
