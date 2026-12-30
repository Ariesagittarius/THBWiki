package cc.thbwiki.reader.data.editor

/**
 * Pure Kotlin detector that locates the innermost active MediaWiki parser function call
 * (`{{#func:arg0|arg1|...}}` or known hashless parser function `{{color:arg0|arg1}}`)
 * enclosing [cursorIndex], and computes the exact 0-based active argument slot.
 */
object WikitextParserFunctionCallContextResolver {

    private val VERBATIM_TAG_NAMES = listOf("nowiki", "pre", "syntaxhighlight", "source", "math")

    private val BUILTIN_HASHLESS_FUNCTIONS = setOf(
        "anchorencode", "color", "defaultsort", "displaytitle", "formatdate", "formatnum",
        "fullurl", "fullurle", "gender", "grammar", "int", "lc", "lcfirst", "localurl",
        "localurle", "ns", "nse", "padleft", "padright", "plural", "uc", "ucfirst", "urlencode"
    )

    private sealed interface Frame {
        val openIndex: Int
        data class Braces(override val openIndex: Int, val width: Int) : Frame
        data class Link(override val openIndex: Int) : Frame
    }

    fun resolve(
        text: CharSequence,
        cursorIndex: Int,
        isComposingIme: Boolean = false,
        knownFunctionLookup: ((String) -> ParserFunctionDocEntry?)? = null,
        siteInfoFunctionHooks: Set<String> = emptySet()
    ): ActiveParserFunctionContext? {
        if (isComposingIme || cursorIndex < 3 || cursorIndex > text.length) return null

        val stack = ArrayList<Frame>(8)
        var i = 0
        while (i < cursorIndex) {
            if (startsWithAt(text, "<!--", i, cursorIndex)) {
                val closeIdx = indexOfIgnoringCase(text, "-->", i + 4, cursorIndex)
                if (closeIdx < 0) return null
                i = closeIdx + 3
                continue
            }
            val verbatimSkip = trySkipVerbatimBlock(text, i, cursorIndex)
            if (verbatimSkip == -1) return null
            if (verbatimSkip > i) {
                i = verbatimSkip
                continue
            }

            when {
                startsWithAt(text, "{{{", i, cursorIndex) -> {
                    stack.add(Frame.Braces(i, 3))
                    i += 3
                }
                startsWithAt(text, "{{", i, cursorIndex) -> {
                    stack.add(Frame.Braces(i, 2))
                    i += 2
                }
                startsWithAt(text, "}}}", i, cursorIndex) -> {
                    val last = stack.lastOrNull()
                    if (last is Frame.Braces && last.width == 3) {
                        stack.removeAt(stack.lastIndex)
                        i += 3
                    } else if (last is Frame.Braces && last.width == 2) {
                        stack.removeAt(stack.lastIndex)
                        i += 2
                    } else {
                        i += 1
                    }
                }
                startsWithAt(text, "}}", i, cursorIndex) -> {
                    val last = stack.lastOrNull()
                    if (last is Frame.Braces && last.width == 2) {
                        stack.removeAt(stack.lastIndex)
                    }
                    i += 2
                }
                startsWithAt(text, "[[", i, cursorIndex) -> {
                    stack.add(Frame.Link(i))
                    i += 2
                }
                startsWithAt(text, "]]", i, cursorIndex) -> {
                    if (stack.lastOrNull() is Frame.Link) {
                        stack.removeAt(stack.lastIndex)
                    }
                    i += 2
                }
                else -> i += 1
            }
        }

        // Walk from innermost open `{{` outward to find the innermost parser function call
        for (idx in stack.lastIndex downTo 0) {
            val frame = stack[idx]
            if (frame !is Frame.Braces || frame.width != 2) continue
            val parsed = tryInspectParserFunctionFrame(
                text = text,
                openIndex = frame.openIndex,
                cursorIndex = cursorIndex,
                knownFunctionLookup = knownFunctionLookup,
                siteInfoFunctionHooks = siteInfoFunctionHooks
            )
            if (parsed != null) return parsed
        }
        return null
    }

    private fun tryInspectParserFunctionFrame(
        text: CharSequence,
        openIndex: Int,
        cursorIndex: Int,
        knownFunctionLookup: ((String) -> ParserFunctionDocEntry?)?,
        siteInfoFunctionHooks: Set<String>
    ): ActiveParserFunctionContext? {
        var p = openIndex + 2
        while (p < cursorIndex && text[p].isWhitespace()) p++
        if (p >= cursorIndex) return null

        val hasHash = text[p] == '#'
        val nameStart = p
        var colonPos = -1
        while (p < cursorIndex) {
            val ch = text[p]
            if (ch == ':') {
                colonPos = p
                break
            }
            if (ch == '|' || ch == '{' || ch == '}' || ch == '[' || ch == ']' || ch == '\n' || ch == '\r') {
                return null
            }
            p++
        }
        if (colonPos < 0) return null

        val rawName = text.subSequence(nameStart, colonPos).toString().trim()
        val bareName = rawName.removePrefix("#").trim()
        if (bareName.isEmpty() || bareName.length > 48) return null

        val docEntry = knownFunctionLookup?.invoke(rawName)
            ?: knownFunctionLookup?.invoke(bareName)
        val normalizedLower = bareName.lowercase()

        if (!hasHash) {
            val isRecognizedHashless = docEntry != null ||
                normalizedLower in BUILTIN_HASHLESS_FUNCTIONS ||
                siteInfoFunctionHooks.any { it.removePrefix("#").equals(normalizedLower, ignoreCase = true) }
            if (!isRecognizedHashless) return null
        }

        // Count top-level `|` between colonPos + 1 and cursorIndex
        var argIndex = 0
        var braceDepth = 0
        var linkDepth = 0
        var j = colonPos + 1
        while (j < cursorIndex) {
            if (startsWithAt(text, "<!--", j, cursorIndex)) {
                val close = indexOfIgnoringCase(text, "-->", j + 4, cursorIndex)
                if (close < 0) break
                j = close + 3
                continue
            }
            when {
                startsWithAt(text, "{{{", j, cursorIndex) -> { braceDepth++; j += 3 }
                startsWithAt(text, "{{", j, cursorIndex) -> { braceDepth++; j += 2 }
                startsWithAt(text, "}}}", j, cursorIndex) -> { if (braceDepth > 0) braceDepth--; j += 3 }
                startsWithAt(text, "}}", j, cursorIndex) -> { if (braceDepth > 0) braceDepth--; j += 2 }
                startsWithAt(text, "[[", j, cursorIndex) -> { linkDepth++; j += 2 }
                startsWithAt(text, "]]", j, cursorIndex) -> { if (linkDepth > 0) linkDepth--; j += 2 }
                text[j] == '|' && braceDepth == 0 && linkDepth == 0 -> {
                    argIndex++
                    j += 1
                }
                else -> j += 1
            }
        }

        return ActiveParserFunctionContext(
            rawName = rawName,
            normalizedName = normalizedLower,
            hasHashPrefix = hasHash || (docEntry?.hasHashPrefix == true),
            activeArgIndex = argIndex,
            openOffset = openIndex,
            closeOffset = -1,
            docEntry = docEntry
        )
    }

    private fun startsWithAt(text: CharSequence, prefix: String, offset: Int, limit: Int): Boolean {
        if (offset + prefix.length > limit) return false
        for (k in prefix.indices) {
            if (text[offset + k] != prefix[k]) return false
        }
        return true
    }

    private fun indexOfIgnoringCase(text: CharSequence, needle: String, start: Int, limit: Int): Int {
        val lastStart = limit - needle.length
        for (i in start..lastStart) {
            var ok = true
            for (k in needle.indices) {
                if (!text[i + k].equals(needle[k], ignoreCase = true)) {
                    ok = false
                    break
                }
            }
            if (ok) return i
        }
        return -1
    }

    private fun trySkipVerbatimBlock(text: CharSequence, offset: Int, limit: Int): Int {
        if (text[offset] != '<') return offset
        for (tag in VERBATIM_TAG_NAMES) {
            val openEnd = offset + 1 + tag.length
            if (openEnd >= limit) continue
            var matched = true
            for (k in tag.indices) {
                if (!text[offset + 1 + k].equals(tag[k], ignoreCase = true)) {
                    matched = false
                    break
                }
            }
            if (!matched) continue
            val afterName = text[openEnd]
            if (afterName != '>' && !afterName.isWhitespace() && afterName != '/') continue
            val gtIdx = indexOfIgnoringCase(text, ">", openEnd, limit)
            if (gtIdx < 0) return -1
            if (gtIdx > openEnd && text[gtIdx - 1] == '/') return gtIdx + 1
            val closeTag = "</$tag>"
            val closeIdx = indexOfIgnoringCase(text, closeTag, gtIdx + 1, limit)
            return if (closeIdx < 0) -1 else closeIdx + closeTag.length
        }
        return offset
    }
}
