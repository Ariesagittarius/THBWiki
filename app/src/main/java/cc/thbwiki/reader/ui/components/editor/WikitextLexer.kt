package cc.thbwiki.reader.ui.components.editor

import cc.thbwiki.reader.data.editor.WikitextSiteInfo

enum class WikitextTokenType {
    NORMAL,
    COMMENT,
    HEADING_PUNCT,
    HEADING_TEXT,
    HR,
    DSL_MAGIC,
    DSL_KEY,
    TABLE_OP,
    LIST_MARKER,
    TEMPLATE_DELIM,
    TEMPLATE_NAME,
    PARSER_FUNCTION,
    TEMPLATE_PARAM,
    TEMPLATE_VAR_DELIM,
    TEMPLATE_VAR_NAME,
    LINK_DELIM,
    LINK_NAMESPACE,
    LINK_TITLE,
    LINK_ANCHOR,
    LINK_DISPLAY,
    EXTERNAL_LINK,
    EXTENSION_TAG,
    HTML_TAG,
    TAG_ATTR_NAME,
    TAG_ATTR_VALUE,
    VERBATIM_BODY,
    BOLD_ITALIC,
    BOLD,
    ITALIC,
    PUNCTUATION,
    FOLD_PLACEHOLDER,
    SPECIAL_CHAR,
    HEX_COLOR
}

data class WikitextToken(
    val startColumn: Int,
    val endColumn: Int,
    val type: WikitextTokenType
)

sealed interface WikitextLexState {
    data object Normal : WikitextLexState
    data object InComment : WikitextLexState
    data class InVerbatim(val tagName: String) : WikitextLexState
}

data class LineLexResult(
    val tokens: List<WikitextToken>,
    val nextState: WikitextLexState
)

/**
 * Pure Kotlin hex color parser & WCAG contrast calculator shared between inline `#RRGGBB`
 * highlighting in Sora Editor and the native MD3E color picker sheet.
 */
object WikitextColorUtils {

    fun parseHexColorArgb(raw: String): Int? {
        val clean = raw.trim().removePrefix("#")
        return when (clean.length) {
            3 -> {
                val r = clean[0].digitToIntOrNull(16) ?: return null
                val g = clean[1].digitToIntOrNull(16) ?: return null
                val b = clean[2].digitToIntOrNull(16) ?: return null
                (0xFF shl 24) or ((r * 17) shl 16) or ((g * 17) shl 8) or (b * 17)
            }
            6 -> {
                val rgb = clean.toIntOrNull(16) ?: return null
                (0xFF shl 24) or rgb
            }
            else -> null
        }
    }

    fun contrastingForegroundArgb(bgArgb: Int): Int {
        val r = (bgArgb ushr 16) and 0xFF
        val g = (bgArgb ushr 8) and 0xFF
        val b = bgArgb and 0xFF
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
        return if (luminance >= 150.0) 0xFF141218.toInt() else 0xFFFFFFFF.toInt()
    }

    fun formatHexRgb(argb: Int): String {
        val rgb = argb and 0xFFFFFF
        return "#%06X".format(rgb)
    }

    /**
     * Finds a `#RGB` or `#RRGGBB` color token touching [offset] in [text], returning `(start, end, hex)`.
     */
    fun findHexColorAtOffset(text: CharSequence, offset: Int): Triple<Int, Int, String>? {
        val len = text.length
        if (len < 4 || offset < 0 || offset > len) return null
        val scanStart = (offset - 7).coerceAtLeast(0)
        val scanEnd = (offset + 7).coerceAtMost(len)
        for (i in scanStart until scanEnd) {
            if (text[i] == '#') {
                val end = matchHexColorEnd(text, i)
                if (end > i && offset in i..end) {
                    return Triple(i, end, text.subSequence(i, end).toString())
                }
            }
        }
        return null
    }

    internal fun matchHexColorEnd(line: CharSequence, hashPos: Int): Int {
        val len = line.length
        if (hashPos >= len || line[hashPos] != '#') return -1
        if (hashPos > 0) {
            val prev = line[hashPos - 1]
            if (prev.isLetterOrDigit() || prev == '_' || prev == '#') return -1
        }
        var cur = hashPos + 1
        while (cur < len && isAsciiHexDigit(line[cur]) && cur - hashPos <= 7) {
            cur++
        }
        val digits = cur - (hashPos + 1)
        if (digits != 3 && digits != 6) return -1
        if (cur < len && (line[cur].isLetterOrDigit() || line[cur] == '_')) return -1
        return cur
    }

    private fun isAsciiHexDigit(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
}

/**
 * Pure Kotlin single-line Wikitext lexer supporting multi-line comments/verbatim blocks,
 * dynamic MediaWiki `siteinfo` metadata, lossless fold placeholders (`⟪...⟫`),
 * special invisible/fullwidth Unicode characters, and inline `#RGB`/`#RRGGBB` color literals.
 */
object WikitextLexer {

    private val VERBATIM_TAG_NAMES = setOf("nowiki", "pre", "syntaxhighlight", "source", "math")

    private val HEADING_REGEX = Regex("""^(={1,6})(\s*[^=\r\n].*?)(\1)\s*$""")
    private val HR_REGEX = Regex("""^-{4,}\s*$""")
    private val DSL_LINE_SOLO_REGEX = Regex("""^\s*(?:char|name|narrator|narration|ja|jp|zh|cn|status|bgm|remark|note|stage|action)\s*$""")
    private val DSL_LINE_KV_REGEX = Regex("""^(\s*)(lyrics|time|ja|jp|zh|zh-hans|zh-hant|en|ko|fr|de|la|ru|es|it|trans|bgm|char|name|narrator|status|stage|remark|note)(\s*)([=:])""")
    private val TABLE_SOLO_OP_REGEX = Regex("""^\s*(\{\||\|-|\|\+|\|\}|!)""")
    private val LIST_MARKER_REGEX = Regex("""^[*#:;]+""")
    private val EXTERNAL_URL_BARE_REGEX = Regex("""https?://[^\s<>\[\]"'\u3000-\u303F\uFF00-\uFFEF]+""")

    private val LINK_NAMESPACE_PREFIXES = listOf(
        "分类:", "Category:", "文件:", "File:", "Image:", "图像:",
        "歌词:", "游戏对话:", "附带文档:", "模板:", "Template:",
        "用户:", "User:", "THBWiki:", "属性:", "Property:",
        "特殊:", "Special:", "帮助:", "Help:", "模块:", "Module:"
    )

    private val DEFAULT_MAGIC_WORDS = setOf(
        "__LYRICS__", "__DIALOGUE__", "__OMAKE__", "__OMAKETXT__",
        "__NOTOC__", "__TOC__", "__FORCETOC__", "__NOEDITSECTION__",
        "__NOINDEX__", "__INDEX__", "__NEWSECTIONLINK__", "__NONEWSECTIONLINK__",
        "__HIDDENCAT__", "__STATICREDIRECT__", "__NOGALLERY__", "__DISAMBIG__"
    )

    fun tokenizeLine(
        line: String,
        initialState: WikitextLexState,
        siteInfo: WikitextSiteInfo = WikitextSiteInfo.BUILTIN_FALLBACK,
        highlightSpecialChars: Boolean = false
    ): LineLexResult {
        val len = line.length
        if (len == 0) {
            return LineLexResult(emptyList(), initialState)
        }

        val tokens = ArrayList<WikitextToken>(16)
        var pos = 0
        var state = initialState

        // Handle continuation of multi-line comment or verbatim block from previous line
        if (state is WikitextLexState.InComment) {
            val closeIdx = line.indexOf("-->", 0)
            if (closeIdx < 0) {
                tokens.add(WikitextToken(0, len, WikitextTokenType.COMMENT))
                return LineLexResult(tokens, WikitextLexState.InComment)
            } else {
                val endComment = closeIdx + 3
                tokens.add(WikitextToken(0, endComment, WikitextTokenType.COMMENT))
                pos = endComment
                state = WikitextLexState.Normal
            }
        } else if (state is WikitextLexState.InVerbatim) {
            val closeInfo = findClosingVerbatimTag(line, 0, state.tagName)
            if (closeInfo == null) {
                tokens.add(WikitextToken(0, len, WikitextTokenType.VERBATIM_BODY))
                return LineLexResult(tokens, state)
            } else {
                val (tagStart, tagEnd) = closeInfo
                if (tagStart > 0) {
                    tokens.add(WikitextToken(0, tagStart, WikitextTokenType.VERBATIM_BODY))
                }
                emitTagTokens(line, tagStart, tagEnd, state.tagName, isClosing = true, siteInfo = siteInfo, out = tokens)
                pos = tagEnd
                state = WikitextLexState.Normal
            }
        }

        // Line-start structural constructs when starting at column 0 in Normal state
        if (pos == 0) {
            HEADING_REGEX.matchEntire(line)?.let { match ->
                val openGroup = match.groups[1]!!
                val textGroup = match.groups[2]!!
                val closeGroup = match.groups[3]!!
                tokens.add(WikitextToken(openGroup.range.first, openGroup.range.last + 1, WikitextTokenType.HEADING_PUNCT))
                tokens.add(WikitextToken(textGroup.range.first, textGroup.range.last + 1, WikitextTokenType.HEADING_TEXT))
                tokens.add(WikitextToken(closeGroup.range.first, closeGroup.range.last + 1, WikitextTokenType.HEADING_PUNCT))
                if (closeGroup.range.last + 1 < len) {
                    tokens.add(WikitextToken(closeGroup.range.last + 1, len, WikitextTokenType.NORMAL))
                }
                return LineLexResult(tokens, WikitextLexState.Normal)
            }

            if (HR_REGEX.matches(line)) {
                tokens.add(WikitextToken(0, len, WikitextTokenType.HR))
                return LineLexResult(tokens, WikitextLexState.Normal)
            }

            if (DSL_LINE_SOLO_REGEX.matches(line)) {
                tokens.add(WikitextToken(0, len, WikitextTokenType.DSL_KEY))
                return LineLexResult(tokens, WikitextLexState.Normal)
            }

            DSL_LINE_KV_REGEX.find(line)?.let { match ->
                val leadingEnd = match.groups[1]!!.range.last + 1
                val keyGroup = match.groups[2]!!
                val sepGroup = match.groups[4]!!
                if (leadingEnd > 0) {
                    tokens.add(WikitextToken(0, leadingEnd, WikitextTokenType.NORMAL))
                }
                tokens.add(WikitextToken(keyGroup.range.first, keyGroup.range.last + 1, WikitextTokenType.DSL_KEY))
                val midStart = keyGroup.range.last + 1
                if (sepGroup.range.first > midStart) {
                    tokens.add(WikitextToken(midStart, sepGroup.range.first, WikitextTokenType.NORMAL))
                }
                tokens.add(WikitextToken(sepGroup.range.first, sepGroup.range.last + 1, WikitextTokenType.PUNCTUATION))
                pos = sepGroup.range.last + 1
            }

            if (pos == 0) {
                TABLE_SOLO_OP_REGEX.find(line)?.let { match ->
                    val opGroup = match.groups[1]!!
                    if (opGroup.range.first > 0) {
                        tokens.add(WikitextToken(0, opGroup.range.first, WikitextTokenType.NORMAL))
                    }
                    tokens.add(WikitextToken(opGroup.range.first, opGroup.range.last + 1, WikitextTokenType.TABLE_OP))
                    pos = opGroup.range.last + 1
                }
            }

            if (pos == 0) {
                LIST_MARKER_REGEX.find(line)?.let { match ->
                    tokens.add(WikitextToken(0, match.range.last + 1, WikitextTokenType.LIST_MARKER))
                    pos = match.range.last + 1
                }
            }
        }

        // Inline scanning for remainder of line
        var normalRunStart = pos
        fun flushNormal(upTo: Int) {
            if (upTo > normalRunStart) {
                tokens.add(WikitextToken(normalRunStart, upTo, WikitextTokenType.NORMAL))
            }
        }

        while (pos < len) {
            val ch = line[pos]

            // 0. Fold placeholder token `⟪...⟫`
            if (ch == '⟪') {
                val closeFold = line.indexOf('⟫', pos + 1)
                if (closeFold > pos + 1 && closeFold - pos <= 64) {
                    flushNormal(pos)
                    tokens.add(WikitextToken(pos, closeFold + 1, WikitextTokenType.FOLD_PLACEHOLDER))
                    pos = closeFold + 1
                    normalRunStart = pos
                    continue
                }
            }

            // 0.5 Special invisible / zero-width / fullwidth-space characters
            if (isSpecialUnicodeChar(ch, includeFullwidthSpace = highlightSpecialChars)) {
                flushNormal(pos)
                var endSpecial = pos + 1
                while (endSpecial < len && isSpecialUnicodeChar(line[endSpecial], includeFullwidthSpace = highlightSpecialChars)) {
                    endSpecial++
                }
                tokens.add(WikitextToken(pos, endSpecial, WikitextTokenType.SPECIAL_CHAR))
                pos = endSpecial
                normalRunStart = pos
                continue
            }

            // 1. HTML comment <!-- ... -->
            if (line.startsWith("<!--", pos)) {
                flushNormal(pos)
                val closeIdx = line.indexOf("-->", pos + 4)
                if (closeIdx < 0) {
                    tokens.add(WikitextToken(pos, len, WikitextTokenType.COMMENT))
                    return LineLexResult(tokens, WikitextLexState.InComment)
                } else {
                    val endComment = closeIdx + 3
                    tokens.add(WikitextToken(pos, endComment, WikitextTokenType.COMMENT))
                    pos = endComment
                    normalRunStart = pos
                    continue
                }
            }

            // 2. Magic words __...__
            if (line.startsWith("__", pos)) {
                val endMagic = line.indexOf("__", pos + 2)
                if (endMagic > pos + 2 && endMagic - pos <= 36) {
                    val candidate = line.substring(pos, endMagic + 2)
                    val upper = candidate.uppercase()
                    if (upper in DEFAULT_MAGIC_WORDS || candidate in siteInfo.magicWords || upper in siteInfo.magicWords) {
                        flushNormal(pos)
                        tokens.add(WikitextToken(pos, endMagic + 2, WikitextTokenType.DSL_MAGIC))
                        pos = endMagic + 2
                        normalRunStart = pos
                        continue
                    }
                }
            }

            // 3. Table inline double operators || and !!
            if ((line.startsWith("||", pos) || line.startsWith("!!", pos))) {
                flushNormal(pos)
                tokens.add(WikitextToken(pos, pos + 2, WikitextTokenType.TABLE_OP))
                pos += 2
                normalRunStart = pos
                continue
            }

            // 4. Template variable {{{...}}}
            if (line.startsWith("{{{", pos)) {
                flushNormal(pos)
                tokens.add(WikitextToken(pos, pos + 3, WikitextTokenType.TEMPLATE_VAR_DELIM))
                var cursor = pos + 3
                val endName = findDelimiters(line, cursor, '|', '}')
                if (endName > cursor) {
                    tokens.add(WikitextToken(cursor, endName, WikitextTokenType.TEMPLATE_VAR_NAME))
                    cursor = endName
                }
                if (line.startsWith("}}}", cursor)) {
                    tokens.add(WikitextToken(cursor, cursor + 3, WikitextTokenType.TEMPLATE_VAR_DELIM))
                    cursor += 3
                }
                pos = cursor
                normalRunStart = pos
                continue
            }
            if (line.startsWith("}}}", pos)) {
                flushNormal(pos)
                tokens.add(WikitextToken(pos, pos + 3, WikitextTokenType.TEMPLATE_VAR_DELIM))
                pos += 3
                normalRunStart = pos
                continue
            }

            // 5. Template or parser function opening {{
            if (line.startsWith("{{", pos)) {
                flushNormal(pos)
                tokens.add(WikitextToken(pos, pos + 2, WikitextTokenType.TEMPLATE_DELIM))
                var cursor = pos + 2
                val wsStart = cursor
                while (cursor < len && line[cursor].isWhitespace()) {
                    cursor++
                }
                if (cursor > wsStart) {
                    tokens.add(WikitextToken(wsStart, cursor, WikitextTokenType.NORMAL))
                }
                if (cursor < len && line[cursor] == '#') {
                    val delimEnd = findDelimiters(line, cursor, '|', '}', '{')
                    val colonIdx = line.indexOf(':', cursor + 1)
                    val endHook = if (colonIdx > cursor && colonIdx < delimEnd) colonIdx else delimEnd
                    val hookName = line.substring(cursor + 1, endHook).trim().lowercase()
                    val tokenType = if (hookName in siteInfo.functionHooks || hookName.isNotEmpty()) {
                        WikitextTokenType.PARSER_FUNCTION
                    } else {
                        WikitextTokenType.TEMPLATE_NAME
                    }
                    val endToken = if (colonIdx == endHook && colonIdx < len) colonIdx + 1 else endHook
                    tokens.add(WikitextToken(cursor, endToken, tokenType))
                    cursor = endToken
                } else {
                    val endName = findDelimiters(line, cursor, '|', '}', '{', '[')
                    if (endName > cursor) {
                        val colonIdx = line.indexOf(':', cursor)
                        val colonFnName = if (colonIdx in (cursor + 1) until endName) {
                            line.substring(cursor, colonIdx).trim().lowercase()
                        } else {
                            null
                        }
                        if (colonFnName != null && colonFnName in siteInfo.functionHooks) {
                            tokens.add(WikitextToken(cursor, colonIdx + 1, WikitextTokenType.PARSER_FUNCTION))
                            cursor = colonIdx + 1
                        } else {
                            val rawCandidate = line.substring(cursor, endName).trim()
                            val tokenType = if (rawCandidate in siteInfo.magicWords || rawCandidate.uppercase() in siteInfo.magicWords) {
                                WikitextTokenType.DSL_MAGIC
                            } else {
                                WikitextTokenType.TEMPLATE_NAME
                            }
                            tokens.add(WikitextToken(cursor, endName, tokenType))
                            cursor = endName
                        }
                    }
                }
                pos = cursor
                normalRunStart = pos
                continue
            }
            if (line.startsWith("}}", pos)) {
                flushNormal(pos)
                tokens.add(WikitextToken(pos, pos + 2, WikitextTokenType.TEMPLATE_DELIM))
                pos += 2
                normalRunStart = pos
                continue
            }

            // 6. Template parameter key pattern `| key =` inside line
            if (ch == '|') {
                val eqMatch = matchTemplateParamKeyAfterPipe(line, pos)
                if (eqMatch != null) {
                    val (keyStart, keyEnd, eqPos) = eqMatch
                    flushNormal(pos)
                    tokens.add(WikitextToken(pos, pos + 1, WikitextTokenType.PUNCTUATION))
                    if (keyStart > pos + 1) {
                        tokens.add(WikitextToken(pos + 1, keyStart, WikitextTokenType.NORMAL))
                    }
                    tokens.add(WikitextToken(keyStart, keyEnd, WikitextTokenType.TEMPLATE_PARAM))
                    if (eqPos > keyEnd) {
                        tokens.add(WikitextToken(keyEnd, eqPos, WikitextTokenType.NORMAL))
                    }
                    tokens.add(WikitextToken(eqPos, eqPos + 1, WikitextTokenType.PUNCTUATION))
                    pos = eqPos + 1
                    normalRunStart = pos
                    continue
                } else {
                    flushNormal(pos)
                    tokens.add(WikitextToken(pos, pos + 1, WikitextTokenType.PUNCTUATION))
                    pos += 1
                    normalRunStart = pos
                    continue
                }
            }

            // 7. Internal wiki link `[[...]]`
            if (line.startsWith("[[", pos)) {
                val parsedLinkEnd = tryEmitWikiLink(line, pos, tokens, ::flushNormal)
                if (parsedLinkEnd > pos) {
                    pos = parsedLinkEnd
                    normalRunStart = pos
                    continue
                }
            }
            if (line.startsWith("]]", pos)) {
                flushNormal(pos)
                tokens.add(WikitextToken(pos, pos + 2, WikitextTokenType.LINK_DELIM))
                pos += 2
                normalRunStart = pos
                continue
            }

            // 8. External link `[https://... label]` or bare `https://...`
            if (ch == '[' && (line.startsWith("http://", pos + 1, ignoreCase = true) || line.startsWith("https://", pos + 1, ignoreCase = true))) {
                val closeBracket = line.indexOf(']', pos + 1)
                if (closeBracket > pos + 1) {
                    flushNormal(pos)
                    tokens.add(WikitextToken(pos, pos + 1, WikitextTokenType.LINK_DELIM))
                    var urlEnd = pos + 1
                    while (urlEnd < closeBracket && !line[urlEnd].isWhitespace()) urlEnd++
                    tokens.add(WikitextToken(pos + 1, urlEnd, WikitextTokenType.EXTERNAL_LINK))
                    if (urlEnd < closeBracket) {
                        tokens.add(WikitextToken(urlEnd, closeBracket, WikitextTokenType.LINK_DISPLAY))
                    }
                    tokens.add(WikitextToken(closeBracket, closeBracket + 1, WikitextTokenType.LINK_DELIM))
                    pos = closeBracket + 1
                    normalRunStart = pos
                    continue
                }
            }
            if (line.startsWith("http://", pos, ignoreCase = true) || line.startsWith("https://", pos, ignoreCase = true)) {
                val urlMatch = EXTERNAL_URL_BARE_REGEX.matchAt(line, pos)
                if (urlMatch != null) {
                    flushNormal(pos)
                    val endUrl = urlMatch.range.last + 1
                    tokens.add(WikitextToken(pos, endUrl, WikitextTokenType.EXTERNAL_LINK))
                    pos = endUrl
                    normalRunStart = pos
                    continue
                }
            }

            // 9. HTML / Extension / Verbatim tag `<...>`
            if (ch == '<') {
                val tagMatch = matchTag(line, pos)
                if (tagMatch != null) {
                    flushNormal(pos)
                    emitTagTokens(
                        line = line,
                        start = pos,
                        end = tagMatch.tagEnd,
                        tagName = tagMatch.tagName,
                        isClosing = tagMatch.isClosing,
                        siteInfo = siteInfo,
                        out = tokens
                    )
                    pos = tagMatch.tagEnd
                    val lowerTag = tagMatch.tagName.lowercase()
                    if (!tagMatch.isClosing && !tagMatch.isSelfClosing && lowerTag in VERBATIM_TAG_NAMES) {
                        val closeInfo = findClosingVerbatimTag(line, pos, lowerTag)
                        if (closeInfo == null) {
                            if (pos < len) {
                                tokens.add(WikitextToken(pos, len, WikitextTokenType.VERBATIM_BODY))
                            }
                            return LineLexResult(tokens, WikitextLexState.InVerbatim(lowerTag))
                        } else {
                            val (cStart, cEnd) = closeInfo
                            if (cStart > pos) {
                                tokens.add(WikitextToken(pos, cStart, WikitextTokenType.VERBATIM_BODY))
                            }
                            emitTagTokens(line, cStart, cEnd, lowerTag, isClosing = true, siteInfo = siteInfo, out = tokens)
                            pos = cEnd
                        }
                    }
                    normalRunStart = pos
                    continue
                }
            }

            // 10. Hex color literal `#RGB` / `#RRGGBB`
            if (ch == '#') {
                val hexEnd = WikitextColorUtils.matchHexColorEnd(line, pos)
                if (hexEnd > pos) {
                    flushNormal(pos)
                    tokens.add(WikitextToken(pos, hexEnd, WikitextTokenType.HEX_COLOR))
                    pos = hexEnd
                    normalRunStart = pos
                    continue
                }
            }

            // 11. Bold/Italic apostrophes: `'''''`, `'''`, `''`
            if (ch == '\'') {
                val quoteMatch = matchQuoteMarkup(line, pos)
                if (quoteMatch != null) {
                    flushNormal(pos)
                    val (delimLen, closeStart, tokenType) = quoteMatch
                    tokens.add(WikitextToken(pos, pos + delimLen, WikitextTokenType.PUNCTUATION))
                    tokens.add(WikitextToken(pos + delimLen, closeStart, tokenType))
                    tokens.add(WikitextToken(closeStart, closeStart + delimLen, WikitextTokenType.PUNCTUATION))
                    pos = closeStart + delimLen
                    normalRunStart = pos
                    continue
                }
            }

            pos++
        }

        flushNormal(len)
        return LineLexResult(tokens, WikitextLexState.Normal)
    }

    private fun isSpecialUnicodeChar(c: Char, includeFullwidthSpace: Boolean): Boolean = when (c) {
        '\u200B', '\u200C', '\u200D', '\uFEFF', '\u2060', '\u00AD', '\u200E', '\u200F' -> true
        '\u3000', '\u00A0' -> includeFullwidthSpace
        else -> false
    }

    private data class TagMatch(
        val tagName: String,
        val isClosing: Boolean,
        val isSelfClosing: Boolean,
        val tagEnd: Int
    )

    private fun matchTag(line: String, start: Int): TagMatch? {
        val len = line.length
        if (start + 2 >= len || line[start] != '<') return null
        var cursor = start + 1
        val isClosing = line[cursor] == '/'
        if (isClosing) cursor++
        if (cursor >= len || !line[cursor].isLetter()) return null
        val nameStart = cursor
        while (cursor < len && (line[cursor].isLetterOrDigit() || line[cursor] == '-' || line[cursor] == '_')) {
            cursor++
        }
        val tagName = line.substring(nameStart, cursor)
        var quote: Char? = null
        while (cursor < len) {
            val c = line[cursor]
            if (quote != null) {
                if (c == quote) quote = null
            } else {
                if (c == '"' || c == '\'') {
                    quote = c
                } else if (c == '>') {
                    val isSelfClosing = !isClosing && cursor > start + 1 && line[cursor - 1] == '/'
                    return TagMatch(tagName, isClosing, isSelfClosing, cursor + 1)
                }
            }
            cursor++
        }
        return null
    }

    private fun emitTagTokens(
        line: String,
        start: Int,
        end: Int,
        tagName: String,
        isClosing: Boolean,
        siteInfo: WikitextSiteInfo,
        out: MutableList<WikitextToken>
    ) {
        val isExtension = tagName.lowercase() in siteInfo.extensionTags
        val tagType = if (isExtension) WikitextTokenType.EXTENSION_TAG else WikitextTokenType.HTML_TAG

        var cursor = start
        val openDelimEnd = if (isClosing) start + 2 else start + 1
        out.add(WikitextToken(cursor, openDelimEnd, WikitextTokenType.PUNCTUATION))
        cursor = openDelimEnd

        val nameEnd = (cursor + tagName.length).coerceAtMost(end)
        if (nameEnd > cursor) {
            out.add(WikitextToken(cursor, nameEnd, tagType))
            cursor = nameEnd
        }

        val closeDelimStart = if (!isClosing && end >= 2 && line[end - 2] == '/') end - 2 else end - 1
        while (cursor < closeDelimStart) {
            if (line[cursor].isWhitespace()) {
                val wsStart = cursor
                while (cursor < closeDelimStart && line[cursor].isWhitespace()) cursor++
                out.add(WikitextToken(wsStart, cursor, WikitextTokenType.NORMAL))
                continue
            }
            if (line[cursor].isLetter() || line[cursor] == '_' || line[cursor] == ':') {
                val attrStart = cursor
                while (cursor < closeDelimStart) {
                    val ch = line[cursor]
                    if (ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == ':') {
                        cursor++
                    } else {
                        break
                    }
                }
                out.add(WikitextToken(attrStart, cursor, WikitextTokenType.TAG_ATTR_NAME))
                var eqScan = cursor
                while (eqScan < closeDelimStart && line[eqScan].isWhitespace()) eqScan++
                if (eqScan < closeDelimStart && line[eqScan] == '=') {
                    if (eqScan > cursor) {
                        out.add(WikitextToken(cursor, eqScan, WikitextTokenType.NORMAL))
                    }
                    out.add(WikitextToken(eqScan, eqScan + 1, WikitextTokenType.PUNCTUATION))
                    cursor = eqScan + 1
                    val wsAfterEq = cursor
                    while (cursor < closeDelimStart && line[cursor].isWhitespace()) {
                        cursor++
                    }
                    if (cursor > wsAfterEq) {
                        out.add(WikitextToken(wsAfterEq, cursor, WikitextTokenType.NORMAL))
                    }
                    if (cursor < closeDelimStart) {
                        val valStart = cursor
                        val q = line[cursor]
                        if (q == '"' || q == '\'') {
                            cursor++
                            while (cursor < closeDelimStart && line[cursor] != q) cursor++
                            if (cursor < closeDelimStart && line[cursor] == q) cursor++
                        } else {
                            while (cursor < closeDelimStart && !line[cursor].isWhitespace()) cursor++
                        }
                        emitAttrValueTokensWithHexColors(line, valStart, cursor, out)
                    }
                }
            } else {
                out.add(WikitextToken(cursor, cursor + 1, WikitextTokenType.NORMAL))
                cursor++
            }
        }

        if (closeDelimStart < end) {
            out.add(WikitextToken(closeDelimStart, end, WikitextTokenType.PUNCTUATION))
        }
    }

    private fun emitAttrValueTokensWithHexColors(
        line: String,
        start: Int,
        end: Int,
        out: MutableList<WikitextToken>
    ) {
        var cur = start
        var segStart = start
        while (cur < end) {
            if (line[cur] == '#') {
                val hexEnd = WikitextColorUtils.matchHexColorEnd(line, cur)
                if (hexEnd in (cur + 4)..end) {
                    if (cur > segStart) {
                        out.add(WikitextToken(segStart, cur, WikitextTokenType.TAG_ATTR_VALUE))
                    }
                    out.add(WikitextToken(cur, hexEnd, WikitextTokenType.HEX_COLOR))
                    cur = hexEnd
                    segStart = cur
                    continue
                }
            }
            cur++
        }
        if (end > segStart) {
            out.add(WikitextToken(segStart, end, WikitextTokenType.TAG_ATTR_VALUE))
        }
    }

    private fun findClosingVerbatimTag(
        line: String,
        start: Int,
        tagName: String
    ): Pair<Int, Int>? {
        val needle = "</$tagName"
        var idx = start
        while (idx < line.length) {
            val found = line.indexOf(needle, idx, ignoreCase = true)
            if (found < 0) return null
            var cur = found + needle.length
            while (cur < line.length && line[cur].isWhitespace()) cur++
            if (cur < line.length && line[cur] == '>') {
                return found to (cur + 1)
            }
            idx = found + needle.length
        }
        return null
    }

    private fun tryEmitWikiLink(
        line: String,
        openPos: Int,
        out: MutableList<WikitextToken>,
        flushNormal: (Int) -> Unit
    ): Int {
        val len = line.length
        var depthLink = 1
        var depthTemplate = 0
        var firstPipe = -1
        var i = openPos + 2
        while (i < len) {
            when {
                line.startsWith("{{", i) -> {
                    depthTemplate++
                    i += 2
                }
                line.startsWith("}}", i) -> {
                    if (depthTemplate > 0) depthTemplate--
                    i += 2
                }
                line.startsWith("[[", i) -> {
                    depthLink++
                    i += 2
                }
                line.startsWith("]]", i) -> {
                    depthLink--
                    if (depthLink == 0) {
                        flushNormal(openPos)
                        out.add(WikitextToken(openPos, openPos + 2, WikitextTokenType.LINK_DELIM))
                        val targetEnd = if (firstPipe >= 0) firstPipe else i
                        var cur = openPos + 2
                        if (cur < targetEnd && line[cur] == ':') {
                            out.add(WikitextToken(cur, cur + 1, WikitextTokenType.PUNCTUATION))
                            cur++
                        }
                        for (ns in LINK_NAMESPACE_PREFIXES) {
                            if (cur + ns.length <= targetEnd && line.regionMatches(cur, ns, 0, ns.length, ignoreCase = true)) {
                                out.add(WikitextToken(cur, cur + ns.length, WikitextTokenType.LINK_NAMESPACE))
                                cur += ns.length
                                break
                            }
                        }
                        val hashIdx = line.indexOf('#', cur).takeIf { it in cur until targetEnd }
                        if (hashIdx != null) {
                            if (hashIdx > cur) {
                                out.add(WikitextToken(cur, hashIdx, WikitextTokenType.LINK_TITLE))
                            }
                            out.add(WikitextToken(hashIdx, targetEnd, WikitextTokenType.LINK_ANCHOR))
                        } else if (cur < targetEnd) {
                            out.add(WikitextToken(cur, targetEnd, WikitextTokenType.LINK_TITLE))
                        }
                        if (firstPipe >= 0) {
                            out.add(WikitextToken(firstPipe, firstPipe + 1, WikitextTokenType.PUNCTUATION))
                            if (firstPipe + 1 < i) {
                                out.add(WikitextToken(firstPipe + 1, i, WikitextTokenType.LINK_DISPLAY))
                            }
                        }
                        out.add(WikitextToken(i, i + 2, WikitextTokenType.LINK_DELIM))
                        return i + 2
                    }
                    i += 2
                }
                line[i] == '|' && depthLink == 1 && depthTemplate == 0 && firstPipe < 0 -> {
                    firstPipe = i
                    i++
                }
                else -> i++
            }
        }
        flushNormal(openPos)
        out.add(WikitextToken(openPos, openPos + 2, WikitextTokenType.LINK_DELIM))
        var cur = openPos + 2
        if (cur < len && line[cur] == ':') {
            out.add(WikitextToken(cur, cur + 1, WikitextTokenType.PUNCTUATION))
            cur++
        }
        for (ns in LINK_NAMESPACE_PREFIXES) {
            if (cur + ns.length <= len && line.regionMatches(cur, ns, 0, ns.length, ignoreCase = true)) {
                out.add(WikitextToken(cur, cur + ns.length, WikitextTokenType.LINK_NAMESPACE))
                cur += ns.length
                break
            }
        }
        return cur
    }

    private fun matchTemplateParamKeyAfterPipe(line: String, pipePos: Int): Triple<Int, Int, Int>? {
        var i = pipePos + 1
        while (i < line.length && line[i].isWhitespace()) i++
        val keyStart = i
        if (keyStart >= line.length) return null
        while (i < line.length) {
            val c = line[i]
            if (c == '=') {
                var keyEnd = i
                while (keyEnd > keyStart && line[keyEnd - 1].isWhitespace()) keyEnd--
                return if (keyEnd > keyStart) Triple(keyStart, keyEnd, i) else null
            }
            if (c == '|' || c == '{' || c == '}' || c == '[' || c == ']' || c == '<') {
                return null
            }
            i++
        }
        return null
    }

    private fun matchQuoteMarkup(line: String, start: Int): Triple<Int, Int, WikitextTokenType>? {
        val (delim, type) = when {
            line.startsWith("'''''", start) -> "'''''" to WikitextTokenType.BOLD_ITALIC
            line.startsWith("'''", start) -> "'''" to WikitextTokenType.BOLD
            line.startsWith("''", start) -> "''" to WikitextTokenType.ITALIC
            else -> return null
        }
        val delimLen = delim.length
        if (start + delimLen >= line.length || line[start + delimLen] == '\'') return null
        val close = line.indexOf(delim, start + delimLen)
        if (close <= start + delimLen) return null
        return Triple(delimLen, close, type)
    }

    private fun findDelimiters(line: String, start: Int, vararg stops: Char): Int {
        var i = start
        while (i < line.length) {
            if (line[i] in stops) return i
            i++
        }
        return line.length
    }
}
