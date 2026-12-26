package cc.thbwiki.reader.data.parser.templates.musictemplate

import androidx.compose.runtime.Immutable

/**
 * Language display modes on THBWiki `音乐名模板目录`.
 *
 * Verified against `帮助:音乐名模板` & `模板:红魔乡音乐名`:
 * - Page `#urlget` parameter `type`: `1=中文`, `2=日文`, `3=英文`.
 * - Template call syntax `{{XXX音乐名|<arg>|<idx>}}`: `1=中文`, `2=日文`, `4=英文` (`3` is `原曲来源`).
 */
enum class MusicTemplateLang(
    val urlType: Int,
    val templateArg: Int,
    val shortLabel: String,
    val displayLabel: String
) {
    ZH(urlType = 1, templateArg = 1, shortLabel = "中", displayLabel = "中文"),
    JA(urlType = 2, templateArg = 2, shortLabel = "日", displayLabel = "日文"),
    EN(urlType = 3, templateArg = 4, shortLabel = "英", displayLabel = "英文");

    companion object {
        fun fromUrlType(raw: String?): MusicTemplateLang = when (raw?.trim()) {
            "1" -> ZH
            "3" -> EN
            else -> JA
        }

        fun fromDisplayLabel(raw: String): MusicTemplateLang = when {
            raw.contains("中") -> ZH
            raw.contains("英") -> EN
            else -> JA
        }
    }
}

@Immutable
data class MusicTemplateTrack(
    val slotKey: String,
    val gameIndex: String = "",
    val stageCode: String = "",
    val albumIndex: String = "",
    val displayTitle: String,
    val albumVariantTitle: String = "",
    val wikiTarget: String,
    val primaryTemplateCode: String,
    val stageTemplateCode: String? = null,
    val albumTemplateCode: String? = null,
    val searchableText: String = ""
) {
    val primaryBadgeIndex: String
        get() = gameIndex.ifBlank { albumIndex }.ifBlank { stageCode }.ifBlank { "-" }
}

@Immutable
data class MusicTemplateWorkGroup(
    val groupId: String,
    val workFullTitle: String,
    val albumFullTitle: String = "",
    val gameTemplateName: String? = null,
    val albumTemplateName: String? = null,
    val tracks: List<MusicTemplateTrack>
)

@Immutable
data class MusicTemplateSection(
    val sectionId: String,
    val sectionTitle: String,
    val groups: List<MusicTemplateWorkGroup>
) {
    val totalTrackCount: Int
        get() = groups.sumOf { it.tracks.size }
}

@Immutable
data class MusicTemplateCatalogData(
    val language: MusicTemplateLang,
    val sections: List<MusicTemplateSection>
) {
    val totalTrackCount: Int
        get() = sections.sumOf { it.totalTrackCount }

    /**
     * Filters sections & tracks locally in-memory by optional selected [sectionId] and search [query].
     */
    fun filterSections(
        selectedSectionId: String? = null,
        query: String = ""
    ): List<MusicTemplateSection> {
        val q = query.trim().lowercase()
        val scoped = if (!selectedSectionId.isNullOrBlank() && q.isEmpty()) {
            sections.filter { it.sectionId == selectedSectionId }
        } else if (!selectedSectionId.isNullOrBlank()) {
            sections.filter { it.sectionId == selectedSectionId }
        } else {
            sections
        }
        if (q.isEmpty()) return scoped

        return scoped.mapNotNull { sec ->
            val secMatch = sec.sectionTitle.lowercase().contains(q)
            val matchedGroups = sec.groups.mapNotNull { grp ->
                val grpMatch = secMatch ||
                    grp.workFullTitle.lowercase().contains(q) ||
                    grp.albumFullTitle.lowercase().contains(q) ||
                    (grp.gameTemplateName?.lowercase()?.contains(q) == true) ||
                    (grp.albumTemplateName?.lowercase()?.contains(q) == true)
                val matchedTracks = if (grpMatch) {
                    grp.tracks
                } else {
                    grp.tracks.filter { it.searchableText.contains(q) }
                }
                if (matchedTracks.isNotEmpty()) grp.copy(tracks = matchedTracks) else null
            }
            if (matchedGroups.isNotEmpty()) sec.copy(groups = matchedGroups) else null
        }
    }
}
