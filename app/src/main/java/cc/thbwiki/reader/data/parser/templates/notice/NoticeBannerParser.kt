package cc.thbwiki.reader.data.parser.templates.notice

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki notice/message banners (`page-content-header`, `ambox`, `mbox`, `ombox`, `tmbox`, `notice`).
 */
object NoticeBannerParser {

    fun isNoticeTable(table: Element): Boolean =
        table.hasClass("ambox") || table.hasClass("mbox") || table.hasClass("ombox") || table.hasClass("tmbox")

    fun isNoticeContainer(el: Element): Boolean =
        el.hasClass("page-content-header") ||
            el.hasClass("ambox") ||
            el.hasClass("mbox") ||
            el.hasClass("notice")

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.Callout? {
        val textContainer = el.selectFirst(".mbox-text") ?: el
        val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(textContainer.childNodes()))
        val plainText = textContainer.text().trim()
        if (spans.isEmpty() && plainText.isBlank()) return null

        val cls = el.className().lowercase()
        val rawAttrTitle = el.attr("title").trim()
        val imgEl = el.selectFirst(".mbox-image img, img")
        val iconUrl = imgEl?.let { ctx.extractBestImageUrl(it) }

        val tone = when {
            cls.contains("robot") || plainText.contains("人工智能") -> "ai"
            cls.contains("delete") || cls.contains("speedy") || cls.contains("ambox-content") -> "warning"
            cls.contains("ambox-notice") || plainText.contains("尚未完工") || plainText.contains("施工") || plainText.contains("完善") -> "construction"
            cls.contains("music") || rawAttrTitle.contains("曲") || plainText.contains("音乐") -> "music"
            cls.contains("soft-type") || rawAttrTitle.contains("游戏") || plainText.contains("游戏") -> "game"
            cls.contains("book") || plainText.contains("书籍") || plainText.contains("出版物") -> "book"
            else -> "info"
        }

        val bannerTitle = when {
            rawAttrTitle.isNotBlank() -> rawAttrTitle
            tone == "ai" -> "AI 辅助提示"
            tone == "construction" -> "词条完善中"
            tone == "warning" -> "编辑提示"
            else -> "词条提示"
        }

        return WikiBlock.Callout(
            title = bannerTitle,
            text = plainText,
            spans = spans,
            tone = tone,
            iconUrl = iconUrl
        )
    }
}
