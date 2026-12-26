package cc.thbwiki.reader.data.parser.templates.multiimage

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki `模板:并列图像` (`<div class="multi-image">`),
 * preserving side-by-side image comparisons, header, per-image captions, and footer.
 */
object MultiImageParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.MultiImageRow? {
        val header = el.selectFirst(".multi-image-header")?.text()?.trim().orEmpty()
        val footer = el.selectFirst(".multi-image-footer")?.text()?.trim().orEmpty()
        val items = el.select(".multi-image-item").mapNotNull { item ->
            val img = item.selectFirst("img") ?: return@mapNotNull null
            val thumbUrl = ctx.extractBestImageUrl(img) ?: return@mapNotNull null
            val caption = item.selectFirst(".thumbcaption, figcaption, .multi-image-caption")?.text()?.trim().orEmpty()
                .ifBlank { img.attr("alt").trim() }
            GalleryImage(
                thumbnailUrl = thumbUrl,
                fullUrl = ctx.deriveFullImageUrl(thumbUrl),
                caption = caption,
                contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
            )
        }
        if (items.isEmpty()) return null
        return WikiBlock.MultiImageRow(
            header = header,
            items = items,
            footer = footer
        )
    }
}
