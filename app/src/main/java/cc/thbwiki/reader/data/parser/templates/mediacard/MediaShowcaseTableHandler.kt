package cc.thbwiki.reader.data.parser.templates.mediacard

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TableTemplateHandler
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled handler for THBWiki Spell Card / Media Showcase templates:
 * 1. Bilingual Spell Card Header Bar (`<table class="wikitable">` single row with `.jah1` + `.zhh1`)
 * 2. Media + Side Description Showcase Table (`<table id="萃梦想1">` with `.thumb`/`.multi-image`
 *    in one cell and editorial commentary in the adjacent `<td>`), verified against
 *    `https://thwiki.cc/api.php?action=parse&page=东方萃梦想/雾雨魔理沙&section=2`.
 */
object MediaShowcaseTableHandler : TableTemplateHandler {
    override val id: String = "media_showcase"
    override val priority: Int = 60

    override fun matches(table: Element, trs: List<Element>): Boolean {
        if (trs.size != 1) return false
        val tr = trs.first()

        // Pattern A: Bilingual JA/ZH title banner (<th class="jah1"> ... <th class="zhh1">)
        if (tr.selectFirst("> th.jah1") != null && tr.selectFirst("> th.zhh1") != null) {
            return true
        }

        // Pattern B: Unclassed 1-row 2-cell media + side-commentary showcase table.
        // Guard against full-article borderless 2-column layout tables (e.g. 东方求闻史纪 /
        // 东方求闻口授 book spreads), which embed nested stat tables or multi-paragraph prose
        // and must fall through to WikiHtmlParser's borderless layout unwrapper instead.
        val cls = table.className().lowercase()
        if (cls.isBlank()) {
            val tds = tr.select("> td")
            if (tds.size == 2) {
                val leftHasMedia = tds[0].selectFirst(".thumb, .multi-image, img") != null
                val rightHasMedia = tds[1].selectFirst(".thumb, .multi-image, img") != null
                val descTd = when {
                    leftHasMedia && !rightHasMedia -> tds[1]
                    rightHasMedia && !leftHasMedia -> tds[0]
                    else -> null
                }
                if (descTd != null) {
                    val descText = descTd.text().trim()
                    val isFullArticleLayout =
                        descTd.selectFirst("table, h2, h3, h4, ul, ol") != null ||
                        descTd.select("p").size >= 3 ||
                        descText.length > 450 ||
                        (table.attr("border") == "0" && table.attr("style").contains("100%"))
                    if (descText.isNotBlank() && !isFullArticleLayout) return true
                }
            }
        }
        return false
    }

    override fun parse(
        table: Element,
        trs: List<Element>,
        ctx: TemplateParseContext
    ): WikiBlock? {
        val tr = trs.firstOrNull() ?: return null

        // Pattern A: Bilingual JA/ZH header bar
        val jaEl = tr.selectFirst("> th.jah1")
        val zhEl = tr.selectFirst("> th.zhh1")
        if (jaEl != null && zhEl != null) {
            val jaSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(jaEl.childNodes()))
            val zhSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(zhEl.childNodes()))
            if (jaSpans.isNotEmpty() || zhSpans.isNotEmpty()) {
                return WikiBlock.BilingualBanner(
                    jaSpans = jaSpans,
                    zhSpans = zhSpans
                )
            }
            return null
        }

        // Pattern B: Media + side commentary card
        val tds = tr.select("> td")
        if (tds.size != 2) return null
        val leftHasMedia = tds[0].selectFirst(".thumb, .multi-image, img") != null
        val mediaTd = if (leftHasMedia) tds[0] else tds[1]
        val descTd = if (leftHasMedia) tds[1] else tds[0]

        val images = extractShowcaseImages(mediaTd, ctx)
        val captionSpans = mediaTd.selectFirst(".multi-image-footer, .thumbcaption")?.let { cap ->
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cap.childNodes()))
        }.orEmpty()
        val descriptionSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(descTd.childNodes()))

        if (images.isEmpty() && descriptionSpans.isEmpty()) return null
        return WikiBlock.MediaShowcase(
            images = images,
            captionSpans = captionSpans,
            descriptionSpans = descriptionSpans
        )
    }

    private fun extractShowcaseImages(mediaTd: Element, ctx: TemplateParseContext): List<GalleryImage> {
        val out = mutableListOf<GalleryImage>()
        val captionFallback = mediaTd.selectFirst(".multi-image-footer, .thumbcaption")?.text()?.trim().orEmpty()
        mediaTd.select("img").forEach { img ->
            val src = ctx.extractBestImageUrl(img) ?: return@forEach
            val w = img.attr("width").toIntOrNull() ?: 999
            val h = img.attr("height").toIntOrNull() ?: 999
            if (w <= 20 && h <= 20) return@forEach
            val itemCap = img.parents().firstOrNull { it.hasClass("multi-image-item") }
                ?.selectFirst(".thumbcaption")?.text()?.trim().orEmpty()
            val cap = itemCap.ifBlank { captionFallback }.ifBlank { img.attr("alt").trim() }
            out += GalleryImage(
                thumbnailUrl = src,
                fullUrl = ctx.deriveFullImageUrl(src),
                caption = cap
            )
        }
        return out
    }
}
