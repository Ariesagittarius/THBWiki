package cc.thbwiki.reader.data.music

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.AlbumTrackItem
import cc.thbwiki.reader.data.model.InfoboxCellContent
import cc.thbwiki.reader.data.model.InfoboxRow
import cc.thbwiki.reader.data.model.LyricsTrackEntry
import cc.thbwiki.reader.data.model.MusicRoomTrack
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import java.net.URLEncoder

enum class MusicPlatformGroup(val label: String) {
    DOMESTIC("国内"),
    GLOBAL("海外")
}

enum class MusicSearchKind {
    TRACK,
    ALBUM
}

enum class MusicPlatform(
    val id: String,
    val displayName: String,
    val group: MusicPlatformGroup
) {
    NETEASE_CLOUD_MUSIC(
        id = "netease",
        displayName = "网易云音乐",
        group = MusicPlatformGroup.DOMESTIC
    ),
    BILIBILI(
        id = "bilibili",
        displayName = "哔哩哔哩",
        group = MusicPlatformGroup.DOMESTIC
    ),
    YOUTUBE_MUSIC(
        id = "youtube_music",
        displayName = "YouTube Music",
        group = MusicPlatformGroup.GLOBAL
    ),
    SPOTIFY(
        id = "spotify",
        displayName = "Spotify",
        group = MusicPlatformGroup.GLOBAL
    ),
    APPLE_MUSIC(
        id = "apple_music",
        displayName = "Apple Music",
        group = MusicPlatformGroup.GLOBAL
    );

    companion object {
        fun fromId(id: String?): MusicPlatform? =
            entries.firstOrNull { it.id == id }

        val domesticPlatforms: List<MusicPlatform> =
            entries.filter { it.group == MusicPlatformGroup.DOMESTIC }

        val globalPlatforms: List<MusicPlatform> =
            entries.filter { it.group == MusicPlatformGroup.GLOBAL }
    }
}

@Immutable
data class MusicPlatformLaunchTarget(
    val appUri: String?,
    val webUrl: String
)

@Immutable
data class MusicQueryPreset(
    val label: String,
    val query: String
)

@Immutable
data class MusicSearchRequest(
    val displayTitle: String,
    val subtitle: String = "",
    val kind: MusicSearchKind = MusicSearchKind.TRACK,
    val presets: List<MusicQueryPreset>
) {
    val defaultQuery: String
        get() = presets.firstOrNull()?.query ?: displayTitle
}

/**
 * Pure-JVM helper for extracting structured music metadata from THBWiki AST blocks
 * (`AlbumTrackItem`, `LyricsTrackEntry`, `MusicRoomTrack`, music/album `Infobox`)
 * and generating cross-platform search URLs / native app URIs.
 */
object MusicPlatformSearchHelper {

    private val WHITESPACE_REGEX = Regex("""\s+""")
    private val TRACK_TITLE_NOISE_REGEX = Regex("""\s*[\(（]\s*(?:原曲|翻唱|编曲|再编曲|试听)\s*[\)）]\s*$""")
    private val CREDIT_SPLIT_REGEX = Regex("""[/／、,，&＆\n]""")

    private val STRONG_MUSIC_INFOBOX_LABELS = setOf(
        "曲目数", "音轨数", "碟片数", "原曲", "编曲", "作曲", "演唱", "作词", "编曲者", "作曲者", "演唱者", "音乐长度", "音轨"
    )
    private val ALBUM_INFOBOX_LABELS = setOf(
        "曲目数", "音轨数", "碟片数", "编号", "展会", "首发日期", "发售日期", "制作方", "社团", "通贩", "官网", "特设页"
    )
    private val TRACK_INFOBOX_LABELS = setOf(
        "原曲", "编曲", "作曲", "演唱", "作词", "长度", "时长", "所属专辑", "收录专辑", "出现作品", "使用场景", "音轨"
    )
    private val MUSIC_TYPE_KEYWORDS = listOf(
        "音乐", "专辑", "同人音乐", "原声", "单曲", "CD", "OST", "BGM", "乐曲", "歌曲"
    )

    fun buildLaunchTarget(
        platform: MusicPlatform,
        rawQuery: String,
        kind: MusicSearchKind = MusicSearchKind.TRACK
    ): MusicPlatformLaunchTarget? {
        val query = cleanToken(rawQuery)
        if (query.isBlank()) return null
        val encoded = encodeQuerySegment(query)
        return when (platform) {
            MusicPlatform.NETEASE_CLOUD_MUSIC -> {
                val typeCode = if (kind == MusicSearchKind.ALBUM) 10 else 1
                MusicPlatformLaunchTarget(
                    appUri = null,
                    webUrl = "https://music.163.com/#/search/m/?s=$encoded&type=$typeCode"
                )
            }
            MusicPlatform.BILIBILI -> MusicPlatformLaunchTarget(
                appUri = "bilibili://search?keyword=$encoded",
                webUrl = "https://search.bilibili.com/all?keyword=$encoded"
            )
            MusicPlatform.YOUTUBE_MUSIC -> MusicPlatformLaunchTarget(
                appUri = null,
                webUrl = "https://music.youtube.com/search?q=$encoded"
            )
            MusicPlatform.SPOTIFY -> MusicPlatformLaunchTarget(
                appUri = "spotify:search:$encoded",
                webUrl = "https://open.spotify.com/search/$encoded"
            )
            MusicPlatform.APPLE_MUSIC -> MusicPlatformLaunchTarget(
                appUri = null,
                webUrl = "https://music.apple.com/search?term=$encoded"
            )
        }
    }

    fun fromAlbumTrack(
        track: AlbumTrackItem,
        albumTitle: String = "",
        circleName: String = ""
    ): MusicSearchRequest? {
        val title = cleanTrackTitle(
            track.titlePlain.ifBlank { extractPlainText(track.titleSpans) }
        )
        if (title.isBlank()) return null

        val vocal = findFirstCredit(track.fields.map { it.label to extractPlainText(it.spans) }, listOf("演唱", "vocal", "歌"))
        val circle = cleanToken(circleName).ifBlank {
            findFirstCredit(track.fields.map { it.label to extractPlainText(it.spans) }, listOf("社团", "制作方", "制作", "circle"))
        }
        val arranger = findFirstCredit(track.fields.map { it.label to extractPlainText(it.spans) }, listOf("编曲", "arrange", "作曲"))
        val cleanAlbum = cleanAlbumHeaderTitle(albumTitle)

        val artist = circle.ifBlank { vocal }.ifBlank { arranger }
        val presets = buildDeduplicatedPresets(
            listOf(
                if (artist.isNotBlank()) MusicQueryPreset("曲名+作者", "$title $artist") else null,
                MusicQueryPreset("仅曲名", title),
                if (cleanAlbum.isNotBlank() && !cleanAlbum.equals(title, ignoreCase = true)) {
                    MusicQueryPreset("曲名+专辑", "$title $cleanAlbum")
                } else {
                    null
                }
            )
        )
        return MusicSearchRequest(
            displayTitle = title,
            subtitle = artist.ifBlank { cleanAlbum },
            kind = MusicSearchKind.TRACK,
            presets = presets
        )
    }

    fun fromLyricsTrack(track: LyricsTrackEntry): MusicSearchRequest? {
        val title = cleanTrackTitle(
            track.titlePlain.ifBlank { extractPlainText(track.titleSpans) }
        )
        if (title.isBlank()) return null

        val pairs = track.fields.map { it.label to extractPlainText(it.spans) }
        val circle = findFirstCredit(pairs, listOf("社团", "制作方", "制作", "发行"))
        val vocal = findFirstCredit(pairs, listOf("演唱", "vocal", "歌"))
        val arranger = findFirstCredit(pairs, listOf("编曲", "arrange", "作曲"))
        val album = cleanToken(extractPlainText(track.albumSpans))

        val artist = circle.ifBlank { vocal }.ifBlank { arranger }
        val presets = buildDeduplicatedPresets(
            listOf(
                if (artist.isNotBlank()) MusicQueryPreset("曲名+作者", "$title $artist") else null,
                MusicQueryPreset("仅曲名", title),
                if (album.isNotBlank() && !album.equals(title, ignoreCase = true)) {
                    MusicQueryPreset("曲名+专辑", "$title $album")
                } else {
                    null
                }
            )
        )
        return MusicSearchRequest(
            displayTitle = title,
            subtitle = artist.ifBlank { album },
            kind = MusicSearchKind.TRACK,
            presets = presets
        )
    }

    fun fromMusicRoomTrack(track: MusicRoomTrack): MusicSearchRequest? {
        val ja = cleanTrackTitle(track.titleJa)
        val zh = cleanTrackTitle(track.titleZh)
        if (ja.isBlank() && zh.isBlank()) return null

        val composer = cleanFirstEntity(track.composer)
        val primaryName = ja.ifBlank { zh }
        val presets = buildDeduplicatedPresets(
            listOf(
                if (ja.isNotBlank() && composer.isNotBlank()) {
                    MusicQueryPreset("原名+作曲", "$ja $composer")
                } else {
                    null
                },
                if (ja.isNotBlank()) MusicQueryPreset("日文原名", ja) else null,
                if (zh.isNotBlank() && !zh.equals(ja, ignoreCase = true)) {
                    MusicQueryPreset("中文名", zh)
                } else {
                    null
                }
            )
        )
        return MusicSearchRequest(
            displayTitle = zh.ifBlank { ja },
            subtitle = if (zh.isNotBlank() && ja.isNotBlank() && zh != ja) ja else composer,
            kind = MusicSearchKind.TRACK,
            presets = presets
        )
    }

    fun fromInfobox(
        infobox: WikiBlock.Infobox,
        pageTitle: String = ""
    ): MusicSearchRequest? {
        val rowPairs = infobox.rows
            .filterNot { it.isSectionHeader }
            .map { row -> normalizeLabel(row.label) to extractInfoboxRowText(row) }
            .filter { (label, value) -> label.isNotBlank() && value.isNotBlank() }
        if (rowPairs.isEmpty()) return null

        val labels = rowPairs.map { it.first }
        val strongMusicHitCount = labels.count { label ->
            STRONG_MUSIC_INFOBOX_LABELS.any { key -> label.contains(key) }
        }
        val hasMusicTypeValue = rowPairs.any { (label, value) ->
            (label.contains("类型") || label.contains("分类") || label.contains("类别") || label.contains("风格")) &&
                MUSIC_TYPE_KEYWORDS.any { kw -> value.contains(kw, ignoreCase = true) }
        }
        val albumLabelHits = labels.count { label ->
            ALBUM_INFOBOX_LABELS.any { key -> label.contains(key) }
        }
        val trackLabelHits = labels.count { label ->
            TRACK_INFOBOX_LABELS.any { key -> label.contains(key) }
        }

        val isMusicInfobox = strongMusicHitCount >= 1 || (hasMusicTypeValue && (albumLabelHits >= 1 || trackLabelHits >= 1))
        if (!isMusicInfobox) return null

        val kind = if (albumLabelHits > trackLabelHits && labels.none { it.contains("原曲") || it.contains("演唱") || it.contains("作曲") }) {
            MusicSearchKind.ALBUM
        } else {
            MusicSearchKind.TRACK
        }

        val jaTitle = findFirstValue(rowPairs, listOf("日文名", "原名", "原曲名", "日文标题"))
        val zhTitle = findFirstValue(rowPairs, listOf("中文名", "译名", "中文标题", "曲名", "名称", "专辑名"))
        val fallbackTitle = cleanToken(infobox.title).ifBlank { cleanToken(pageTitle) }
        val primaryTitle = cleanTrackTitle(jaTitle.ifBlank { zhTitle }.ifBlank { fallbackTitle })
        if (primaryTitle.isBlank()) return null

        val circle = cleanFirstEntity(findFirstValue(rowPairs, listOf("制作方", "社团", "发行", "出品")))
        val artist = circle.ifBlank {
            cleanFirstEntity(findFirstValue(rowPairs, listOf("作曲", "演唱", "编曲", "艺术家")))
        }

        val presets = buildDeduplicatedPresets(
            listOf(
                if (jaTitle.isNotBlank() && artist.isNotBlank()) {
                    MusicQueryPreset("原名+作者", "${cleanTrackTitle(jaTitle)} $artist")
                } else {
                    null
                },
                if (jaTitle.isNotBlank()) MusicQueryPreset("日文原名", cleanTrackTitle(jaTitle)) else null,
                if (zhTitle.isNotBlank() && artist.isNotBlank() && jaTitle.isBlank()) {
                    MusicQueryPreset("名称+作者", "${cleanTrackTitle(zhTitle)} $artist")
                } else {
                    null
                },
                if (zhTitle.isNotBlank() && !zhTitle.equals(jaTitle, ignoreCase = true)) {
                    MusicQueryPreset("中文名", cleanTrackTitle(zhTitle))
                } else {
                    null
                },
                MusicQueryPreset(if (kind == MusicSearchKind.ALBUM) "专辑名" else "曲名", primaryTitle)
            )
        )
        return MusicSearchRequest(
            displayTitle = zhTitle.ifBlank { fallbackTitle }.ifBlank { primaryTitle },
            subtitle = artist.ifBlank { if (jaTitle.isNotBlank() && jaTitle != zhTitle) jaTitle else "" },
            kind = kind,
            presets = presets
        )
    }

    fun extractPlainText(spans: List<WikiInlineSpan>): String {
        if (spans.isEmpty()) return ""
        val sb = StringBuilder()
        for (span in spans) {
            when (span) {
                is WikiInlineSpan.Text -> sb.append(span.text)
                is WikiInlineSpan.Link -> sb.append(span.text)
                is WikiInlineSpan.Ruby -> sb.append(span.base)
                is WikiInlineSpan.Heimu -> sb.append(span.text)
                is WikiInlineSpan.SourceScope -> sb.append(extractPlainText(span.children))
                is WikiInlineSpan.Tooltip -> sb.append(span.text)
                is WikiInlineSpan.KeyCap -> sb.append(span.text)
                is WikiInlineSpan.MathFormula -> sb.append(span.displayText)
                is WikiInlineSpan.FootnoteRef,
                is WikiInlineSpan.SourceBadge,
                is WikiInlineSpan.InlineImage,
                is WikiInlineSpan.SearchAction -> Unit
            }
        }
        return cleanToken(sb.toString())
    }

    private fun extractInfoboxRowText(row: InfoboxRow): String {
        val fromContent = when (val content = row.content) {
            is InfoboxCellContent.Rich -> extractPlainText(content.spans)
            is InfoboxCellContent.GroupedSections -> content.groups
                .flatMap { it.items }
                .map { extractPlainText(it) }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
            is InfoboxCellContent.EndpointChips -> content.endpoints
                .map { it.label.ifBlank { it.target } }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
            is InfoboxCellContent.NestedKeyValues -> content.entries
                .map { extractPlainText(it.valueSpans) }
                .firstOrNull { it.isNotBlank() }
                .orEmpty()
        }
        return fromContent.ifBlank { extractPlainText(row.valueSpans) }
    }

    private fun findFirstCredit(
        fields: List<Pair<String, String>>,
        labelKeywords: List<String>
    ): String {
        for ((rawLabel, rawValue) in fields) {
            val label = normalizeLabel(rawLabel).lowercase()
            if (labelKeywords.any { kw -> label.contains(kw) }) {
                val entity = cleanFirstEntity(rawValue)
                if (entity.isNotBlank()) return entity
            }
        }
        return ""
    }

    private fun findFirstValue(
        fields: List<Pair<String, String>>,
        labelKeywords: List<String>
    ): String {
        for (kw in labelKeywords) {
            for ((label, value) in fields) {
                if (label.contains(kw)) {
                    val cleaned = cleanToken(value)
                    if (cleaned.isNotBlank()) return cleaned
                }
            }
        }
        return ""
    }

    private fun buildDeduplicatedPresets(candidates: List<MusicQueryPreset?>): List<MusicQueryPreset> {
        val seen = LinkedHashSet<String>()
        val result = ArrayList<MusicQueryPreset>()
        for (preset in candidates) {
            if (preset == null) continue
            val q = cleanToken(preset.query)
            if (q.isBlank()) continue
            val key = q.lowercase()
            if (seen.add(key)) {
                result += MusicQueryPreset(label = preset.label, query = q)
            }
        }
        return result
    }

    private fun cleanAlbumHeaderTitle(raw: String): String {
        val cleaned = cleanToken(raw)
        if (cleaned.isBlank()) return ""
        val genericHeaders = setOf("曲目列表", "曲目", "收录曲目", "Disc 1", "Disc 2", "CD 1", "CD 2")
        return if (genericHeaders.any { it.equals(cleaned, ignoreCase = true) }) "" else cleaned
    }

    private fun cleanTrackTitle(raw: String): String =
        cleanToken(raw).replace(TRACK_TITLE_NOISE_REGEX, "").trim()

    private fun cleanFirstEntity(raw: String): String {
        val cleaned = cleanToken(raw)
        if (cleaned.isBlank()) return ""
        return cleaned.split(CREDIT_SPLIT_REGEX)
            .map { cleanToken(it) }
            .firstOrNull { it.isNotBlank() }
            .orEmpty()
    }

    private fun normalizeLabel(raw: String): String =
        cleanToken(raw).trimEnd(':', '：')

    private fun cleanToken(raw: String): String =
        raw.replace('\u00A0', ' ')
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    private fun encodeQuerySegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
