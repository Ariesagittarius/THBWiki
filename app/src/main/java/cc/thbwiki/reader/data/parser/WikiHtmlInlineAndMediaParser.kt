package cc.thbwiki.reader.data.parser

import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import cc.thbwiki.reader.data.parser.templates.math.MathFormulaParser
import cc.thbwiki.reader.data.parser.templates.quote.QuoteTemplateParser
import cc.thbwiki.reader.data.parser.templates.source.SourceCitationParser
import cc.thbwiki.reader.data.parser.templates.style.CssInlineStyleParser
import cc.thbwiki.reader.data.parser.templates.style.ParsedInlineCss
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Leaf parser module for inline rich-text span trees, image/media extraction & sizing heuristics,
 * internal wiki link resolution, and line-preserving text cleanup.
 * Has zero dependency on [WikiHtmlParser], keeping the parser dependency graph strictly acyclic.
 */
internal object WikiHtmlInlineAndMediaParser {

    private val heimuCounter = AtomicInteger(0)

    fun extractLinePreservingText(el: Element): String {
        val sb = StringBuilder()
        fun walk(node: Node) {
            when (node) {
                is TextNode -> sb.append(node.wholeText)
                is Element -> {
                    val t = node.tagName().lowercase()
                    if (t == "br") {
                        sb.append('\n')
                    } else {
                        if (t == "p" && sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
                        node.childNodes().forEach(::walk)
                        if (t == "p" && !sb.endsWith("\n")) sb.append('\n')
                    }
                }
            }
        }
        walk(el)
        return sb.toString()
    }

    fun cleanMusicRoomComment(raw: String): String {
        val lines = raw.replace("\r\n", "\n")
            .split('\n')
            .map { line ->
                line.trimStart(' ', '\t', '\u00A0', '\u3000')
                    .trimEnd(' ', '\t', '\u00A0', '\u3000')
                    .replace(Regex("[ \\t\\u00A0\\u3000]{3,}"), "  ")
            }
        val collapsed = mutableListOf<String>()
        var lastBlank = true
        for (line in lines) {
            if (line.isBlank()) {
                if (!lastBlank) {
                    collapsed += ""
                    lastBlank = true
                }
            } else {
                collapsed += line
                lastBlank = false
            }
        }
        while (collapsed.isNotEmpty() && collapsed.last().isBlank()) {
            collapsed.removeAt(collapsed.lastIndex)
        }
        return collapsed.joinToString("\n")
    }

    fun extractImageDimensions(img: Element): Pair<Int?, Int?> {
        val w = img.attr("width").toIntOrNull()?.takeIf { it > 0 }
            ?: img.attr("data-file-width").toIntOrNull()?.takeIf { it > 0 }
        val h = img.attr("height").toIntOrNull()?.takeIf { it > 0 }
            ?: img.attr("data-file-height").toIntOrNull()?.takeIf { it > 0 }
        return w to h
    }

    /**
     * Identifies semantic inline icons/avatars (such as THBWiki's `img.useravatar`, achievement badges,
     * template notice icons under `static.thbwiki.cc/template/`, and icons embedded inside a text-bearing
     * `<a>` link) that often omit HTML `width`/`height` attributes and must NEVER be promoted into
     * standalone full-width `WikiBlock.ImageFigure` cards.
     */
    fun isAlwaysInlineSemanticImage(img: Element): Boolean {
        if (img.hasClass("useravatar") ||
            img.hasClass("avatar") ||
            img.hasClass("emoji") ||
            img.hasClass("smiley") ||
            img.hasClass("inline-icon")
        ) {
            return true
        }
        val rawSrc = (img.attr("src").ifBlank { img.attr("data-src") }).lowercase()
        if (rawSrc.contains("avatar.thbwiki.cc/") ||
            rawSrc.contains("/avatars/thwikicc_wiki_") ||
            rawSrc.contains("static.thbwiki.cc/template/")
        ) {
            return true
        }
        if (img.closest("a.achievtitle, .achievtitle, .user-achieve-title") != null) {
            return true
        }
        val parentA = img.parent()
        if (parentA != null && parentA.tagName().equals("a", ignoreCase = true) && parentA.text().isNotBlank()) {
            return true
        }
        return false
    }

    fun isInlineSizedImage(img: Element): Boolean {
        if (QuoteTemplateParser.isDecorativeQuoteImage(img)) return false
        if (isAlwaysInlineSemanticImage(img)) return true
        val (w, h) = extractImageDimensions(img)
        return when {
            w != null && h != null -> h <= 64 && w <= 160
            h != null -> h <= 64
            w != null -> w <= 96
            else -> false
        }
    }

    fun shouldRenderInlineImage(img: Element, mixedWithText: Boolean): Boolean {
        if (QuoteTemplateParser.isDecorativeQuoteImage(img)) return false
        if (isInlineSizedImage(img)) return true
        if (!mixedWithText) return false
        val (w, h) = extractImageDimensions(img)
        return (h != null && h <= 120) || (w != null && w <= 160)
    }

    fun buildGalleryImage(img: Element): GalleryImage? {
        val src = extractBestImageUrl(img) ?: return null
        val (w, h) = extractImageDimensions(img)
        return GalleryImage(
            thumbnailUrl = src,
            fullUrl = deriveFullImageUrl(src),
            caption = img.attr("alt").trim(),
            widthPx = w,
            heightPx = h,
            contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
        )
    }

    fun buildInlineImageSpan(img: Element, linkTarget: String? = null): WikiInlineSpan.InlineImage? {
        val src = extractBestImageUrl(img) ?: return null
        val (rawW, rawH) = extractImageDimensions(img)
        val isSemanticInline = isAlwaysInlineSemanticImage(img)
        val w = rawW ?: if (isSemanticInline) 20 else null
        val h = rawH ?: if (isSemanticInline) 20 else null
        return WikiInlineSpan.InlineImage(
            url = src,
            fullUrl = deriveFullImageUrl(src),
            alt = img.attr("alt").trim(),
            widthPx = w,
            heightPx = h,
            linkTarget = linkTarget,
            contentRating = ThbContentRatingHtmlPreprocessor.extractContentRating(img)
        )
    }

    fun parseAllContentImagesIn(el: Element): List<GalleryImage> {
        return el.select("img").mapNotNull { img ->
            if (QuoteTemplateParser.isDecorativeQuoteImage(img)) return@mapNotNull null
            if (isAlwaysInlineSemanticImage(img)) return@mapNotNull null
            val (w, h) = extractImageDimensions(img)
            // Only skip tiny square UI icons (<= 18x18), preserving slender standing character sprites (e.g. 20x40, 22x40)
            if (w != null && h != null && w <= 18 && h <= 18) return@mapNotNull null
            if (w != null && h == null && w in 1..18) return@mapNotNull null
            buildGalleryImage(img)
        }
    }

    private data class InlineStyleState(
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strike: Boolean = false,
        val code: Boolean = false,
        val large: Boolean = false,
        val small: Boolean = false,
        val superscript: Boolean = false,
        val subscript: Boolean = false,
        val colorHex: String? = null,
        val fontScale: Float = 1f,
        val backgroundColorHex: String? = null,
        val shadowColorHex: String? = null,
        val shadowBlurDp: Float = 0f
    ) {
        fun mergeCss(css: ParsedInlineCss): InlineStyleState {
            if (css.isEmpty) return this
            return copy(
                bold = css.bold ?: bold,
                italic = css.italic ?: italic,
                underline = css.underline ?: underline,
                strike = css.strikethrough ?: strike,
                colorHex = css.colorHex ?: colorHex,
                fontScale = css.fontScale ?: fontScale,
                backgroundColorHex = css.backgroundColorHex ?: backgroundColorHex,
                shadowColorHex = css.shadowColorHex ?: shadowColorHex,
                shadowBlurDp = if (css.shadowColorHex != null) css.shadowBlurDp else shadowBlurDp
            )
        }
    }

    fun parseHeadingTitleSpans(
        titleNode: Element,
        templateContext: TemplateParseContext
    ): List<WikiInlineSpan> {
        val initialCss = CssInlineStyleParser.parse(titleNode)
        val spans = trimLeadingTrailingBlankLines(
            parseInlineNodes(
                nodes = titleNode.childNodes(),
                templateContext = templateContext,
                mixedWithText = true,
                initialCss = initialCss
            )
        )
        val hasRichStyling = spans.any { span ->
            when (span) {
                is WikiInlineSpan.Text ->
                    span.colorHex != null ||
                        span.shadowColorHex != null ||
                        span.backgroundColorHex != null ||
                        span.strikethrough ||
                        span.italic ||
                        span.underline ||
                        span.code ||
                        span.superscript ||
                        span.subscript ||
                        abs(span.fontScale - 1f) > 0.04f
                is WikiInlineSpan.Link,
                is WikiInlineSpan.Ruby,
                is WikiInlineSpan.Heimu,
                is WikiInlineSpan.MathFormula,
                is WikiInlineSpan.InlineImage -> true
                else -> false
            }
        }
        return if (hasRichStyling) spans else emptyList()
    }

    fun parseInlineNodes(
        nodes: List<Node>,
        templateContext: TemplateParseContext,
        mixedWithText: Boolean = false,
        initialCss: ParsedInlineCss = ParsedInlineCss.EMPTY
    ): List<WikiInlineSpan> = parseInlineNodesInternal(
        nodes = nodes,
        templateContext = templateContext,
        state = InlineStyleState().mergeCss(initialCss),
        mixedWithText = mixedWithText
    )

    private fun parseInlineNodesInternal(
        nodes: List<Node>,
        templateContext: TemplateParseContext,
        state: InlineStyleState,
        mixedWithText: Boolean = false
    ): List<WikiInlineSpan> {
        val out = mutableListOf<WikiInlineSpan>()
        fun makeText(t: String, s: InlineStyleState = state) = WikiInlineSpan.Text(
            text = t,
            bold = s.bold,
            italic = s.italic,
            underline = s.underline,
            strikethrough = s.strike,
            code = s.code,
            large = s.large,
            small = s.small,
            superscript = s.superscript,
            subscript = s.subscript,
            colorHex = s.colorHex,
            fontScale = s.fontScale,
            backgroundColorHex = s.backgroundColorHex,
            shadowColorHex = s.shadowColorHex,
            shadowBlurDp = s.shadowBlurDp
        )
        for (node in nodes) {
            when (node) {
                is TextNode -> {
                    val txt = node.text()
                    if (txt.isNotEmpty()) {
                        if (txt.contains("<a ", ignoreCase = true) && txt.contains("href=", ignoreCase = true)) {
                            val rawAnchorRegex = Regex(
                                """<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""",
                                setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
                            )
                            var cursor = 0
                            val matches = rawAnchorRegex.findAll(txt).toList()
                            if (matches.isNotEmpty()) {
                                matches.forEach { m ->
                                    if (m.range.first > cursor) {
                                        val before = txt.substring(cursor, m.range.first)
                                        if (before.isNotEmpty()) out += makeText(before)
                                    }
                                    val url = m.groupValues[1].trim()
                                    val innerRaw = m.groupValues[2].replace(Regex("<[^>]+>"), "").trim()
                                    val cleanLabel = if (innerRaw.isBlank() || innerRaw.all { it in ",.;、，。" }) {
                                        val lower = url.lowercase()
                                        when {
                                            "nicovideo.jp" in lower -> {
                                                val smId = Regex("(sm\\d+|nm\\d+|so\\d+)", RegexOption.IGNORE_CASE)
                                                    .find(url)?.value
                                                if (smId != null) "NicoNico · $smId" else "NicoNico 试听"
                                            }
                                            "bilibili.com" in lower -> "哔哩哔哩"
                                            "youtube.com" in lower || "youtu.be" in lower -> "YouTube"
                                            "soundcloud.com" in lower -> "SoundCloud"
                                            else -> url.removePrefix("https://").removePrefix("http://")
                                                .substringBefore("/").ifBlank { "外部链接" }
                                        }
                                    } else innerRaw
                                    out += WikiInlineSpan.Link(
                                        text = cleanLabel,
                                        targetPage = url,
                                        isExternal = true,
                                        bold = state.bold,
                                        italic = state.italic,
                                        underline = state.underline,
                                        strikethrough = state.strike,
                                        fontScale = state.fontScale,
                                        colorHex = state.colorHex,
                                        shadowColorHex = state.shadowColorHex,
                                        shadowBlurDp = state.shadowBlurDp
                                    )
                                    cursor = m.range.last + 1
                                }
                                if (cursor < txt.length) {
                                    val tail = txt.substring(cursor)
                                    if (tail.isNotEmpty()) out += makeText(tail)
                                }
                            } else {
                                out += makeText(txt)
                            }
                        } else {
                            out += makeText(txt)
                        }
                    }
                }

                is Element -> {
                    val tag = node.tagName().lowercase()
                    val css = CssInlineStyleParser.parse(node)
                    val next = state.mergeCss(css)
                    when {
                        tag == "br" -> out += WikiInlineSpan.Text("\n")
                        tag == "b" || tag == "strong" -> {
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(bold = true), mixedWithText)
                        }
                        tag == "i" && node.hasClass("touhou98") -> {
                            val glyph = node.text().trim().ifBlank { node.attr("title").trim() }
                            if (glyph.isNotEmpty()) {
                                out += WikiInlineSpan.KeyCap(glyph)
                            }
                        }
                        tag == "i" || tag == "em" -> {
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(italic = true), mixedWithText)
                        }
                        tag == "u" || tag == "ins" -> {
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(underline = true), mixedWithText)
                        }
                        tag == "big" -> {
                            val scaled = (next.fontScale * 1.18f).coerceAtMost(1.65f)
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(large = true, small = false, fontScale = scaled), mixedWithText)
                        }
                        tag == "small" -> {
                            val scaled = (next.fontScale * 0.85f).coerceAtLeast(0.68f)
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(large = false, small = true, fontScale = scaled), mixedWithText)
                        }
                        tag == "del" || tag == "s" -> {
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(strike = true), mixedWithText)
                        }
                        tag == "code" -> {
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(code = true), mixedWithText)
                        }
                        tag == "kbd" || node.hasClass("keyboard-key") -> {
                            val keyText = node.text().trim()
                            if (keyText.isNotEmpty()) {
                                out += WikiInlineSpan.KeyCap(keyText)
                            }
                        }
                        node.hasClass(TemplateContract.CLASS_GAME_INPUT) -> {
                            if (node.selectFirst("kbd, .keyboard-key, img") != null) {
                                out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(bold = true), mixedWithText = true)
                            } else {
                                val inputText = node.text().trim()
                                if (inputText.isNotEmpty()) {
                                    out += WikiInlineSpan.KeyCap(inputText)
                                }
                            }
                        }
                        (
                            TemplateContract.hasAnyClass(
                                node,
                                TemplateContract.CLASS_INLINE_BADGE,
                                TemplateContract.CLASS_STATUS_BADGE
                            ) || node.hasClass("languageicon")
                            ) && node.selectFirst("a[href]") == null -> {
                            val badgeText = node.text().trim().removePrefix("(").removeSuffix(")")
                                .removePrefix("（").removeSuffix("）").trim()
                            if (badgeText.isNotEmpty() && badgeText.length <= 24) {
                                out += WikiInlineSpan.KeyCap(badgeText)
                            } else if (badgeText.isNotEmpty()) {
                                out += makeText(badgeText, next)
                            }
                        }
                        node.hasClass("smj-container") -> {
                            MathFormulaParser.parse(node)?.let { out += it }
                        }
                        node.hasClass("heimu") ||
                            node.hasClass("colormu") ||
                            node.hasClass(TemplateContract.CLASS_HEIMU) ||
                            (tag == "span" && node.hasClass("inside")) -> {
                            val txt = node.text().trim()
                            if (txt.isNotEmpty()) {
                                val seq = heimuCounter.incrementAndGet()
                                out += WikiInlineSpan.Heimu(
                                    id = "heimu_$seq",
                                    text = txt,
                                    hint = node.attr("title").ifBlank { "你知道的太多了" }
                                )
                            }
                        }
                        node.hasClass("thcsearchlinks") || node.hasClass(TemplateContract.CLASS_SEARCH_LINK) -> {
                            val anchor = node.selectFirst("a[href]")
                            val rawHref = anchor?.attr("href")?.trim().orEmpty()
                            val resolvedHref = rawHref.takeIf { it.isNotBlank() }
                                ?.let { ThbWikiSiteConfig.resolveSiteUrl(it) ?: it }
                                .orEmpty()
                            if (resolvedHref.startsWith("http://", ignoreCase = true) ||
                                resolvedHref.startsWith("https://", ignoreCase = true)
                            ) {
                                val rawLabel = anchor?.text()?.trim().orEmpty()
                                    .ifBlank { node.attr(TemplateContract.ATTR_LABEL).trim() }
                                    .ifBlank { anchor?.attr("aria-label")?.trim().orEmpty() }
                                    .ifBlank { anchor?.attr("title")?.trim().orEmpty() }
                                    .ifBlank { anchor?.selectFirst("[title]")?.attr("title")?.trim().orEmpty() }
                                val isSimilar = rawLabel.contains("相似") ||
                                    node.attr(TemplateContract.ATTR_VARIANT).equals("similar", ignoreCase = true) ||
                                    node.closest("td")?.hasClass("title") == true
                                val finalLabel = rawLabel.ifBlank {
                                    if (isSimilar) "搜索相似同人曲" else "流通检索"
                                }
                                out += WikiInlineSpan.SearchAction(
                                    url = resolvedHref,
                                    label = finalLabel,
                                    isSimilarTrack = isSimilar
                                )
                            }
                        }
                        node.hasClass("Template-Fact") ||
                            TemplateContract.hasAnyClass(
                                node,
                                TemplateContract.CLASS_FACT,
                                TemplateContract.CLASS_NOFACT,
                                TemplateContract.CLASS_FANWORK_REF
                            ) -> {
                            SourceCitationParser.parse(node, templateContext)?.let { out += it }
                        }
                        tag == "span" && (
                            node.className().contains("bg-color-") ||
                                TemplateContract.hasAnyClass(
                                    node,
                                    TemplateContract.CLASS_FACT_SCOPE,
                                    TemplateContract.CLASS_NOFACT_SCOPE,
                                    TemplateContract.CLASS_FANWORK_REF_SCOPE
                                )
                            ) -> {
                            val scopedChildren = parseInlineNodesInternal(node.childNodes(), templateContext, next, mixedWithText)
                            if (scopedChildren.isNotEmpty()) {
                                val scopeHint = node.attr("title").trim()
                                out += WikiInlineSpan.SourceScope(
                                    children = scopedChildren,
                                    sourceHint = scopeHint,
                                    kind = classifySourceScopeKind(node, scopeHint)
                                )
                            }
                        }
                        tag == "span" && node.hasAttr("title") &&
                            (node.hasClass(TemplateContract.CLASS_TOOLTIP) ||
                                node.attr("style").contains("border-bottom", ignoreCase = true)) -> {
                            val txt = node.text().trim()
                            val hint = node.attr("title").trim()
                            if (txt.isNotEmpty() && hint.isNotEmpty()) {
                                out += WikiInlineSpan.Tooltip(text = txt, hint = hint)
                            } else if (txt.isNotEmpty()) {
                                out += makeText(txt, next)
                            }
                        }
                        tag == "sup" && node.hasClass("reference") -> {
                            val a = node.selectFirst("a[href]")
                            val href = a?.attr("href").orEmpty().removePrefix("#")
                            val label = node.text().trim().removePrefix("[").removeSuffix("]")
                            if (href.isNotBlank() && label.isNotBlank()) {
                                out += WikiInlineSpan.FootnoteRef(label = label, footnoteId = href)
                            }
                        }
                        tag == "sup" -> {
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(superscript = true, subscript = false), mixedWithText)
                        }
                        tag == "sub" -> {
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next.copy(superscript = false, subscript = true), mixedWithText)
                        }
                        tag == "ruby" -> {
                            val rt = node.select("rt").text().trim()
                            val clone = node.clone()
                            clone.select("rt, rp").remove()
                            val base = clone.text().trim()
                            if (base.isNotEmpty()) {
                                out += WikiInlineSpan.Ruby(base = base, annotation = rt)
                            }
                        }
                        tag == "img" -> {
                            if (shouldRenderInlineImage(node, mixedWithText = mixedWithText)) {
                                buildInlineImageSpan(node)?.let { out += it }
                            }
                        }
                        tag == "a" -> {
                            val target = extractWikiTarget(node)
                            val href = node.attr("href")
                            val nestedImgs = node.select("img").filter {
                                shouldRenderInlineImage(it, mixedWithText = mixedWithText)
                            }
                            nestedImgs.forEach { imgEl ->
                                buildInlineImageSpan(imgEl, linkTarget = target)?.let { out += it }
                            }
                            val txt = node.text()
                            if (txt.isNotBlank()) {
                                val innerSpanCss = node.selectFirst("span[style], font[color]")?.let {
                                    CssInlineStyleParser.parse(it)
                                } ?: ParsedInlineCss.EMPTY
                                val linkState = next.mergeCss(innerSpanCss)
                                if (target != null) {
                                    out += WikiInlineSpan.Link(
                                        text = txt,
                                        targetPage = target,
                                        isExternal = false,
                                        isRedLink = node.hasClass("new"),
                                        bold = linkState.bold,
                                        italic = linkState.italic,
                                        underline = linkState.underline,
                                        strikethrough = linkState.strike,
                                        fontScale = linkState.fontScale,
                                        colorHex = linkState.colorHex,
                                        shadowColorHex = linkState.shadowColorHex,
                                        shadowBlurDp = linkState.shadowBlurDp
                                    )
                                } else if (
                                    href.startsWith("http://", ignoreCase = true) ||
                                    href.startsWith("https://", ignoreCase = true) ||
                                    href.startsWith("//")
                                ) {
                                    val resolvedExt = ThbWikiSiteConfig.resolveSiteUrl(href) ?: href
                                    out += WikiInlineSpan.Link(
                                        text = txt,
                                        targetPage = "",
                                        isExternal = true,
                                        externalUrl = resolvedExt,
                                        bold = linkState.bold,
                                        italic = linkState.italic,
                                        underline = linkState.underline,
                                        strikethrough = linkState.strike,
                                        fontScale = linkState.fontScale,
                                        colorHex = linkState.colorHex,
                                        shadowColorHex = linkState.shadowColorHex,
                                        shadowBlurDp = linkState.shadowBlurDp
                                    )
                                } else if (href.startsWith("mailto:", ignoreCase = true)) {
                                    out += WikiInlineSpan.Link(
                                        text = txt,
                                        targetPage = "",
                                        isExternal = true,
                                        externalUrl = href.trim(),
                                        bold = linkState.bold,
                                        italic = linkState.italic,
                                        underline = linkState.underline,
                                        strikethrough = linkState.strike,
                                        fontScale = linkState.fontScale,
                                        colorHex = linkState.colorHex,
                                        shadowColorHex = linkState.shadowColorHex,
                                        shadowBlurDp = linkState.shadowBlurDp
                                    )
                                } else {
                                    out += makeText(txt, linkState)
                                }
                            }
                        }
                        tag == "p" -> {
                            if (out.isNotEmpty()) out += WikiInlineSpan.Text("\n")
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next, mixedWithText)
                        }
                        else -> {
                            out += parseInlineNodesInternal(node.childNodes(), templateContext, next, mixedWithText)
                        }
                    }
                }
            }
        }
        return trimSpans(out)
    }

    private fun classifySourceScopeKind(el: Element, hint: String): WikiInlineSpan.SourceCitationKind {
        if (el.hasClass(TemplateContract.CLASS_NOFACT_SCOPE)) {
            return WikiInlineSpan.SourceCitationKind.DUBIOUS
        }
        if (el.hasClass(TemplateContract.CLASS_FANWORK_REF_SCOPE)) {
            return WikiInlineSpan.SourceCitationKind.FANWORK
        }
        if (el.hasClass(TemplateContract.CLASS_FACT_SCOPE)) {
            return WikiInlineSpan.SourceCitationKind.VERIFIED
        }
        val lowerClass = el.className().lowercase()
        if ("bg-color-warning" in lowerClass || hint.contains("不确定") || hint.contains("争议")) {
            return WikiInlineSpan.SourceCitationKind.DUBIOUS
        }
        if (hint.startsWith("可以参考") || hint.contains("二设") || hint.contains("代表作")) {
            return WikiInlineSpan.SourceCitationKind.FANWORK
        }
        return WikiInlineSpan.SourceCitationKind.VERIFIED
    }

    fun trimSpans(spans: List<WikiInlineSpan>): List<WikiInlineSpan> {
        if (spans.isEmpty()) return emptyList()
        val hasContent = spans.any {
            when (it) {
                is WikiInlineSpan.Text -> it.text.isNotBlank()
                else -> true
            }
        }
        return if (hasContent) spans else emptyList()
    }

    fun trimLeadingTrailingBlankLines(spans: List<WikiInlineSpan>): List<WikiInlineSpan> {
        if (spans.isEmpty()) return emptyList()
        val list = spans.toMutableList()
        while (list.isNotEmpty()) {
            val first = list.first()
            if (first is WikiInlineSpan.Text && first.text.isBlank()) {
                list.removeAt(0)
            } else {
                break
            }
        }
        while (list.isNotEmpty()) {
            val last = list.last()
            if (last is WikiInlineSpan.Text && last.text.isBlank()) {
                list.removeAt(list.lastIndex)
            } else {
                break
            }
        }
        return list
    }

    fun extractWikiTarget(a: Element): String? {
        val href = a.attr("href").trim()
        if (href.isBlank()) return null
        if (href.startsWith("#")) {
            val rawFrag = href.removePrefix("#").trim()
            if (rawFrag.isBlank() || rawFrag.startsWith("cite_note") || rawFrag.startsWith("cite_ref")) {
                return null
            }
            val decodedFrag = WikiTargetRef.decodeFragment(rawFrag)
            return if (decodedFrag.isNotBlank()) "#$decodedFrag" else null
        }
        if (href.startsWith("?")) {
            val hashIdx = href.indexOf('#')
            val rawQuery = (if (hashIdx < 0) href else href.substring(0, hashIdx)).removePrefix("?")
            val decodedFrag = if (hashIdx < 0) {
                null
            } else {
                href.substring(hashIdx + 1)
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let(WikiTargetRef::decodeFragment)
                    ?.takeIf { it.isNotBlank() }
            }
            val customParams = WikiQueryParams.parseRawQuery(
                rawQuery = rawQuery,
                stripPageControlParams = true
            )
            if (customParams.isEmpty() && decodedFrag == null) return null
            return WikiTargetRef(
                pageTitle = "",
                fragment = decodedFrag,
                queryParams = customParams
            ).toRouteTarget()
        }
        val path = ThbWikiSiteConfig.extractInternalWikiHref(href) ?: return null
        val targetRef = WikiTargetRef.parseInternalPath(
            internalPath = path,
            excludeSpecialAndFilePathStyle = true
        ) ?: return null
        return targetRef.toRouteTarget()
    }

    fun extractBestImageUrl(img: Element): String? {
        val srcset = img.attr("srcset")
        if (srcset.isNotBlank()) {
            val candidates = srcset.split(",").mapNotNull { part ->
                val url = part.trim().substringBefore(" ").trim()
                normalizeUrl(url)
            }
            if (candidates.isNotEmpty()) return candidates.last()
        }
        return normalizeUrl(img.attr("src").ifBlank { img.attr("data-src") })
    }

    fun normalizeUrl(url: String): String? =
        ThbWikiSiteConfig.resolveSiteUrl(url)

    fun deriveFullImageUrl(thumbUrl: String): String {
        if (thumbUrl.contains("/thumb/")) {
            val afterThumb = thumbUrl.substringAfter("/thumb/")
            val lastSlash = afterThumb.lastIndexOf('/')
            if (lastSlash > 0) {
                val base = thumbUrl.substringBefore("/thumb/")
                return "$base/${afterThumb.substring(0, lastSlash)}"
            }
        }
        return thumbUrl
    }
}
