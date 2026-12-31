package io.github.yutils.suishengji.core.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.security.SecureRandom

data class AppSettings(
    val privacyStatus: String = "UNSET", // UNSET / AGREED / DECLINED
    val privacyVersion: Int = 0,
    val defaultLang: String = "zh-Hans", // zh-Hans / zh-Hant
    val autoRefine: Boolean = true,
    val refineBeam: Int = 4,
    val lowCpu: Boolean = false,
    val threads: Int = 2,
    val smartPara: Boolean = true,
    val pauseAutoSplit: Boolean = true,
    val autoApplyReplace: Boolean = false,
    val keepAudio: Boolean = true,
    val countdownSec: Int = 0,
    val recordConsentRemind: Boolean = true,
    val themeMode: String = "system",
    val colorTheme: String = "teal",
    val dynamicColor: Boolean = false,
    val uiLang: String = "system",
    val lockPortrait: Boolean = true,
    val liveFontSize: Float = 18f,
    val wordHighlight: Boolean = true,
    val shareAppendSource: Boolean = false,
    val appLockEnabled: Boolean = false,
    val adNonPersonalized: Boolean = true,
    val safeMode: Boolean = false
)

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences("suishengji_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readAll())
    val settings: StateFlow<AppSettings> = _settings

    init {
        if (!prefs.contains("first_launch_at")) {
            prefs.edit().putLong("first_launch_at", System.currentTimeMillis()).apply()
        }
    }

    private fun readAll(): AppSettings {
        val crashStreak = prefs.getInt("native_crash_streak", 0)
        val autoSafe = crashStreak >= 3
        return AppSettings(
            privacyStatus = prefs.getString("privacy_status", "UNSET") ?: "UNSET",
            privacyVersion = prefs.getInt("privacy_version", 0),
            defaultLang = prefs.getString("default_lang", "zh-Hans") ?: "zh-Hans",
            autoRefine = prefs.getBoolean("auto_refine", true),
            refineBeam = prefs.getInt("refine_beam", 4),
            lowCpu = prefs.getBoolean("low_cpu", false) || autoSafe,
            threads = if (autoSafe) 1 else prefs.getInt("threads", 2),
            smartPara = prefs.getBoolean("smart_para", true) && !autoSafe,
            pauseAutoSplit = prefs.getBoolean("pause_auto_split", true),
            autoApplyReplace = prefs.getBoolean("auto_apply_replace", false),
            keepAudio = prefs.getBoolean("keep_audio", true),
            countdownSec = prefs.getInt("countdown_sec", 0),
            recordConsentRemind = prefs.getBoolean("record_consent_remind", true),
            themeMode = prefs.getString("theme_mode", "system") ?: "system",
            colorTheme = prefs.getString("color_theme", "teal") ?: "teal",
            dynamicColor = prefs.getBoolean("dynamic_color", false),
            uiLang = prefs.getString("ui_lang", "system") ?: "system",
            lockPortrait = prefs.getBoolean("lock_portrait", true),
            liveFontSize = prefs.getFloat("live_font_size", 18f),
            wordHighlight = prefs.getBoolean("word_highlight", true),
            shareAppendSource = prefs.getBoolean("share_append_source", false),
            appLockEnabled = prefs.getBoolean("app_lock_enabled", false),
            adNonPersonalized = true,
            safeMode = prefs.getBoolean("safe_mode", false) || autoSafe
        )
    }

    private fun mutate(block: SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        _settings.value = readAll()
    }

    fun update(block: (AppSettings) -> AppSettings) {
        val next = block(_settings.value)
        prefs.edit()
            .putString("default_lang", next.defaultLang)
            .putBoolean("auto_refine", next.autoRefine)
            .putInt("refine_beam", next.refineBeam)
            .putBoolean("low_cpu", next.lowCpu)
            .putInt("threads", next.threads)
            .putBoolean("smart_para", next.smartPara)
            .putBoolean("pause_auto_split", next.pauseAutoSplit)
            .putBoolean("auto_apply_replace", next.autoApplyReplace)
            .putBoolean("keep_audio", next.keepAudio)
            .putInt("countdown_sec", next.countdownSec)
            .putBoolean("record_consent_remind", next.recordConsentRemind)
            .putString("theme_mode", next.themeMode)
            .putString("color_theme", next.colorTheme)
            .putBoolean("dynamic_color", next.dynamicColor)
            .putString("ui_lang", next.uiLang)
            .putBoolean("lock_portrait", next.lockPortrait)
            .putFloat("live_font_size", next.liveFontSize)
            .putBoolean("word_highlight", next.wordHighlight)
            .putBoolean("share_append_source", next.shareAppendSource)
            .putBoolean("app_lock_enabled", next.appLockEnabled)
            .putBoolean("safe_mode", next.safeMode)
            .apply()
        _settings.value = readAll()
    }

    fun setPrivacyStatus(status: String, version: Int) {
        mutate {
            putString("privacy_status", status)
            putInt("privacy_version", version)
        }
    }

    fun exitSafeMode() {
        prefs.edit().putInt("native_crash_streak", 0).putBoolean("safe_mode", false).apply()
        _settings.value = readAll()
    }

    fun isPrivacyAgreed(currentPolicyVersion: Int): Boolean {
        val s = _settings.value
        return s.privacyStatus == "AGREED" && s.privacyVersion >= currentPolicyVersion
    }

    var bannerFreeUntil: Long
        get() = prefs.getLong("banner_free_until", 0L)
        set(v) = mutate { putLong("banner_free_until", v) }

    var firstLaunchAt: Long
        get() = prefs.getLong("first_launch_at", System.currentTimeMillis())
        set(v) = mutate { putLong("first_launch_at", v) }

    var localPosterCount: Int
        get() = prefs.getInt("local_poster_count", 0)
        set(v) = mutate { putInt("local_poster_count", v) }

    var localCopyInviteCount: Int
        get() = prefs.getInt("local_copy_invite_count", 0)
        set(v) = mutate { putInt("local_copy_invite_count", v) }

    var selectedModelPath: String
        get() = prefs.getString("selected_model_path", "") ?: ""
        set(v) = mutate { putString("selected_model_path", v) }

    var lastBackgroundAt: Long
        get() = prefs.getLong("last_background_at", 0L)
        set(v) = prefs.edit().putLong("last_background_at", v).apply()

    // ---- Native crash guard markers (synchronous commit on purpose) ----
    fun markNativeBegin(op: String) {
        prefs.edit().putString("inflight_op", op).commit()
    }

    fun markNativeEnd() {
        prefs.edit().putString("inflight_op", "").apply()
    }

    fun consumeInterruptedNativeOp(): String {
        val op = prefs.getString("inflight_op", "") ?: ""
        if (op.isNotEmpty()) {
            val streak = prefs.getInt("native_crash_streak", 0) + 1
            prefs.edit()
                .putInt("native_crash_streak", streak)
                .putString("inflight_op", "")
                .commit()
        }
        return op
    }
}
