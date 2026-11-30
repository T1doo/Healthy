package com.familyhealth.app.reminder

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings

/**
 * Chinese Android skins kill background apps in their own ways. This picks the right
 * wording and settings pages for the phone the app is running on.
 */
enum class PhoneBrand(
    val label: String,
    val autostartTitle: String,
    val autostartHint: String,
    val batteryHint: String,
    private val autostart: List<ComponentName>,
) {
    Xiaomi(
        "小米 / 红米",
        "允许自启动",
        "在列表里找到本应用，打开「自启动」",
        "应用信息 → 省电策略 → 无限制",
        listOf(
            ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        ),
    ),
    Huawei(
        "华为 / 荣耀",
        "允许自启动",
        "应用启动管理 → 关掉「自动管理」，打开自启动、关联启动、后台活动",
        "应用信息 → 耗电详情 → 允许后台高耗电",
        listOf(
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
            ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
        ),
    ),
    Oppo(
        "OPPO / 一加 / realme",
        "允许自启动",
        "在列表里找到本应用，打开「自启动」",
        "应用信息 → 耗电管理 → 允许后台运行",
        listOf(
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
            ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
            ComponentName("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        ),
    ),
    Vivo(
        "vivo / iQOO",
        "允许后台运行",
        "打开「自启动」和「允许后台高耗电」",
        "应用信息 → 电池 → 允许后台高耗电",
        listOf(
            ComponentName("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            ComponentName("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        ),
    ),
    Samsung(
        "三星",
        "不要让应用休眠",
        "设置 → 电池 → 后台使用限制，确认本应用不在「休眠应用」里",
        "应用信息 → 电池 → 不受限制",
        emptyList(),
    ),
    Other(
        "安卓手机",
        "允许后台运行",
        "在应用信息里允许自启动或后台运行（不同手机叫法不同）",
        "应用信息 → 电池 → 不受限制",
        emptyList(),
    );

    /** Where this brand hides the "pop up the alarm page from the background" switch. */
    val popupHint: String
        get() = when (this) {
            Xiaomi -> "还要在 应用信息 → 其他权限 里打开「后台弹出界面」和「锁屏显示」"
            Huawei -> "华为一般在 应用信息 → 权限 → 悬浮窗"
            Oppo -> "还要在 应用信息 → 权限 里打开「后台弹出界面」/「悬浮窗」和「锁屏显示」"
            Vivo -> "还要在 权限 里打开「后台弹出界面」和「锁屏显示」"
            else -> "这样响铃时能直接弹出提醒页面"
        }

    /** Opens this brand's autostart manager; falls back to the app's own settings page. */
    fun openAutostart(context: Context) {
        for (c in autostart) {
            val ok = runCatching {
                context.startActivity(Intent().setComponent(c).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (ok) return
        }
        openAppSettings(context)
    }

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

fun ignoresBatteryOptimizations(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) == true

/** The system "allow to run in background" prompt, which every brand supports. */
@SuppressLint("BatteryLife")
fun requestIgnoreBatteryOptimizations(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure { openAppSettings(context) }
}
