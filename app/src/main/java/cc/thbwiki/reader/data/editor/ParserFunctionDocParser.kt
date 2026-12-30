package cc.thbwiki.reader.data.editor

import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * Pure Kotlin parser for THBWiki's `帮助:解析函数` page and its `{{#lsth:Page|Section}}`
 * transcluded sub-help pages. Zero Android dependencies for deterministic JVM unit testing.
 */
object ParserFunctionDocParser {

    private val LSTH_REGEX = Regex("""\{\{\s*#lsth\s*:\s*([^|}\r\n]+?)\s*\|\s*([^|}\r\n]+?)\s*\}\}""", RegexOption.IGNORE_CASE)
    private val H3_HEADING_REGEX = Regex("""^===\s*([^=\r\n]+?)\s*===\s*$""")
    private val H2_HEADING_REGEX = Regex("""^==\s*([^=\r\n]+?)\s*==\s*$""")
    private val ANY_HEADING_REGEX = Regex("""^(={2,6})\s*([^=\r\n]+?)\s*\1\s*$""")

    private val REF_TAG_REGEX = Regex("""<ref\b[^>]*>.*?</ref>|<ref\b[^>]*/\s*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val COMMENT_REGEX = Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL)
    private val BR_TAG_REGEX = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val HTML_TAG_REGEX = Regex("""</?(?:code|nowiki|span|div|small|big|b|i|u|tt|pre|syntaxhighlight|source)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val WIKI_LINK_REGEX = Regex("""\[\[([^\]|#]+?)(?:#[^\]|]*)?(?:\|([^\]]*))?]]""")
    private val EXT_LINK_REGEX = Regex("""\[https?://\S+\s+([^\]]+)]""")
    private val QUOTE_MARKUP_REGEX = Regex("""'{2,5}""")
    private val CODE_NOWIKI_BLOCK_REGEX = Regex("""<code>\s*(?:<nowiki>)?(.*?)(?:</nowiki>)?\s*</code>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /**
     * Collects all unique sub-page titles referenced via `{{#lsth:Page|Section}}`.
     */
    fun extractLsthPages(wikitext: String): Set<String> {
        if (wikitext.isBlank()) return emptySet()
        val pages = linkedSetOf<String>()
        for (m in LSTH_REGEX.findAll(wikitext)) {
            val title = m.groupValues[1].trim()
            if (title.isNotEmpty()) pages += title
        }
        return pages
    }

    /**
     * Expands `{{#lsth:Page|Section}}` transclusions using already-fetched [subPageContents].
     */
    fun expandLsthTransclusions(
        mainWikitext: String,
        subPageContents: Map<String, String>
    ): String {
        if (subPageContents.isEmpty() || !mainWikitext.contains("#lsth", ignoreCase = true)) {
            return mainWikitext
        }
        return LSTH_REGEX.replace(mainWikitext) { match ->
            val pageTitle = match.groupValues[1].trim()
            val sectionTitle = match.groupValues[2].trim()
            val subContent = subPageContents[pageTitle]
                ?: subPageContents.entries.firstOrNull { it.key.equals(pageTitle, ignoreCase = true) }?.value
                ?: return@replace match.value
            extractHeadingSection(subContent, sectionTitle) ?: match.value
        }
    }

    /**
     * Extracts the body of a MediaWiki heading section matching [targetHeading] (case-insensitive)
     * until the next heading of the same or higher level.
     */
    fun extractHeadingSection(wikitext: String, targetHeading: String): String? {
        val lines = wikitext.lines()
        val normalizedTarget = targetHeading.trim()
        var startIdx = -1
        var targetLevel = 0
        for (i in lines.indices) {
            val m = ANY_HEADING_REGEX.matchEntire(lines[i].trim()) ?: continue
            val level = m.groupValues[1].length
            val headingText = cleanInlineMarkup(m.groupValues[2]).trim()
            if (headingText.equals(normalizedTarget, ignoreCase = true)) {
                startIdx = i + 1
                targetLevel = level
                break
            }
        }
        if (startIdx < 0) return null
        val sb = StringBuilder()
        for (i in startIdx until lines.size) {
            val m = ANY_HEADING_REGEX.matchEntire(lines[i].trim())
            if (m != null && m.groupValues[1].length <= targetLevel) {
                break
            }
            if (sb.isNotEmpty()) sb.append('\n')
            sb.append(lines[i])
        }
        return sb.toString().trim()
    }

    /**
     * Parses expanded `帮助:解析函数` wikitext into structured [ParserFunctionDocEntry] items.
     */
    fun parse(
        expandedWikitext: String,
        sourceTitle: String = ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
        magicWordsAliases: Map<String, List<String>> = emptyMap()
    ): List<ParserFunctionDocEntry> {
        if (expandedWikitext.isBlank()) return emptyList()
        val cleanedWikitext = COMMENT_REGEX.replace(expandedWikitext, "")
        val lines = cleanedWikitext.lines()

        val rawSections = mutableListOf<Pair<String, MutableList<String>>>()
        var currentSection: Pair<String, MutableList<String>>? = null

        for (line in lines) {
            val trimmed = line.trim()
            val h3 = H3_HEADING_REGEX.matchEntire(trimmed)
            if (h3 != null) {
                val rawName = cleanInlineMarkup(h3.groupValues[1]).trim()
                if (rawName.isNotEmpty()) {
                    val sec = rawName to mutableListOf<String>()
                    rawSections.add(sec)
                    currentSection = sec
                }
                continue
            }
            if (H2_HEADING_REGEX.matches(trimmed)) {
                // New alphabetical H2 divider closes previous H3 block
                currentSection = null
                continue
            }
            currentSection?.second?.add(line)
        }

        val results = ArrayList<ParserFunctionDocEntry>(rawSections.size)
        val seenCanonical = HashSet<String>()

        for ((rawHeading, bodyLines) in rawSections) {
            val canonicalName = rawHeading.removePrefix("#").trim()
            if (canonicalName.isEmpty()) continue
            val key = canonicalName.lowercase()
            if (!seenCanonical.add(key)) continue

            val entry = parseSingleEntry(
                canonicalName = canonicalName,
                anchor = rawHeading,
                bodyLines = bodyLines,
                sourceTitle = sourceTitle,
                magicWordsAliases = magicWordsAliases
            )
            results.add(entry)
        }
        return results
    }

    /**
     * Parses MediaWiki rendered HTML from `action=parse&page=帮助:解析函数&prop=text|revid`
     * into rich [ParserFunctionDocEntry] items preserving full `sectionHtml` (code blocks,
     * inline `<code>`, links, lists, tables) for zero-downgrade rendering via `WikiHtmlParser`
     * + `WikiBlockView`, while also extracting structured metadata (`syntax`, `paramLabels`,
     * `examples`, `summary`, `extension`) for editor bottom-bar chips and completion.
     */
    fun parseFromRenderedHtml(
        html: String,
        sourceTitle: String = ParserFunctionDocEntry.DEFAULT_DOC_TITLE,
        magicWordsAliases: Map<String, List<String>> = emptyMap()
    ): List<ParserFunctionDocEntry> {
        if (html.isBlank()) return emptyList()
        val doc = Jsoup.parseBodyFragment(html)
        val container = doc.selectFirst("div.mw-parser-output") ?: doc.body()

        data class RawHtmlSection(
            val rawHeading: String,
            val anchor: String,
            val elements: MutableList<Element> = mutableListOf()
        )

        val sections = mutableListOf<RawHtmlSection>()
        var current: RawHtmlSection? = null

        for (child in container.children()) {
            val tag = child.tagName().lowercase()
            val isH2 = tag == "h2" || child.hasClass("mw-heading2")
            val isH3 = tag == "h3" || child.hasClass("mw-heading3")
            if (isH2) {
                current = null
                continue
            }
            if (isH3) {
                val headingEl = if (tag == "h3") child else child.selectFirst("h3") ?: child
                val headlineSpan = headingEl.selectFirst("span.mw-headline")
                val anchor = headlineSpan?.id()?.takeIf { it.isNotBlank() }
                    ?: headingEl.id().takeIf { it.isNotBlank() }
                    ?: ""
                val clonedHeading = headingEl.clone()
                clonedHeading.select(".mw-editsection, .mw-editsection-bracket").remove()
                val rawHeading = (headlineSpan?.text() ?: clonedHeading.text()).trim()
                if (rawHeading.isNotEmpty()) {
                    val sec = RawHtmlSection(
                        rawHeading = rawHeading,
                        anchor = anchor.ifBlank { rawHeading }
                    )
                    sections.add(sec)
                    current = sec
                }
                continue
            }
            if (child.id() == "toc" || child.hasClass("toc") || child.hasClass("navbox") || child.hasClass("catlinks")) {
                continue
            }
            current?.elements?.add(child)
        }

        val results = ArrayList<ParserFunctionDocEntry>(sections.size)
        val seenCanonical = HashSet<String>()

        for (sec in sections) {
            val canonicalName = sec.rawHeading.removePrefix("#").trim()
            if (canonicalName.isEmpty()) continue
            val key = canonicalName.lowercase()
            if (!seenCanonical.add(key)) continue

            val cleanedHtmlParts = StringBuilder()
            var extension = ""
            val summaryParts = mutableListOf<String>()
            var syntax = ""
            val notes = mutableListOf<String>()
            val examples = mutableListOf<ParserFunctionDocExample>()

            for (el in sec.elements) {
                val cloned = el.clone()
                cloned.select(".mw-editsection, script, style").remove()
                cleanedHtmlParts.append(cloned.outerHtml()).append('\n')

                val elTag = cloned.tagName().lowercase()
                when {
                    elTag == "p" -> {
                        val plain = cloned.text().trim()
                        if (plain.isEmpty()) continue
                        if (extension.isEmpty() && (plain.startsWith("来自") || plain.startsWith("MediaWiki原生") || plain.startsWith("由"))) {
                            extension = plain
                                .removePrefix("来自")
                                .removeSuffix("。")
                                .removeSuffix(".")
                                .trim()
                        } else if (summaryParts.size < 2) {
                            summaryParts.add(plain)
                        }
                    }
                    elTag == "dl" -> {
                        var dlMode = 0 // 1=syntax, 2=notes, 3=examples
                        for (dlChild in cloned.children()) {
                            val cTag = dlChild.tagName().lowercase()
                            if (cTag == "dt") {
                                val dtText = dlChild.text().trim()
                                dlMode = when {
                                    dtText.startsWith("格式") || dtText.startsWith("语法") -> 1
                                    dtText.startsWith("说明") || dtText.startsWith("注意") || dtText.startsWith("参数") -> 2
                                    dtText.startsWith("例子") || dtText.startsWith("示例") -> 3
                                    else -> 0
                                }
                            } else if (cTag == "dd") {
                                when (dlMode) {
                                    1 -> {
                                        if (syntax.isEmpty()) {
                                            val codeText = dlChild.selectFirst("code")?.text()?.trim()
                                                ?: dlChild.text().trim()
                                            if (codeText.isNotEmpty()) syntax = codeText
                                        }
                                    }
                                    2 -> {
                                        val noteText = dlChild.text().trim()
                                        if (noteText.isNotEmpty() && notes.size < 6) {
                                            notes.add(noteText)
                                        }
                                    }
                                    3 -> {
                                        if (examples.size < 5) {
                                            parseHtmlExample(dlChild)?.let { examples.add(it) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val hasHashPrefix = when {
                syntax.startsWith("{{#") -> true
                syntax.startsWith("{{") && !syntax.startsWith("{{#") -> false
                else -> true
            }

            val paramLabels = extractParamLabelsFromSyntax(syntax)
            val aliases = resolveAliases(canonicalName, magicWordsAliases)

            results.add(
                ParserFunctionDocEntry(
                    canonicalName = canonicalName,
                    hasHashPrefix = hasHashPrefix,
                    extension = extension,
                    summary = summaryParts.joinToString(" ").take(220),
                    syntax = syntax,
                    paramLabels = paramLabels,
                    notes = notes,
                    examples = examples,
                    docTitle = sourceTitle,
                    anchor = sec.anchor,
                    aliases = aliases,
                    sectionHtml = cleanedHtmlParts.toString().trim()
                )
            )
        }
        return results
    }

    private fun parseHtmlExample(ddElement: Element): ParserFunctionDocExample? {
        val fullText = ddElement.text().trim()
        if (fullText.isEmpty()) return null
        val arrowIdx = fullText.indexOf('→')
        if (arrowIdx > 0) {
            val codeEl = ddElement.selectFirst("code")
            val leftCode = codeEl?.text()?.trim()?.takeIf { it.contains("{{") }
                ?: fullText.substring(0, arrowIdx).trim()
            if (!leftCode.contains("{{")) return null
            val rightDesc = fullText.substring(arrowIdx + 1).trim()
            val cleanDesc = if (rightDesc == leftCode || rightDesc.startsWith("{{")) "" else rightDesc
            return ParserFunctionDocExample(code = leftCode, description = cleanDesc)
        }
        val codeEl = ddElement.selectFirst("code")?.text()?.trim() ?: fullText
        if (codeEl.startsWith("{{") && codeEl.endsWith("}}")) {
            return ParserFunctionDocExample(code = codeEl, description = "")
        }
        return null
    }

    private fun parseSingleEntry(
        canonicalName: String,
        anchor: String,
        bodyLines: List<String>,
        sourceTitle: String,
        magicWordsAliases: Map<String, List<String>>
    ): ParserFunctionDocEntry {
        var extension = ""
        val summaryParts = mutableListOf<String>()
        var syntax = ""
        val notes = mutableListOf<String>()
        val examples = mutableListOf<ParserFunctionDocExample>()

        var mode = 0 // 0=intro, 1=syntax, 2=notes, 3=examples
        for (rawLine in bodyLines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            // Skip unresolved lsth placeholder
            if (LSTH_REGEX.matches(trimmed)) continue

            when {
                trimmed.startsWith(";格式") || trimmed.startsWith(";语法") -> {
                    mode = 1
                    val afterColon = trimmed.substringAfter(':', "").trim()
                    if (afterColon.isNotEmpty() && syntax.isEmpty()) {
                        syntax = extractSyntaxLine(afterColon)
                    }
                    continue
                }
                trimmed.startsWith(";说明") || trimmed.startsWith(";注意") || trimmed.startsWith(";参数") -> {
                    mode = 2
                    val afterColon = trimmed.substringAfter(':', "").trim()
                    if (afterColon.isNotEmpty()) {
                        val cleaned = cleanInlineMarkup(afterColon)
                        if (cleaned.isNotEmpty() && notes.size < 6) notes.add(cleaned)
                    }
                    continue
                }
                trimmed.startsWith(";例子") || trimmed.startsWith(";示例") -> {
                    mode = 3
                    continue
                }
            }

            when (mode) {
                0 -> {
                    val plain = cleanInlineMarkup(trimmed)
                    if (plain.isEmpty()) continue
                    if (extension.isEmpty() && (plain.startsWith("来自") || plain.startsWith("MediaWiki原生") || plain.startsWith("由"))) {
                        extension = plain
                            .removePrefix("来自")
                            .removeSuffix("。")
                            .removeSuffix(".")
                            .trim()
                    } else if (summaryParts.size < 2) {
                        summaryParts.add(plain)
                    }
                }
                1 -> {
                    if (syntax.isEmpty()) {
                        val candidate = extractSyntaxLine(trimmed.trimStart(':', '*').trim())
                        if (candidate.isNotEmpty()) syntax = candidate
                    }
                }
                2 -> {
                    if (notes.size < 6) {
                        val plain = cleanInlineMarkup(trimmed.trimStart(':', '*').trim())
                        if (plain.isNotEmpty()) notes.add(plain)
                    }
                }
                3 -> {
                    if (examples.size < 5) {
                        parseExampleLine(trimmed)?.let { examples.add(it) }
                    }
                }
            }
        }

        val hasHashPrefix = when {
            syntax.startsWith("{{#") -> true
            syntax.startsWith("{{") && !syntax.startsWith("{{#") -> false
            else -> true
        }

        val paramLabels = extractParamLabelsFromSyntax(syntax)
        val aliases = resolveAliases(canonicalName, magicWordsAliases)

        return ParserFunctionDocEntry(
            canonicalName = canonicalName,
            hasHashPrefix = hasHashPrefix,
            extension = extension,
            summary = summaryParts.joinToString(" ").take(220),
            syntax = syntax,
            paramLabels = paramLabels,
            notes = notes,
            examples = examples,
            docTitle = sourceTitle,
            anchor = anchor,
            aliases = aliases
        )
    }

    private fun extractSyntaxLine(raw: String): String {
        val codeMatch = CODE_NOWIKI_BLOCK_REGEX.find(raw)
        val extracted = if (codeMatch != null) {
            codeMatch.groupValues[1]
        } else {
            raw
        }
        return extracted
            .replace("<nowiki>", "", ignoreCase = true)
            .replace("</nowiki>", "", ignoreCase = true)
            .replace("<code>", "", ignoreCase = true)
            .replace("</code>", "", ignoreCase = true)
            .let { HTML_TAG_REGEX.replace(it, "") }
            .let { QUOTE_MARKUP_REGEX.replace(it, "") }
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .trim()
    }

    private fun parseExampleLine(trimmed: String): ParserFunctionDocExample? {
        val body = trimmed.trimStart(':', '*').trim()
        if (body.isEmpty()) return null
        val arrowIdx = body.indexOf('→')
        if (arrowIdx > 0) {
            val leftRaw = body.substring(0, arrowIdx).trim()
            val rightRaw = body.substring(arrowIdx + 1).trim()
            val code = extractSyntaxLine(leftRaw)
            if (code.isBlank() || !code.contains("{{")) return null
            val desc = cleanInlineMarkup(rightRaw)
            // If right side is raw unexpanded parser call identical to code, omit redundant result
            val cleanDesc = if (desc == code || desc.startsWith("{{")) "" else desc
            return ParserFunctionDocExample(code = code, description = cleanDesc)
        }
        val code = extractSyntaxLine(body)
        if (code.startsWith("{{") && code.endsWith("}}")) {
            return ParserFunctionDocExample(code = code, description = "")
        }
        return null
    }

    /**
     * Extracts human-readable parameter slot labels from a syntax string like:
     * `{{#arraydefine: 数组名称 | 原字串 | 分隔符（默认“,”） | 选项 }}`
     */
    fun extractParamLabelsFromSyntax(syntax: String): List<String> {
        val trimmed = syntax.trim()
        if (!trimmed.startsWith("{{") || !trimmed.endsWith("}}")) return emptyList()
        val inner = trimmed.removePrefix("{{").removeSuffix("}}").trim()
        val colonIdx = inner.indexOf(':')
        if (colonIdx < 0 || colonIdx + 1 >= inner.length) return emptyList()
        val argsStr = inner.substring(colonIdx + 1)

        val labels = mutableListOf<String>()
        val cur = StringBuilder()
        var braceDepth = 0
        var bracketDepth = 0
        var i = 0
        while (i < argsStr.length) {
            val ch = argsStr[i]
            when {
                ch == '{' -> { braceDepth++; cur.append(ch) }
                ch == '}' -> { if (braceDepth > 0) braceDepth--; cur.append(ch) }
                ch == '[' -> { bracketDepth++; cur.append(ch) }
                ch == ']' -> { if (bracketDepth > 0) bracketDepth--; cur.append(ch) }
                ch == '|' && braceDepth == 0 && bracketDepth == 0 -> {
                    labels.add(cur.toString().trim())
                    cur.clear()
                }
                else -> cur.append(ch)
            }
            i++
        }
        labels.add(cur.toString().trim())
        // Filter out blank placeholder-only definitions like `{{#arraydiff: |  }}`
        return if (labels.all { it.isBlank() }) emptyList() else labels.map { it.ifBlank { "参数" } }
    }

    private fun resolveAliases(
        canonicalName: String,
        magicWordsAliases: Map<String, List<String>>
    ): List<String> {
        if (magicWordsAliases.isEmpty()) return emptyList()
        val lower = canonicalName.lowercase()
        val matches = linkedSetOf<String>()
        for ((key, list) in magicWordsAliases) {
            val normalizedList = list.map { it.trim().removeSuffix(":").trim() }.filter { it.isNotEmpty() }
            if (key.equals(lower, ignoreCase = true) ||
                normalizedList.any { it.removePrefix("#").equals(lower, ignoreCase = true) }
            ) {
                for (alias in normalizedList) {
                    val bare = alias.removePrefix("#")
                    if (!bare.equals(canonicalName, ignoreCase = true)) {
                        matches += alias
                    }
                }
            }
        }
        return matches.toList()
    }

    private fun cleanInlineMarkup(raw: String): String {
        var s = REF_TAG_REGEX.replace(raw, "")
        s = BR_TAG_REGEX.replace(s, " ")
        s = HTML_TAG_REGEX.replace(s, "")
        s = WIKI_LINK_REGEX.replace(s) { m ->
            val label = m.groupValues[2].trim()
            if (label.isNotEmpty()) label else m.groupValues[1].trim()
        }
        s = EXT_LINK_REGEX.replace(s) { it.groupValues[1].trim() }
        s = QUOTE_MARKUP_REGEX.replace(s, "")
        s = s.replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace(Regex("""\s+"""), " ")
            .trim()
        return s
    }

    /**
     * Builds an O(1) case-insensitive lookup index covering canonical names (with and without `#`)
     * and all known MediaWiki aliases.
     */
    fun buildLookupIndex(entries: List<ParserFunctionDocEntry>): Map<String, ParserFunctionDocEntry> {
        val map = HashMap<String, ParserFunctionDocEntry>(entries.size * 3)
        for (entry in entries) {
            val bare = entry.canonicalName.lowercase()
            map[bare] = entry
            map["#$bare"] = entry
            for (alias in entry.aliases) {
                val aLower = alias.lowercase().removeSuffix(":").trim()
                if (aLower.isNotEmpty()) {
                    map.putIfAbsent(aLower, entry)
                    map.putIfAbsent(aLower.removePrefix("#"), entry)
                    map.putIfAbsent("#${aLower.removePrefix("#")}", entry)
                }
            }
        }
        return map
    }
}
