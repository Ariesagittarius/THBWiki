package cc.thbwiki.reader.data.parser.templates

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.ListItemNode
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.booth.BoothListTableHandler
import cc.thbwiki.reader.data.parser.templates.infobox.InfoboxTableHandler
import cc.thbwiki.reader.data.parser.templates.lyrics.LyricsTableHandler
import cc.thbwiki.reader.data.parser.templates.mediacard.MediaShowcaseTableHandler
import cc.thbwiki.reader.data.parser.templates.musicroom.MusicRoomTableHandler
import cc.thbwiki.reader.data.parser.templates.pager.PagePagerTableHandler
import cc.thbwiki.reader.data.parser.templates.quote.QuoteTableHandler
import cc.thbwiki.reader.data.parser.templates.skill.SkillInfoTableHandler
import cc.thbwiki.reader.data.parser.templates.store.StoreLinksTableHandler
import cc.thbwiki.reader.data.parser.templates.sysreq.SystemReqTableHandler
import cc.thbwiki.reader.data.parser.templates.thd2.Thd2HeroTableHandler
import cc.thbwiki.reader.data.parser.templates.thd2.Thd2SkillBuildTableHandler
import cc.thbwiki.reader.data.parser.templates.thd2.Thd2SkillTableHandler
import cc.thbwiki.reader.data.parser.templates.thd2.Thd2TalentTreeTableHandler
import cc.thbwiki.reader.data.parser.templates.trackinfo.LyricsTrackInfoTableHandler
import cc.thbwiki.reader.data.parser.templates.tracklist.AlbumTracklistTableHandler
import cc.thbwiki.reader.data.parser.templates.translationtable.TranslationTableTableHandler
import cc.thbwiki.reader.data.parser.templates.tt.TranslationTableHandler
import cc.thbwiki.reader.data.parser.templates.volumeinfo.VolumeInfoTableHandler
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node

/**
 * Shared low-level HTML parsing primitives provided by WikiHtmlParser to template handlers,
 * avoiding duplicate DOM/URL/inline-span logic across decoupled template modules.
 */
interface TemplateParseContext {
    fun parseInlineNodes(nodes: List<Node>): List<WikiInlineSpan>
    fun trimLeadingTrailingBlankLines(spans: List<WikiInlineSpan>): List<WikiInlineSpan>
    fun extractBestImageUrl(img: Element): String?
    fun deriveFullImageUrl(url: String): String
    fun extractWikiTarget(anchor: Element): String?
    fun normalizeUrl(raw: String): String
    fun extractLinePreservingText(el: Element): String
    fun cleanMusicRoomComment(raw: String): String
    fun parseAllContentImagesIn(el: Element): List<GalleryImage>
    fun parseListElement(listEl: Element): List<ListItemNode>
    fun parseContainerBlocks(container: Element): List<WikiBlock>
}

/**
 * Contract for a self-contained THBWiki template family parser.
 * Handlers are evaluated in descending [priority] order; the first handler that both
 * [matches] and returns a non-null [WikiBlock] wins. Unmatched tables fall back cleanly
 * to the lossless generic DataTable parser.
 */
interface TableTemplateHandler {
    val id: String
    val priority: Int
    fun matches(table: Element, trs: List<Element>): Boolean
    fun parse(table: Element, trs: List<Element>, ctx: TemplateParseContext): WikiBlock?
}

/**
 * Central priority-ordered registry of THBWiki table template handlers.
 */
object TemplateParserRegistry {
    private val tableHandlers: List<TableTemplateHandler> = listOf(
        MusicRoomTableHandler,
        PagePagerTableHandler,
        TranslationTableHandler,
        LyricsTrackInfoTableHandler,
        AlbumTracklistTableHandler,
        LyricsTableHandler,
        QuoteTableHandler,
        VolumeInfoTableHandler,
        StoreLinksTableHandler,
        BoothListTableHandler,
        SystemReqTableHandler,
        Thd2HeroTableHandler,
        Thd2SkillTableHandler,
        Thd2TalentTreeTableHandler,
        Thd2SkillBuildTableHandler,
        SkillInfoTableHandler,
        TranslationTableTableHandler,
        MediaShowcaseTableHandler,
        InfoboxTableHandler
    ).sortedByDescending { it.priority }

    fun registeredIds(): List<String> = tableHandlers.map { it.id }

    fun dispatchTable(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock? {
        for (handler in tableHandlers) {
            if (handler.matches(table, trs)) {
                handler.parse(table, trs, ctx)?.let { return it }
            }
        }
        return null
    }
}
