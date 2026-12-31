package io.github.yutils.suishengji.core.data

import io.github.yutils.suishengji.core.i18n.L10n

data class TranscriptRecord(
    val id: String,
    val title: String,
    val scene: String = "general",
    val languageCode: String = "zh-Hans",
    val audioPath: String? = null,
    val audioExists: Boolean = false,
    val durationMs: Long = 0L,
    val charCount: Int = 0,
    val wordCountEn: Int = 0,
    val firstPassText: String = "",
    val refinedText: String = "",
    val editedText: String? = null,
    val activeVersion: String = "first", // first / refined / edited
    val wordsJson: String = "[]",
    val firstWordsJson: String = "[]",
    val refinedWordsJson: String = "[]",
    val segmentsJson: String = "[]",
    val waveformPeaks: String = "[]",
    val contextJson: String = "{}",
    val notesSummary: String = "",
    val tags: String = "",
    val refineStatus: String = "NONE", // NONE / PENDING / RUNNING / DONE / CANCELLED / FAILED
    val rtfSpeed: Double = 0.0,
    val refineCostMs: Long = 0L,
    val isStarred: Boolean = false,
    val isPinned: Boolean = false,
    val isSample: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null
) {
    val displayText: String
        get() = when (activeVersion) {
            "refined" -> refinedText.ifEmpty { firstPassText }
            "edited" -> editedText ?: refinedText.ifEmpty { firstPassText }
            else -> firstPassText
        }

    val statusLabel: String
        get() = when (refineStatus) {
            "DONE" -> L10n.t("已精修")
            "RUNNING", "PENDING" -> L10n.t("精修中")
            "FAILED" -> L10n.t("精修失败")
            "CANCELLED" -> L10n.t("已保留初稿")
            else -> L10n.t("初稿")
        }
}

data class LexiconPack(
    val id: String,
    val name: String,
    val isBuiltin: Boolean = false,
    val titleWords: String = "",
    val captionWords: String = "",
    val descriptionText: String = "",
    val score: Float = 1.5f,
    val isEnabled: Boolean = true,
    val boundScene: String = ""
)

data class ReplaceRule(
    val id: Long = 0L,
    val fromText: String,
    val toText: String,
    val caseSensitive: Boolean = false,
    val enabled: Boolean = true
)

data class SceneInfo(val id: String, val label: String, val shortHint: String)

object Scenes {
    val ALL = listOf(
        SceneInfo("general", "通用速记", "日常灵感、备忘、临时想法"),
        SceneInfo("meeting", "会议纪要", "突出结论与待办信号，适配会议热词"),
        SceneInfo("lecture", "课堂笔记", "适合讲座、课程与知识点回顾"),
        SceneInfo("interview", "人物采访", "长句听写与角色手动标记"),
        SceneInfo("memo", "灵感口述", "短句快速记录，减少语气停顿干扰")
    )

    fun labelOf(id: String): String = io.github.yutils.suishengji.core.i18n.L10n.t(ALL.firstOrNull { it.id == id }?.label ?: "通用速记")
}
