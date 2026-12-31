package io.github.yutils.suishengji.ui.components

import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.yutils.suishengji.core.asr.ContextBias
import io.github.yutils.suishengji.core.data.LexiconPack
import io.github.yutils.suishengji.core.i18n.L10n

class AppNavigator(initialTab: String = "home") {
    val selectedTab = mutableStateOf(initialTab)
    val pushed = mutableStateListOf<String>()

    fun push(route: String) {
        pushed.add(route)
    }

    fun pop() {
        if (pushed.isNotEmpty()) pushed.removeAt(pushed.lastIndex)
    }

    fun openTab(tab: String) {
        selectedTab.value = tab
        pushed.clear()
    }

    fun replaceLast(route: String) {
        if (pushed.isNotEmpty()) pushed[pushed.lastIndex] = route else pushed.add(route)
    }
}

class UiBridge {
    val pendingImportUris = mutableStateOf<List<Uri>>(emptyList())
    val autoStartImport = mutableStateOf(false)
    val searchFocusTick = mutableStateOf(0)
    val reopenPrivacyDialog = mutableStateOf(false)
}

val LocalAppUpdater = staticCompositionLocalOf<AppUpdateController> { error("AppUpdater missing") }
val LocalNavigator = staticCompositionLocalOf<AppNavigator> { error("Navigator missing") }
val LocalUiBridge = staticCompositionLocalOf<UiBridge> { error("UiBridge missing") }
val LocalStartLive = staticCompositionLocalOf<(scene: String, lang: String, bias: ContextBias) -> Unit> {
    { _, _, _ -> }
}

fun LexiconPack.toContextBias(): ContextBias = ContextBias(
    title = titleWords, description = descriptionText, caption = captionWords, score = score
)

fun pickLexiconForScene(packs: List<LexiconPack>, scene: String): LexiconPack? {
    return packs.firstOrNull { it.isEnabled && it.boundScene == scene }
        ?: packs.firstOrNull { it.isEnabled && it.boundScene.isBlank() }
}

fun defaultSceneBias(scene: String): ContextBias = when (scene) {
    "meeting" -> ContextBias(description = "会议讨论、工作安排与待办事项，包含明确的负责人、时间和结论", score = 1.4f)
    "lecture" -> ContextBias(description = "课程讲解、知识要点、概念定义与公式原理", score = 1.3f)
    "interview" -> ContextBias(description = "人物访谈对话，口语自然表达与观点叙述", score = 1.3f)
    "memo" -> ContextBias(description = "个人灵感备忘、待办提醒", score = 1.2f)
    else -> ContextBias(score = 1.5f)
}
