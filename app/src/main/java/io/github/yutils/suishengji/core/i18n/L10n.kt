package io.github.yutils.suishengji.core.i18n

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Lightweight runtime UI localization.
 * - Chinese ("zh"): returns the original Chinese string unchanged (zero regression).
 * - English ("en"): looks up EnStrings.map; falls back to the original string if missing.
 * - Supports positional placeholders {0}, {1} ... for string templates.
 */
object L10n {
    @Volatile
    private var isEn: Boolean = false

    private val _langFlow = MutableStateFlow("zh")
    val langFlow: StateFlow<String> = _langFlow

    fun currentTag(): String = if (isEn) "en" else "zh"

    /** Synchronous update so Compose sees correct strings on the very first frame. */
    fun setLanguageSync(tag: String) {
        val target = tag == "en"
        if (isEn != target) {
            isEn = target
            _langFlow.value = if (target) "en" else "zh"
        }
    }

    fun resolveTag(setting: String): String = when (setting) {
        "zh" -> "zh"
        "en" -> "en"
        else -> if (Locale.getDefault().language.equals("zh", ignoreCase = true)) "zh" else "en"
    }

    fun t(zh: String, vararg args: Any?): String {
        val base = if (!isEn) zh else (EnStrings.map[zh] ?: zh)
        if (args.isEmpty() || !base.contains('{')) return base
        return PLACEHOLDER_REGEX.replace(base) { m ->
            val idx = m.groupValues[1].toIntOrNull()
            if (idx != null && idx in args.indices) args[idx].toString() else m.value
        }
    }

    private val PLACEHOLDER_REGEX = Regex("\\{(\\d+)\\}")
}
