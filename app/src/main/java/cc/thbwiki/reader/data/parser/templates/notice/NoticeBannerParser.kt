package cc.thbwiki.reader.data.parser.templates.notice

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled dual-channel parser for THBWiki notice/message banners:
 * - **Pass 1 (Contract-first)**: `.template-notice`, `.template-info`, `.template-fmbox`,
 *   `.template-page-header`, `.template-spoiler`, `[data-thb-block="callout"]`, `data-thb-page-type`.
 * - **Pass 2 (Legacy classes)**: `page-content-header`, `ambox`, `mbox`, `ombox`, `tmbox`,
 *   `fmbox`, `common-box` (`模板:Info` / `模板:扫图模板`), `notice`.
 *
 * Properly classifies `模板:限制头部` (`类型=danger` / `.danger` / red restricted warning) as
 * `tone = "danger"` so adult/restricted content banners display high-visibility error styling.
 */
object NoticeBannerParser {

    fun isNoticeTable(table: Element): Boolean =
        TemplateContract.blockType(table) == "callout" ||
            TemplateContract.hasAnyClass(
                table,
                TemplateContract.CLASS_NOTICE,
                TemplateContract.CLASS_INFO,
                TemplateContract.CLASS_FMBOX,
                "ambox",
                "mbox",
                "ombox",
                "tmbox",
                "fmbox",
                "common-box"
            )

    fun isNoticeContainer(el: Element): Boolean =
        TemplateContract.blockType(el) == "callout" ||
            TemplateContract.hasAnyClass(
                el,
                TemplateContract.CLASS_NOTICE,
                TemplateContract.CLASS_INFO,
                TemplateContract.CLASS_FMBOX,
                TemplateContract.CLASS_PAGE_HEADER,
                TemplateContract.CLASS_SPOILER,
                "page-content-header",
                "ambox",
                "mbox",
                "fmbox",
                "common-box",
                "notice"
            )

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.Callout? {
        val textContainer = findNoticeTextElement(el)
        val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(textContainer.childNodes()))
        val plainText = textContainer.text().trim()
        if (spans.isEmpty() && plainText.isBlank()) return null

        val cls = el.className().lowercase()
        val pageType = el.attr(TemplateContract.ATTR_PAGE_TYPE).trim().lowercase()
        val variant = TemplateContract.variant(el)
        val rawAttrTitle = el.attr("title").trim()
        val imgEl = el.selectFirst(".mbox-image img, img")
        val iconUrl = imgEl?.let { ctx.extractBestImageUrl(it) }

        val tone = when {
            variant == "danger" ||
                pageType == "danger" ||
                el.hasClass("danger") ||
                cls.contains("fmbox-warning") ||
                cls.contains("ambox-serious") ||
                cls.contains("spoiler") ||
                el.hasClass(TemplateContract.CLASS_SPOILER) ||
                plainText.contains("受限制内容") ||
                plainText.contains("未必适合所有读者") -> "danger"
            variant == "ai" || pageType == "robot" || cls.contains("robot") || plainText.contains("人工智能") -> "ai"
            variant == "warning" || cls.contains("delete") || cls.contains("speedy") || cls.contains("ambox-content") -> "warning"
            variant == "construction" || cls.contains("ambox-notice") || plainText.contains("尚未完工") || plainText.contains("施工") || plainText.contains("完善") -> "construction"
            pageType.contains("music") || cls.contains("music") || rawAttrTitle.contains("曲") || plainText.contains("音乐") -> "music"
            pageType.contains("soft") || pageType.contains("game") || cls.contains("soft-type") || rawAttrTitle.contains("游戏") || plainText.contains("游戏") -> "game"
            pageType.contains("book") || cls.contains("book") || plainText.contains("书籍") || plainText.contains("出版物") -> "book"
            else -> "info"
        }

        val bannerTitle = when {
            rawAttrTitle.isNotBlank() -> rawAttrTitle
            tone == "danger" && (cls.contains("spoiler") || el.hasClass(TemplateContract.CLASS_SPOILER) || plainText.contains("剧透")) -> "剧透警示"
            tone == "danger" -> "内容限制警示"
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

    private fun findNoticeTextElement(el: Element): Element {
        el.selectFirst(".${TemplateContract.CLASS_NOTICE_TEXT}, .mbox-text, [${TemplateContract.ATTR_SLOT}=\"body\"]")
            ?.let { return it }
        // `模板:Info` (`table.common-box`) places icon in td[0] and body text in td[1]
        if (el.tagName().equals("table", ignoreCase = true)) {
            val cells = el.select("> tbody > tr > td, > tr > td")
            val textCell = cells.firstOrNull { td ->
                td.text().trim().isNotEmpty()
            }
            if (textCell != null) return textCell
        }
        return el
    }
}
