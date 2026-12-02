package com.familyhealth.app.ui.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyhealth.app.data.Category
import com.familyhealth.app.data.IconPaths
import com.familyhealth.app.reminder.Permissions
import com.familyhealth.app.reminder.Reminders
import com.familyhealth.app.ui.components.Card
import com.familyhealth.app.ui.components.IconTile
import com.familyhealth.app.ui.components.Pose
import com.familyhealth.app.ui.components.PrimaryButton
import com.familyhealth.app.ui.components.SvgIcon
import com.familyhealth.app.ui.components.Tuntun
import com.familyhealth.app.ui.components.appear
import com.familyhealth.app.ui.components.pressable
import com.familyhealth.app.ui.theme.Palette
import com.familyhealth.app.ui.theme.Type

/**
 * Shown once, right after the welcome letter: asks for everything reminders need in one go.
 * Notifications use the system prompt; exact timing is granted at install on Android 13+,
 * and only older phones are sent to the one settings switch.
 */
@Composable
fun PermissionWelcome(onDone: () -> Unit) {
    val context = LocalContext.current
    val tick = rememberResumeTick()
    val notif = remember(tick) { Permissions.notifications(context) }
    val exact = remember(tick) { Reminders.canScheduleExact(context) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (!Reminders.canScheduleExact(context)) Permissions.openExactAlarm(context) else onDone()
    }

    fun go() {
        asked = true
        when {
            !notif && Build.VERSION.SDK_INT >= 33 -> launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            !exact -> Permissions.openExactAlarm(context)
            else -> onDone()
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize().background(Palette.Bg).padding(horizontal = 24.dp).navigationBarsPadding(),
    ) {
        Spacer(Modifier.weight(0.6f))
        Tuntun(Pose.Reminder, 150.dp, modifier = Modifier.appear(0))
        Spacer(Modifier.height(14.dp))
        Text("豚豚需要你同意两件事", style = Type.Title, textAlign = TextAlign.Center, modifier = Modifier.appear(1))
        Spacer(Modifier.height(6.dp))
        Text("这样到点才能提醒你喝水、吃饭、起床", style = Type.Small, textAlign = TextAlign.Center, modifier = Modifier.appear(1))
        Spacer(Modifier.height(22.dp))
        Card(Modifier.appear(2)) {
            Column(Modifier.padding(vertical = 6.dp)) {
                Item(IconPaths.BELL, Category.Meal, "允许通知", "提醒和家人消息", notif)
                Item(IconPaths.ALARM, Category.Sleep, "准时提醒", "到点准时响，不会晚", exact)
            }
        }
        Spacer(Modifier.weight(1f))
        PrimaryButton(if (asked && notif && exact) "好啦，开始吧" else "好的", Modifier.fillMaxWidth().appear(3)) {
            if (notif && exact) onDone() else go()
        }
        Text(
            "以后可以在 设置 → 权限检查 里修改",
            style = Type.Tiny, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 20.dp).pressable { onDone() },
        )
    }
}

@Composable
private fun Item(icon: String, cat: Category, title: String, sub: String, ok: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        IconTile(icon, cat.color, cat.tint, size = 38.dp, iconSize = 19.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, style = Type.Label.copy(fontSize = 15.sp))
            Text(sub, style = Type.Tiny)
        }
        if (ok) Box { SvgIcon(IconPaths.CHECK, Palette.SwitchOn, size = 20.dp, stroke = 2.8f) }
    }
}
