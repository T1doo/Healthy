package com.familyhealth.app.reminder

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Chinese Android skins can hold back reminders of apps swiped away from the recent list.
 * The app no longer asks for autostart or battery exemptions; this only gives an optional tip.
 */
enum class PhoneBrand(val label: String, val tip: String) {
    Xiaomi("小米 / 红米", "在「设置 → 应用设置 → 应用管理 → 豚豚」打开「自启动」，「省电策略」选「无限制」，并在最近任务里把豚豚锁住（下拉卡片出现小锁）。"),
    Huawei("华为 / 荣耀", "在「设置 → 电池 → 应用启动管理」找到豚豚，改成手动管理并允许后台活动。"),
    Oppo("OPPO / 一加 / realme", "在「设置 → 应用管理 → 豚豚 → 耗电管理」打开「允许自启动」和「允许后台行为」，并在最近任务里把豚豚锁住。"),
    Vivo("vivo / iQOO", "在「i 管家 → 应用管理 → 权限管理 → 豚豚」打开后台高耗电。"),
    Samsung("三星", "在「设置 → 电池 → 后台使用限制」确认豚豚不在「休眠应用」里。"),
    Other("安卓手机", "在系统设置里允许豚豚后台运行，并且不要在最近任务里把它划掉。");

    companion object {
        fun current(): PhoneBrand {
            val m = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
            return when {
                listOf("xiaomi", "redmi", "poco").any { it in m } -> Xiaomi
                listOf("huawei", "honor").any { it in m } -> Huawei
                listOf("oppo", "oneplus", "realme").any { it in m } -> Oppo
                listOf("vivo", "iqoo").any { it in m } -> Vivo
                "samsung" in m -> Samsung
                else -> Other
            }
        }
    }
}

fun openAppSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** Notifications, exact alarms and (for ring mode) full screen: the only things reminders need. */
object Permissions {
    fun notifications(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 33)
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        else androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun openExactAlarm(context: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { openAppSettings(context) }
    }

    fun openFullScreen(context: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { openAppSettings(context) }
    }

    fun openNotificationSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { openAppSettings(context) }
    }
}
