package cc.thbwiki.reader.data.parser.templates.dialogue

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki HTML Dialogue cards (`.dialogue-card`, `.dialogue-status`, `.dialogue-text`).
 */
object DialogueCardParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock? {
        val isPlayer = el.hasClass("player")
        val statusEl = el.selectFirst(".dialogue-status, .dialogue-text")
        val contentEl = el.selectFirst(".dialogue-content")
        val charEl = el.selectFirst(".dialogue-char")
        val narratorEl = el.selectFirst(".dialogue-narrator")

        if (contentEl == null && statusEl != null) {
            val cue = statusEl.text().trim()
            if (cue.isBlank()) return null
            return WikiBlock.StageCue(
                text = cue,
                isBgm = cue.startsWith("BGM", ignoreCase = true)
            )
        }

        val avatarImg = el.selectFirst(".dialogue-avatar img")
        val avatarUrl = avatarImg?.let { ctx.extractBestImageUrl(it) }
        val avatarFallback = el.selectFirst(".dialogue-avatar .noavatar")?.text()?.trim().orEmpty()

        val isNarrator = narratorEl != null && charEl == null
        val speaker = (charEl ?: narratorEl)?.text()?.trim().orEmpty()

        val targetContent = contentEl ?: el
        val sceneImgEl = targetContent.selectFirst("img")
        val sceneImg = sceneImgEl?.let { img ->
            ctx.extractBestImageUrl(img)?.let { url ->
                GalleryImage(
                    thumbnailUrl = url,
                    fullUrl = ctx.deriveFullImageUrl(url),
                    caption = targetContent.text().trim()
                )
            }
        }
        val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(targetContent.childNodes()))
        if (spans.isEmpty() && sceneImg == null) return null

        return WikiBlock.DialogueTurn(
            speaker = speaker,
            isPlayer = isPlayer,
            isNarrator = isNarrator,
            avatarUrl = avatarUrl,
            avatarFallback = avatarFallback.ifBlank { speaker.take(1) },
            spans = spans,
            sceneImage = sceneImg
        )
    }
}
