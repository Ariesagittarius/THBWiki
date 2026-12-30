package cc.thbwiki.reader.data.model

import androidx.compose.runtime.Immutable

@Immutable
data class Thd2HeroAttribute(
    val label: String,
    val iconUrl: String? = null,
    val baseValue: String,
    val growthValue: String = "",
    val isPrimary: Boolean = false
)

@Immutable
data class Thd2HeroScalingRow(
    val label: String,
    val values: List<String>
)

@Immutable
data class Thd2HeroBaseStat(
    val label: String,
    val value: String
)

enum class Thd2SkillType {
    INNATE,
    NORMAL,
    ULTIMATE
}

@Immutable
data class Thd2SkillMeta(
    val label: String,
    val value: String
)

@Immutable
data class Thd2SkillParameter(
    val label: String,
    val valueSpans: List<WikiInlineSpan>
)

@Immutable
data class Thd2SkillMetric(
    val label: String,
    val iconUrl: String? = null,
    val value: String
)

@Immutable
data class Thd2TalentTier(
    val level: String,
    val leftSpans: List<WikiInlineSpan>,
    val rightSpans: List<WikiInlineSpan>
)

@Immutable
data class Thd2SkillBuildRow(
    val iconUrl: String,
    val skillLabel: String,
    val levels: List<Int>
)

@Immutable
data class ItemIconEntry(
    val name: String,
    val iconUrl: String,
    val fullImageUrl: String = iconUrl,
    val targetPage: String? = null
)
