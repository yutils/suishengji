package io.github.yutils.suishengji.core.util

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import io.github.yutils.suishengji.core.i18n.L10n

object FormatUtils {
    fun durationShort(ms: Long): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.ROOT, "%02d:%02d", m, s)
    }

    fun dateTime(ts: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(ts))
    fun shortDate(ts: Long): String = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ts))

    fun srtTime(ms: Long): String {
        val total = ms.coerceAtLeast(0)
        val h = TimeUnit.MILLISECONDS.toHours(total)
        val m = TimeUnit.MILLISECONDS.toMinutes(total) % 60
        val s = TimeUnit.MILLISECONDS.toSeconds(total) % 60
        val milli = total % 1000
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d", h, m, s, milli)
    }

    fun vttTime(ms: Long): String = srtTime(ms).replace(',', '.')

    fun fileSize(bytes: Long): String {
        if (bytes < 1024) return "${bytes} B"
        if (bytes < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024))
        return String.format(Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
    }
}

object CryptoUtil {
    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(65536).use { input ->
            val buf = ByteArray(65536)
            var n = input.read(buf)
            while (n > 0) {
                md.update(buf, 0, n)
                n = input.read(buf)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

object OemHelper {
    fun manufacturerLabel(): String {
        val m = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val b = Build.BRAND.lowercase(Locale.ROOT)
        return when {
            "xiaomi" in m || "redmi" in b || "poco" in b -> "xiaomi"
            "huawei" in m || "honor" in b -> "huawei"
            "oppo" in m || "oneplus" in m || "realme" in m || "oppo" in b || "oneplus" in b || "realme" in b -> "oppo"
            "vivo" in m || "iqoo" in b -> "vivo"
            "samsung" in m -> "samsung"
            "meizu" in m -> "meizu"
            else -> "other"
        }
    }

    fun oemTitle(): String = when (manufacturerLabel()) {
        "xiaomi" -> L10n.t("小米 / 红米（HyperOS / MIUI）")
        "huawei" -> L10n.t("华为 / 荣耀（HarmonyOS 4.x / MagicOS）")
        "oppo" -> L10n.t("OPPO / 一加 / realme（ColorOS）")
        "vivo" -> "vivo / iQOO（OriginOS）"
        "samsung" -> L10n.t("三星（One UI）")
        "meizu" -> L10n.t("魅族（Flyme）")
        else -> L10n.t("当前设备（{0}）", Build.MANUFACTURER)
    }

    fun oemTips(): List<String> = when (manufacturerLabel()) {
        "xiaomi" -> listOf(
            L10n.t("长按桌面「随声记」图标 → 应用信息 → 省电策略 → 选择「无限制」"),
            L10n.t("在最近任务卡片下拉或长按随声记，点击「小锁」锁定应用，防止一键清理"),
            L10n.t("若锁屏录音被停止，可在「应用信息 → 权限管理」确认麦克风为「始终允许」并允许自启动")
        )
        "huawei" -> listOf(
            L10n.t("手机管家 → 应用启动管理 → 找到随声记 → 关闭「自动管理」并手动允许「自启动、关联启动、后台活动」"),
            L10n.t("设置 → 电池 → 更多电池设置 → 关闭「休眠时始终保持网络连接」不影响离线，但请确保随声记不在省电黑名单"),
            L10n.t("最近任务界面下拉随声记卡片加锁")
        )
        "oppo" -> listOf(
            L10n.t("长按随声记图标 → 应用详情 → 耗电管理 → 选择「允许后台运行」（关闭省电保护）"),
            L10n.t("在最近任务界面下拉或点击右上角菜单锁定随声记"),
            L10n.t("一加/realme 部分机型请在「电池 → 应用耗电管理 → 随声记」中开启「允许完全后台行为」")
        )
        "vivo" -> listOf(
            L10n.t("设置 → 电池 → 后台耗电管理（或耗电保护）→ 随声记 → 选择「允许后台高耗电」"),
            L10n.t("i 管家 → 应用管理 → 权限管理 → 自启动 → 允许随声记"),
            L10n.t("最近任务界面下拉随声记卡片加锁")
        )
        "samsung" -> listOf(
            L10n.t("设置 → 电池 → 后台使用限制 → 将随声记加入「从不休眠的应用」"),
            L10n.t("长按随声记图标 → 应用信息 → 电池 → 选择「不受限制」（Unrestricted）"),
            L10n.t("折叠屏用户从外屏切内屏时录音不会中断，若系统限制外屏应用可设置「在外屏继续使用」")
        )
        else -> listOf(
            L10n.t("请在系统设置 → 应用 → 随声记 → 电池中，将后台电池策略设为「不限制 / 无限制」"),
            L10n.t("在最近任务列表锁定随声记，避免被一键清理或省电模式杀后台")
        )
    }

    fun safeStartIntent(context: Context, intent: Intent, onError: () -> Unit = {}): Boolean {
        return runCatching {
            if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrElse {
            onError()
            false
        }
    }

    fun openAppDetails(context: Context) {
        safeStartIntent(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openBatteryOptimizationList(context: Context) {
        safeStartIntent(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) {
            openAppDetails(context)
        }
    }

    fun isIgnoringBatteryOptimization(context: Context): Boolean? {
        return runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrNull()
    }

    fun inputDeviceSummary(context: Context): String {
        return runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val inputs = am.getDevices(AudioManager.GET_DEVICES_INPUTS)
            val types = inputs.map { it.type }.toSet()
            when {
                AudioDeviceInfo.TYPE_USB_DEVICE in types || AudioDeviceInfo.TYPE_USB_HEADSET in types -> L10n.t("USB 音频输入")
                AudioDeviceInfo.TYPE_WIRED_HEADSET in types || AudioDeviceInfo.TYPE_WIRED_HEADPHONES in types -> L10n.t("有线耳机麦克风")
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO in types -> L10n.t("蓝牙耳麦（系统路由）")
                AudioDeviceInfo.TYPE_BUILTIN_MIC in types -> L10n.t("机身内置麦克风")
                else -> L10n.t("系统默认麦克风")
            }
        }.getOrDefault(L10n.t("机身内置麦克风"))
    }

    fun memorySummary(context: Context): String {
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            L10n.t("可用 {0} / 总 {1}", FormatUtils.fileSize(mi.availMem), FormatUtils.fileSize(mi.totalMem))
        }.getOrDefault(L10n.t("未知"))
    }
}
