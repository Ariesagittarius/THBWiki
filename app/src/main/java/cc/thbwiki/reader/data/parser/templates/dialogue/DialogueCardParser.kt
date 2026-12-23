package cc.thbwiki.reader.data.parser.templates.dialogue

import cc.thbwiki.reader.data.model.DialogueBubbleStyle
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki HTML Dialogue cards (`.dialogue-card`, `.dialogue-status`, `.dialogue-text`),
 * supporting `模板:简单对话Beta` and `模块:对话表引用` extensions:
 * - `.dialogue-tag` emotion / status badge
 * - `.dialogue-avatar.reverse` horizontally mirrored avatar
 * - `.dialogue-content` bubble variants (`bb-sharp`, `bb-cloud`, `bb-cloudgray`)
 */
object DialogueCardParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock? {
        val isPlayer = el.hasClass("player")
        val statusEl = el.selectFirst(".dialogue-status, .dialogue-text")
        val contentEl = el.selectFirst(".dialogue-content")
        val charEl = el.selectFirst(".dialogue-char")
        val narratorEl = el.selectFirst(".dialogue-narrator")
        val tagEl = el.selectFirst(".dialogue-tag")

        if (contentEl == null && statusEl != null) {
            val cue = statusEl.text().trim()
            if (cue.isBlank()) return null
            return WikiBlock.StageCue(
                text = cue,
                isBgm = cue.startsWith("BGM", ignoreCase = true)
            )
        }

        val avatarBox = el.selectFirst(".dialogue-avatar")
        val avatarImg = avatarBox?.selectFirst("img") ?: el.selectFirst(".dialogue-avatar img")
        val avatarUrl = avatarImg?.let { ctx.extractBestImageUrl(it) }
        val avatarFallback = el.selectFirst(".dialogue-avatar .noavatar")?.text()?.trim().orEmpty()
        val avatarReversed = (avatarBox?.hasClass("reverse") == true) ||
            (avatarImg?.hasClass("reverse") == true) ||
            el.hasClass("avatar-reverse")

        val isNarrator = narratorEl != null && charEl == null
        val speaker = (charEl ?: narratorEl)?.text()?.trim().orEmpty()
        val tag = tagEl?.text()?.trim().orEmpty()
        val bubbleStyle = detectBubbleStyle(contentEl, el)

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
            sceneImage = sceneImg,
            tag = tag,
            avatarReversed = avatarReversed,
            bubbleStyle = bubbleStyle
        )
    }

    private fun detectBubbleStyle(contentEl: Element?, cardEl: Element): DialogueBubbleStyle {
        val candidates = listOfNotNull(contentEl, cardEl)
        for (el in candidates) {
            val lowerClasses = el.classNames().map { it.lowercase() }.toSet()
            when {
                "bb-sharp" in lowerClasses || "bbsharp" in lowerClasses -> return DialogueBubbleStyle.SHARP
                "bb-cloudgray" in lowerClasses || "bbcloudgray" in lowerClasses || "bb-cloud-gray" in lowerClasses ->
                    return DialogueBubbleStyle.CLOUD_GRAY
                "bb-cloud" in lowerClasses || "bbcloud" in lowerClasses -> return DialogueBubbleStyle.CLOUD
            }
        }
        return DialogueBubbleStyle.NORMAL
    }
}
