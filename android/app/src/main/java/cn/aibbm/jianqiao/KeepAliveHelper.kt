package cn.aibbm.jianqiao

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import java.util.Locale

object KeepAliveHelper {
    const val KEEP_ALIVE_JOB_ID: Int = 2043
    const val KEEP_ALIVE_INTERVAL_MS: Long = 15L * 60L * 1000L
    const val INITIAL_RECONNECT_BACKOFF_MS: Long = 2000L
    const val MAX_RECONNECT_BACKOFF_MS: Long = 30000L
    const val NOTIFY_WAKELOCK_TIMEOUT_MS: Long = 3000L

    enum class VendorBrand {
        XIAOMI,
        HUAWEI,
        OPPO,
        VIVO,
        GENERIC
    }

    data class VendorComponentTarget(
        val packageName: String,
        val className: String,
        val label: String
    )

    @JvmStatic
    fun detectVendor(manufacturer: String?): VendorBrand {
        val norm = manufacturer?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (norm.isEmpty()) return VendorBrand.GENERIC
        return when {
            norm.contains("xiaomi") || norm.contains("redmi") || norm.contains("poco") || norm.contains("blackshark") ->
                VendorBrand.XIAOMI
            norm.contains("huawei") || norm.contains("honor") ->
                VendorBrand.HUAWEI
            norm.contains("oppo") || norm.contains("realme") || norm.contains("oneplus") ->
                VendorBrand.OPPO
            norm.contains("vivo") || norm.contains("iqoo") ->
                VendorBrand.VIVO
            else -> VendorBrand.GENERIC
        }
    }

    @JvmStatic
    fun resolveVendorAutoStartTargets(manufacturer: String?): List<VendorComponentTarget> {
        return when (detectVendor(manufacturer)) {
            VendorBrand.XIAOMI -> listOf(
                VendorComponentTarget(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity",
                    "小米自启动管理"
                ),
                VendorComponentTarget(
                    "com.miui.powerkeeper",
                    "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
                    "小米无限制省电策略"
                ),
                VendorComponentTarget(
                    "com.miui.securitycenter",
                    "com.miui.powercenter.PowerSettings",
                    "小米省电设置"
                )
            )
            VendorBrand.HUAWEI -> listOf(
                VendorComponentTarget(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                    "华为应用启动管理"
                ),
                VendorComponentTarget(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.optimize.process.ProtectActivity",
                    "华为受保护应用"
                ),
                VendorComponentTarget(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity",
                    "华为启动控制"
                )
            )
            VendorBrand.OPPO -> listOf(
                VendorComponentTarget(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity",
                    "ColorOS 自启动管理"
                ),
                VendorComponentTarget(
                    "com.oplus.safecenter",
                    "com.oplus.safecenter.permission.startup.StartupAppListActivity",
                    "OPlus 自启动管理"
                ),
                VendorComponentTarget(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.startupapp.StartupAppListActivity",
                    "OPPO 自启动列表"
                ),
                VendorComponentTarget(
                    "com.oppo.safe",
                    "com.oppo.safe.permission.startup.StartupAppListActivity",
                    "OPPO 安全中心"
                )
            )
            VendorBrand.VIVO -> listOf(
                VendorComponentTarget(
                    "com.iqoo.secure",
                    "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
                    "vivo 后台高耗电白名单"
                ),
                VendorComponentTarget(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                    "vivo 后台自启动管理"
                ),
                VendorComponentTarget(
                    "com.iqoo.secure",
                    "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
                    "iQOO 自启动管理"
                )
            )
            VendorBrand.GENERIC -> emptyList()
        }
    }

    @JvmStatic
    fun buildBatteryWhitelistIntent(packageName: String): Intent {
        val pkg = packageName.trim()
        return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$pkg")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @JvmStatic
    fun buildBatterySettingsFallbackIntent(): Intent {
        return Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @JvmStatic
    fun buildAppDetailsIntent(packageName: String): Intent {
        val pkg = packageName.trim()
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:$pkg")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    @JvmStatic
    fun buildVendorAutoStartIntents(manufacturer: String?, packageName: String): List<Intent> {
        val pkg = packageName.trim()
        val intents = ArrayList<Intent>()
        for (target in resolveVendorAutoStartTargets(manufacturer)) {
            val intent = Intent().apply {
                component = ComponentName(target.packageName, target.className)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (target.className.endsWith("HiddenAppsConfigActivity")) {
                    putExtra("package_name", pkg)
                    putExtra("package_label", "舰桥")
                }
            }
            intents.add(intent)
        }
        intents.add(buildAppDetailsIntent(pkg))
        return intents
    }

    @JvmStatic
    fun isIgnoringBatteryOptimizations(ctx: Context?): Boolean {
        if (ctx == null) return false
        return try {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm != null && pm.isIgnoringBatteryOptimizations(ctx.packageName)
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun isSystemNoticeEvent(senderRole: String?, msgType: String?): Boolean {
        val role = senderRole?.trim().orEmpty()
        val type = msgType?.trim().orEmpty()
        return role.equals("system", ignoreCase = true) || type.equals("system", ignoreCase = true)
    }

    @JvmStatic
    fun nextReconnectBackoffMs(currentMs: Long): Long {
        if (currentMs <= 0L) return INITIAL_RECONNECT_BACKOFF_MS
        val doubled = currentMs * 2L
        return if (doubled >= MAX_RECONNECT_BACKOFF_MS) MAX_RECONNECT_BACKOFF_MS else doubled
    }

    @JvmStatic
    fun buildLockTaskGuideText(manufacturer: String?): String {
        return when (detectVendor(manufacturer)) {
            VendorBrand.XIAOMI -> buildString {
                append("小米 / Redmi（HyperOS / MIUI）保活建议：\n\n")
                append("1. 上滑进入多任务最近使用界面，长按「舰桥」卡片并点击锁形图标加锁，防止一键清理杀进程。\n")
                append("2. 在「应用信息 -> 省电策略」中选择「无限制」。\n")
                append("3. 在「自启动管理」中开启「舰桥」允许后台自启动。\n")
                append("4. 请勿在通知栏关闭「实时消息服务」常驻通知。")
            }
            VendorBrand.HUAWEI -> buildString {
                append("华为 / 荣耀保活建议：\n\n")
                append("1. 在多任务界面下拉「舰桥」卡片进行加锁。\n")
                append("2. 打开「应用启动管理」，关闭自动管理并开启「允许自启动、允许关联启动、允许后台活动」。\n")
                append("3. 将电池优化设为「不允许」。")
            }
            VendorBrand.OPPO -> buildString {
                append("OPPO / 一加 / realme 保活建议：\n\n")
                append("1. 在多任务界面点击「舰桥」卡片右上角菜单选择「锁定」。\n")
                append("2. 在「应用信息 -> 耗电管理」中开启「允许后台运行 / 允许自启动」。\n")
                append("3. 请保持通知栏常驻服务通知开启。")
            }
            VendorBrand.VIVO -> buildString {
                append("vivo / iQOO 保活建议：\n\n")
                append("1. 在多任务界面下拉「舰桥」卡片并加锁。\n")
                append("2. 在「电池 -> 后台耗电管理」中设为「允许后台高耗电」。\n")
                append("3. 在「权限管理 -> 自启动」中允许「舰桥」自启动。")
            }
            VendorBrand.GENERIC -> buildString {
                append("通用安卓后台保活建议：\n\n")
                append("1. 在多任务最近使用界面为「舰桥」卡片加锁，避免一键清理关闭推送通道。\n")
                append("2. 在系统「电池优化」中将「舰桥」设为「不优化 / 无限制」。\n")
                append("3. 允许系统自启动与后台运行，并保留通知栏常驻服务通知。")
            }
        }
    }

    @JvmStatic
    fun currentManufacturer(): String {
        return Build.MANUFACTURER ?: ""
    }
}
