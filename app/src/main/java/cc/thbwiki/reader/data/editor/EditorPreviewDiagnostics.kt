package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiSection
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import org.jsoup.parser.Parser
import java.security.MessageDigest
import java.util.Locale

enum class PreviewResourceWarningLevel(val priority: Int) {
    NORMAL(0),
    WARNING(1),
    CRITICAL(2)
}

@Immutable
data class PreviewResourceMetric(
    val key: String,
    val label: String,
    val valueText: String,
    val usageRatio: Float? = null,
    val level: PreviewResourceWarningLevel = PreviewResourceWarningLevel.NORMAL
)

@Immutable
data class EditorPreviewDiagnostics(
    val redLinks: List<String> = emptyList(),
    val categories: List<String> = emptyList(),
    val hiddenCategories: List<String> = emptyList(),
    val sections: List<WikiSection> = emptyList(),
    val resourceMetrics: List<PreviewResourceMetric> = emptyList(),
    val appParseMetrics: List<PreviewResourceMetric> = emptyList(),
    val appParseSummaryBadge: String? = null
) {
    val hasDiagnostics: Boolean
        get() = redLinks.isNotEmpty() ||
            categories.isNotEmpty() ||
            hiddenCategories.isNotEmpty() ||
            resourceMetrics.isNotEmpty() ||
            appParseMetrics.isNotEmpty()

    val warningMetrics: List<PreviewResourceMetric>
        get() = resourceMetrics.filter { it.level != PreviewResourceWarningLevel.NORMAL }

    val highestResourceLevel: PreviewResourceWarningLevel
        get() = resourceMetrics.maxByOrNull { it.level.priority }?.level
            ?: PreviewResourceWarningLevel.NORMAL

    val highestAppParseLevel: PreviewResourceWarningLevel
        get() = appParseMetrics.maxByOrNull { it.level.priority }?.level
            ?: PreviewResourceWarningLevel.NORMAL
}

@Immutable
data class CursorSectionMatch(
    val sectionIndex: Int,
    val headingText: String,
    val headingLevel: Int,
    val lineNumber: Int,
    val sectionStartOffset: Int,
    val sectionEndOffset: Int
)

@Immutable
data class CursorSectionSlice(
    val match: CursorSectionMatch?,
    val wikitext: String,
    val scopeLabel: String
)

@Immutable
data class EditorPreviewCacheKey(
    val title: String,
    val section: String?,
    val wikitextHash: String,
    val singleSectionOnly: Boolean = false
)

/**
 * Thread-safe bounded LRU cache keyed by `(title, section, wikitextHash, singleSectionOnly)` so
 * switching back to Preview with unchanged Wikitext renders instantaneously with zero network I/O.
 */
class EditorPreviewCache(
    private val maxEntries: Int = 12
) {
    private val lock = Any()
    private val cache = object : LinkedHashMap<EditorPreviewCacheKey, EditorPreviewResult>(
        maxEntries.coerceAtLeast(1),
        0.75f,
        true
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<EditorPreviewCacheKey, EditorPreviewResult>?
        ): Boolean = size > maxEntries.coerceAtLeast(1)
    }

    fun buildKey(
        title: String,
        section: String?,
        wikitext: String,
        singleSectionOnly: Boolean = false
    ): EditorPreviewCacheKey = EditorPreviewCacheKey(
        title = title.trim(),
        section = section?.trim()?.takeIf { it.isNotEmpty() },
        wikitextHash = computePreviewContentHash(wikitext),
        singleSectionOnly = singleSectionOnly
    )

    fun get(key: EditorPreviewCacheKey): EditorPreviewResult? = synchronized(lock) {
        cache[key]
    }

    fun put(key: EditorPreviewCacheKey, result: EditorPreviewResult) {
        synchronized(lock) {
            cache[key] = result
        }
    }

    fun size(): Int = synchronized(lock) { cache.size }

    fun clear() {
        synchronized(lock) {
            cache.clear()
        }
    }
}

private val HTML_TAG_STRIP_REGEX = Regex("<[^>]+>")
private val TRAILING_HTML_COMMENTS_REGEX = Regex("""(?:\s*<!--[\s\S]*?-->\s*)+$""")
private val WIKILINK_DISPLAY_REGEX = Regex("""\[\[(?:[^|\]]*\|)?([^\]]+)\]\]""")
private val BOLD_ITALIC_REGEX = Regex("""'{2,5}""")
private val MULTI_WHITESPACE_REGEX = Regex("""\s+""")

private const val WARNING_RATIO_THRESHOLD = 0.60f
private const val CRITICAL_RATIO_THRESHOLD = 0.85f

private enum class LimitMetricUnit {
    COUNT,
    BYTES,
    SECONDS
}

private data class TrackedLimitMetricSpec(
    val key: String,
    val label: String,
    val unit: LimitMetricUnit,
    val displayOrder: Int
)

private val TRACKED_LIMIT_METRICS = listOf(
    TrackedLimitMetricSpec("limitreport-expansiondepth", "模板展开深度", LimitMetricUnit.COUNT, 0),
    TrackedLimitMetricSpec("limitreport-postexpandincludesize", "展开后包含体积", LimitMetricUnit.BYTES, 1),
    TrackedLimitMetricSpec("limitreport-luatimeusage", "Lua 执行耗时", LimitMetricUnit.SECONDS, 2),
    TrackedLimitMetricSpec("limitreport-luamemoryusage", "Lua 内存开销", LimitMetricUnit.BYTES, 3),
    TrackedLimitMetricSpec("limitreport-expensivefunctioncount", "高开销解析函数", LimitMetricUnit.COUNT, 4),
    TrackedLimitMetricSpec("limitreport-templateargumentsize", "模板参数体积", LimitMetricUnit.BYTES, 5),
    TrackedLimitMetricSpec("limitreport-ppvisitednodes", "预处理器节点", LimitMetricUnit.COUNT, 6),
    TrackedLimitMetricSpec("limitreport-cputime", "CPU 解析耗时", LimitMetricUnit.SECONDS, 7)
).associateBy { it.key }

/**
 * Deterministic SHA-256 content hash used for preview caching and background `stashedit` dedup.
 */
fun computePreviewContentHash(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8))
    val hex = CharArray(digest.size * 2)
    val alphabet = "0123456789abcdef"
    for (i in digest.indices) {
        val v = digest[i].toInt() and 0xFF
        hex[i * 2] = alphabet[v ushr 4]
        hex[i * 2 + 1] = alphabet[v and 0x0F]
    }
    return String(hex)
}

/**
 * Parses single-request preview diagnostics (`links`, `categories`, `sections`, `limitreportdata`)
 * returned by `POST action=parse&pst=1&preview=1&prop=text|sections|categories|links|limitreportdata&formatversion=2`.
 */
fun parsePreviewDiagnostics(parseObj: JsonObject): EditorPreviewDiagnostics {
    val redLinks = parseRedLinks(parseObj["links"] as? JsonArray)
    val (categories, hiddenCategories) = parsePreviewCategories(parseObj["categories"] as? JsonArray)
    val sections = parsePreviewSections(parseObj["sections"] as? JsonArray)
    val resourceMetrics = parseLimitReportMetrics(parseObj["limitreportdata"] as? JsonArray)
    return EditorPreviewDiagnostics(
        redLinks = redLinks,
        categories = categories,
        hiddenCategories = hiddenCategories,
        sections = sections,
        resourceMetrics = resourceMetrics
    )
}

private fun parseRedLinks(linksArray: JsonArray?): List<String> {
    if (linksArray == null) return emptyList()
    val redLinks = linkedSetOf<String>()
    for (elem in linksArray) {
        val obj = elem as? JsonObject ?: continue
        if (isExistingParseLink(obj)) continue
        val title = ((obj["title"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["*"] as? JsonPrimitive)?.contentOrNull)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: continue
        redLinks.add(title)
    }
    return redLinks.toList()
}

private fun isExistingParseLink(obj: JsonObject): Boolean {
    val elem = obj["exists"] ?: return false
    val prim = elem as? JsonPrimitive ?: return false
    prim.booleanOrNull?.let { return it }
    return prim.isString && !prim.content.equals("false", ignoreCase = true)
}

private fun parsePreviewCategories(categoriesArray: JsonArray?): Pair<List<String>, List<String>> {
    if (categoriesArray == null) return emptyList<String>() to emptyList()
    val visible = linkedSetOf<String>()
    val hidden = linkedSetOf<String>()
    for (elem in categoriesArray) {
        val obj = elem as? JsonObject ?: continue
        val rawName = ((obj["category"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["*"] as? JsonPrimitive)?.contentOrNull)
            ?.replace('_', ' ')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: continue
        val hiddenPrim = obj["hidden"] as? JsonPrimitive
        val isHidden = hiddenPrim?.booleanOrNull == true ||
            (hiddenPrim?.isString == true &&
                (hiddenPrim.content.isEmpty() || hiddenPrim.content.equals("true", ignoreCase = true)))
        if (isHidden) {
            hidden.add(rawName)
        } else {
            visible.add(rawName)
        }
    }
    return visible.toList() to hidden.toList()
}

private fun parsePreviewSections(sectionsArray: JsonArray?): List<WikiSection> {
    if (sectionsArray == null) return emptyList()
    val usedIndices = HashSet<String>(sectionsArray.size)
    val sections = ArrayList<WikiSection>(sectionsArray.size)
    sectionsArray.forEachIndexed { pos, elem ->
        val obj = elem as? JsonObject ?: return@forEachIndexed
        val rawIdx = (obj["index"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val idx = if (rawIdx.isNotBlank() && usedIndices.add(rawIdx)) {
            rawIdx
        } else {
            var fallback = "sec_${pos + 1}"
            while (!usedIndices.add(fallback)) {
                fallback += "_dup"
            }
            fallback
        }
        val rawLine = (obj["line"] as? JsonPrimitive)?.contentOrNull ?: return@forEachIndexed
        val cleanLine = cleanHtmlText(rawLine)
        if (cleanLine.isEmpty()) return@forEachIndexed
        val htmlLevel = (obj["level"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
        val tocLevel = (obj["toclevel"] as? JsonPrimitive)?.intOrNull ?: htmlLevel ?: 1
        val number = (obj["number"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val anchor = (obj["anchor"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        sections.add(
            WikiSection(
                index = idx,
                level = tocLevel,
                title = cleanLine,
                number = number,
                anchor = anchor,
                htmlLevel = htmlLevel ?: (tocLevel + 1)
            )
        )
    }
    return sections
}

private fun parseLimitReportMetrics(limitArray: JsonArray?): List<PreviewResourceMetric> {
    if (limitArray == null) return emptyList()
    val parsed = ArrayList<Pair<Int, PreviewResourceMetric>>()
    for (elem in limitArray) {
        val obj = elem as? JsonObject ?: continue
        val name = (obj["name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val spec = TRACKED_LIMIT_METRICS[name] ?: continue
        val (used, limit) = extractLimitReportNumbers(obj) ?: continue
        val ratio = if (limit != null && limit > 0.0) {
            (used / limit).toFloat().coerceIn(0f, 1.5f)
        } else {
            null
        }
        val level = when {
            ratio != null && ratio >= CRITICAL_RATIO_THRESHOLD -> PreviewResourceWarningLevel.CRITICAL
            ratio != null && ratio >= WARNING_RATIO_THRESHOLD -> PreviewResourceWarningLevel.WARNING
            spec.key == "limitreport-cputime" && used >= 4.0 -> PreviewResourceWarningLevel.CRITICAL
            spec.key == "limitreport-cputime" && used >= 2.0 -> PreviewResourceWarningLevel.WARNING
            else -> PreviewResourceWarningLevel.NORMAL
        }
        val formatted = formatLimitMetricValue(used = used, limit = limit, unit = spec.unit)
        parsed.add(
            spec.displayOrder to PreviewResourceMetric(
                key = spec.key,
                label = spec.label,
                valueText = formatted,
                usageRatio = ratio?.coerceIn(0f, 1f),
                level = level
            )
        )
    }
    return parsed
        .sortedWith(
            compareByDescending<Pair<Int, PreviewResourceMetric>> { it.second.level.priority }
                .thenBy { it.first }
        )
        .map { it.second }
}

private fun extractLimitReportNumbers(obj: JsonObject): Pair<Double, Double?>? {
    // Format A: {"name": "...", "0": [used, limit]} or {"name": "...", "value": [used, limit]}
    val nestedArray = (obj["0"] as? JsonArray) ?: (obj["value"] as? JsonArray)
    if (nestedArray != null && nestedArray.isNotEmpty()) {
        val used = parseLooseNumber(nestedArray.getOrNull(0)) ?: return null
        val limit = parseLooseNumber(nestedArray.getOrNull(1))
        return used to limit
    }
    // Format B: {"name": "...", "0": used, "1": limit} (standard MediaWiki formatversion=2)
    val used = parseLooseNumber(obj["0"]) ?: parseLooseNumber(obj["value"]) ?: return null
    val limit = parseLooseNumber(obj["1"]) ?: parseLooseNumber(obj["limit"])
    return used to limit
}

private fun parseLooseNumber(elem: JsonElement?): Double? {
    val prim = elem as? JsonPrimitive ?: return null
    prim.doubleOrNull?.let { return it }
    val raw = prim.contentOrNull?.trim().orEmpty()
    if (raw.isEmpty()) return null
    val normalized = raw.replace(",", "")
    normalized.toDoubleOrNull()?.let { return it }
    val match = Regex("""-?\d+(?:\.\d+)?""").find(normalized)
    return match?.value?.toDoubleOrNull()
}

private fun formatLimitMetricValue(used: Double, limit: Double?, unit: LimitMetricUnit): String {
    return when (unit) {
        LimitMetricUnit.COUNT -> {
            val usedStr = formatCompactInteger(used)
            if (limit != null && limit > 0.0) "$usedStr / ${formatCompactInteger(limit)}" else usedStr
        }
        LimitMetricUnit.BYTES -> {
            val usedStr = formatLimitBytes(used)
            if (limit != null && limit > 0.0) "$usedStr / ${formatLimitBytes(limit)}" else usedStr
        }
        LimitMetricUnit.SECONDS -> {
            val usedStr = String.format(Locale.US, "%.2fs", used)
            if (limit != null && limit > 0.0) {
                "$usedStr / ${String.format(Locale.US, "%.1fs", limit)}"
            } else {
                usedStr
            }
        }
    }
}

private fun formatCompactInteger(value: Double): String {
    val rounded = value.toLong()
    return when {
        rounded >= 1_000_000L -> String.format(Locale.US, "%.2fM", value / 1_000_000.0)
        rounded >= 10_000L -> String.format(Locale.US, "%.1fK", value / 1_000.0)
        else -> rounded.toString()
    }
}

private fun formatLimitBytes(bytes: Double): String = when {
    bytes >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024.0 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "${bytes.toLong()} B"
}

private data class ParsedWikitextHeading(
    val sectionIndex: Int,
    val headingText: String,
    val headingLevel: Int,
    val lineNumber: Int,
    val lineStartOffset: Int
)

/**
 * Pure Kotlin parser resolving the `== Section ==` heading enclosing [cursorIndex] in [wikitext].
 *
 * - Properly ignores headings inside `<!-- ... -->` comments and verbatim tags
 *   (`<nowiki>`, `<pre>`, `<syntaxhighlight>`, `<source>`, `<math>`).
 * - Returns `null` when [cursorIndex] is in the lead section (before the first heading).
 * - Computes `[sectionStartOffset, sectionEndOffset)` spanning the heading and its subsections
 *   up to the next heading of equal or higher level (smaller or equal `=`).
 */
fun resolveCursorSectionHeading(
    wikitext: String,
    cursorIndex: Int
): CursorSectionMatch? {
    if (wikitext.isEmpty()) return null
    val clampedCursor = cursorIndex.coerceIn(0, wikitext.length)
    val headings = scanWikitextHeadings(wikitext)
    if (headings.isEmpty()) return null

    var activeIdx = -1
    for (i in headings.indices) {
        if (headings[i].lineStartOffset <= clampedCursor) {
            activeIdx = i
        } else {
            break
        }
    }
    if (activeIdx < 0) return null

    val matched = headings[activeIdx]
    var sectionEnd = wikitext.length
    for (j in activeIdx + 1 until headings.size) {
        if (headings[j].headingLevel <= matched.headingLevel) {
            sectionEnd = headings[j].lineStartOffset
            break
        }
    }
    return CursorSectionMatch(
        sectionIndex = matched.sectionIndex,
        headingText = matched.headingText,
        headingLevel = matched.headingLevel,
        lineNumber = matched.lineNumber,
        sectionStartOffset = matched.lineStartOffset,
        sectionEndOffset = sectionEnd
    )
}

/**
 * Extracts the Wikitext slice corresponding to the cursor's current section (or the lead section
 * before the first heading) for lightweight single-section preview during full-page editing.
 */
fun extractCursorSectionSlice(
    wikitext: String,
    cursorIndex: Int
): CursorSectionSlice {
    val match = resolveCursorSectionHeading(wikitext, cursorIndex)
    if (match != null) {
        val slice = wikitext.substring(
            match.sectionStartOffset.coerceIn(0, wikitext.length),
            match.sectionEndOffset.coerceIn(match.sectionStartOffset.coerceIn(0, wikitext.length), wikitext.length)
        )
        return CursorSectionSlice(
            match = match,
            wikitext = slice,
            scopeLabel = "§${match.sectionIndex} ${match.headingText}"
        )
    }
    val firstHeading = scanWikitextHeadings(wikitext).firstOrNull()
    val leadEnd = firstHeading?.lineStartOffset?.coerceIn(0, wikitext.length) ?: wikitext.length
    return CursorSectionSlice(
        match = null,
        wikitext = wikitext.substring(0, leadEnd),
        scopeLabel = "导语（第 0 节）"
    )
}

/**
 * Locates the [WikiBlock.Heading] index inside preview [blocks] matching [match] so switching
 * from Edit to Preview can smoothly scroll to the section where the cursor was positioned.
 */
fun findPreviewBlockIndexForSection(
    blocks: List<WikiBlock>,
    match: CursorSectionMatch
): Int? {
    if (blocks.isEmpty()) return null
    val headingEntries = ArrayList<Pair<Int, String>>()
    blocks.forEachIndexed { idx, block ->
        if (block is WikiBlock.Heading) {
            headingEntries.add(idx to normalizeHeadingForMatch(block.text))
        }
    }
    if (headingEntries.isEmpty()) return null

    val targetNorm = normalizeHeadingForMatch(match.headingText)
    // 1. Prefer exact positional match if sectionIndex aligns
    val positional = headingEntries.getOrNull(match.sectionIndex - 1)
    if (positional != null && positional.second == targetNorm) {
        return positional.first
    }
    // 2. Match by normalized text, choosing the candidate closest to (sectionIndex - 1)
    val exactMatches = headingEntries.mapIndexedNotNull { hIdx, (blockIdx, norm) ->
        if (norm == targetNorm) hIdx to blockIdx else null
    }
    if (exactMatches.isNotEmpty()) {
        val desiredHeadingPos = match.sectionIndex - 1
        return exactMatches.minByOrNull { (hIdx, _) -> kotlin.math.abs(hIdx - desiredHeadingPos) }?.second
    }
    // 3. Relaxed containment match (handles templates/footnotes appended inside heading)
    val relaxed = headingEntries.firstOrNull { (_, norm) ->
        targetNorm.isNotEmpty() && (norm.contains(targetNorm) || targetNorm.contains(norm))
    }
    if (relaxed != null) return relaxed.first
    // 4. Fallback to positional heading index if within bounds
    return positional?.first
}

private fun scanWikitextHeadings(wikitext: String): List<ParsedWikitextHeading> {
    val result = ArrayList<ParsedWikitextHeading>()
    val len = wikitext.length
    var i = 0
    var lineStart = 0
    var lineNumber = 1
    var nextSectionIndex = 1

    while (i < len) {
        if (i == lineStart) {
            val lineEnd = findLineEnd(wikitext, i)
            val parsed = parseHeadingLine(wikitext, lineStart, lineEnd)
            if (parsed != null) {
                result.add(
                    ParsedWikitextHeading(
                        sectionIndex = nextSectionIndex++,
                        headingText = parsed.first,
                        headingLevel = parsed.second,
                        lineNumber = lineNumber,
                        lineStartOffset = lineStart
                    )
                )
                i = advancePastLineEnd(wikitext, lineEnd)
                lineStart = i
                lineNumber++
                continue
            }
        }

        if (startsWithAt(wikitext, "<!--", i, len)) {
            val closeIdx = indexOfIgnoringCase(wikitext, "-->", i + 4, len)
            val endPos = if (closeIdx < 0) len else closeIdx + 3
            val (addedLines, updatedLineStart) = countNewlinesInSpan(wikitext, i, endPos, lineStart)
            lineNumber += addedLines
            lineStart = updatedLineStart
            i = endPos
            continue
        }

        val verbatimSkip = trySkipVerbatimBlock(wikitext, i, len)
        if (verbatimSkip == VERBATIM_UNCLOSED) break
        if (verbatimSkip > i) {
            val (addedLines, updatedLineStart) = countNewlinesInSpan(wikitext, i, verbatimSkip, lineStart)
            lineNumber += addedLines
            lineStart = updatedLineStart
            i = verbatimSkip
            continue
        }

        val ch = wikitext[i]
        if (ch == '\r') {
            i += if (i + 1 < len && wikitext[i + 1] == '\n') 2 else 1
            lineStart = i
            lineNumber++
        } else if (ch == '\n') {
            i += 1
            lineStart = i
            lineNumber++
        } else {
            i += 1
        }
    }

    return result
}

private fun parseHeadingLine(text: String, lineStart: Int, lineEnd: Int): Pair<String, Int>? {
    if (lineStart >= lineEnd || text[lineStart] != '=') return null
    val rawLine = text.substring(lineStart, lineEnd)
    val stripped = TRAILING_HTML_COMMENTS_REGEX.replace(rawLine, "").trimEnd(' ', '\t')
    if (stripped.length < 3 || !stripped.endsWith('=')) return null

    var openEquals = 0
    while (openEquals < stripped.length && openEquals < 6 && stripped[openEquals] == '=') {
        openEquals++
    }
    var closeEquals = 0
    while (closeEquals < stripped.length && closeEquals < 6 && stripped[stripped.length - 1 - closeEquals] == '=') {
        closeEquals++
    }
    val level = minOf(openEquals, closeEquals)
    if (level < 1 || level * 2 >= stripped.length) return null

    val inner = stripped.substring(level, stripped.length - level).trim()
    if (inner.isEmpty()) return null
    val cleaned = cleanHeadingWikitext(inner)
    if (cleaned.isEmpty()) return null
    return cleaned to level
}

private fun cleanHeadingWikitext(raw: String): String {
    val noComments = raw.replace(Regex("""<!--[\s\S]*?-->"""), "")
    val noLinks = WIKILINK_DISPLAY_REGEX.replace(noComments, "$1")
    val noQuotes = BOLD_ITALIC_REGEX.replace(noLinks, "")
    return cleanHtmlText(noQuotes)
}

private fun cleanHtmlText(raw: String): String {
    if (raw.isBlank()) return ""
    val noTags = HTML_TAG_STRIP_REGEX.replace(raw, "")
    val unescaped = if (noTags.contains('&')) Parser.unescapeEntities(noTags, false) else noTags
    return MULTI_WHITESPACE_REGEX.replace(unescaped, " ").trim()
}

private fun normalizeHeadingForMatch(raw: String): String =
    MULTI_WHITESPACE_REGEX.replace(raw.trim(), " ").lowercase(Locale.ROOT)

private fun findLineEnd(text: String, start: Int): Int {
    var i = start
    while (i < text.length && text[i] != '\n' && text[i] != '\r') {
        i++
    }
    return i
}

private fun advancePastLineEnd(text: String, lineEnd: Int): Int {
    if (lineEnd >= text.length) return text.length
    return if (text[lineEnd] == '\r' && lineEnd + 1 < text.length && text[lineEnd + 1] == '\n') {
        lineEnd + 2
    } else {
        lineEnd + 1
    }
}

private fun countNewlinesInSpan(
    text: String,
    start: Int,
    end: Int,
    initialLineStart: Int
): Pair<Int, Int> {
    var added = 0
    var lastLineStart = initialLineStart
    var i = start
    while (i < end) {
        if (text[i] == '\r') {
            added++
            i += if (i + 1 < end && text[i + 1] == '\n') 2 else 1
            lastLineStart = i
        } else if (text[i] == '\n') {
            added++
            i += 1
            lastLineStart = i
        } else {
            i += 1
        }
    }
    return added to lastLineStart
}

/**
 * Computes client-side native parser performance & UI capability metrics for the Preview
 * diagnostics card (pure Kotlin, JVM-testable).
 */
fun computeAppParseDiagnostics(
    html: String,
    blocks: List<WikiBlock>,
    parseDurationMs: Long,
    networkDurationMs: Long = -1L,
    footnoteCount: Int = 0
): Pair<List<PreviewResourceMetric>, String?> {
    if (html.isEmpty() && blocks.isEmpty()) return emptyList<PreviewResourceMetric>() to null

    val safeParseMs = parseDurationMs.coerceAtLeast(1L)
    val htmlBytes = html.toByteArray(Charsets.UTF_8).size
    var totalBlocks = 0
    var specializedBlocks = 0
    var complexBlocks = 0
    var maxDepth = if (blocks.isNotEmpty()) 1 else 0
    val distinctTypes = HashSet<String>()

    fun walk(list: List<WikiBlock>, depth: Int) {
        if (list.isNotEmpty() && depth > maxDepth) maxDepth = depth
        for (block in list) {
            totalBlocks++
            distinctTypes.add(block::class.simpleName ?: "Block")
            if (isSpecializedNativeBlock(block)) specializedBlocks++
            if (isComplexLayoutBlock(block)) complexBlocks++
            when (block) {
                is WikiBlock.Collapsible -> walk(block.blocks, depth + 1)
                is WikiBlock.Tabber -> block.tabs.forEach { tab -> walk(tab.blocks, depth + 1) }
                else -> Unit
            }
        }
    }
    walk(blocks, 1)

    val metrics = ArrayList<PreviewResourceMetric>(6)

    // 1. Local native parse latency
    val parseRatio = (safeParseMs / 500f).coerceIn(0f, 1f)
    val parseLevel = when {
        safeParseMs >= 500L -> PreviewResourceWarningLevel.CRITICAL
        safeParseMs >= 200L -> PreviewResourceWarningLevel.WARNING
        else -> PreviewResourceWarningLevel.NORMAL
    }
    metrics.add(
        PreviewResourceMetric(
            key = "app_parse_time",
            label = "本地解析耗时",
            valueText = formatDurationMs(safeParseMs),
            usageRatio = parseRatio,
            level = parseLevel
        )
    )

    // 2. Network + server round-trip latency (for contrast with local parse time)
    if (networkDurationMs >= 0L) {
        val netLevel = when {
            networkDurationMs >= 3000L -> PreviewResourceWarningLevel.CRITICAL
            networkDurationMs >= 1500L -> PreviewResourceWarningLevel.WARNING
            else -> PreviewResourceWarningLevel.NORMAL
        }
        metrics.add(
            PreviewResourceMetric(
                key = "app_network_time",
                label = "接口响应耗时",
                valueText = formatDurationMs(networkDurationMs),
                usageRatio = (networkDurationMs / 3000f).coerceIn(0f, 1f),
                level = netLevel
            )
        )
    }

    // 3. Parse throughput & raw HTML payload size
    val bytesPerSec = htmlBytes.toDouble() / (safeParseMs.toDouble() / 1000.0)
    metrics.add(
        PreviewResourceMetric(
            key = "app_parse_throughput",
            label = "解析吞吐速率",
            valueText = "${formatCompactByteSize(htmlBytes)} · ${formatThroughput(bytesPerSec)}",
            usageRatio = null,
            level = PreviewResourceWarningLevel.NORMAL
        )
    )

    // 4. Native UI component output scale
    val blockRatio = (totalBlocks / 400f).coerceIn(0f, 1f)
    val blockLevel = when {
        totalBlocks >= 400 -> PreviewResourceWarningLevel.CRITICAL
        totalBlocks >= 250 -> PreviewResourceWarningLevel.WARNING
        else -> PreviewResourceWarningLevel.NORMAL
    }
    val footnoteSuffix = if (footnoteCount > 0) " · ${footnoteCount} 注释" else ""
    metrics.add(
        PreviewResourceMetric(
            key = "app_block_count",
            label = "界面组件产出",
            valueText = "${totalBlocks} 块 · ${distinctTypes.size} 类组件$footnoteSuffix",
            usageRatio = blockRatio,
            level = blockLevel
        )
    )

    // 5. Native template / rich component recognition ratio
    val specializedRatio = if (totalBlocks > 0) {
        (specializedBlocks.toFloat() / totalBlocks.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val specializedPct = (specializedRatio * 100f).toInt()
    metrics.add(
        PreviewResourceMetric(
            key = "app_native_components",
            label = "原生组件识别",
            valueText = "${specializedBlocks} 项 · 占 ${specializedPct}%",
            usageRatio = specializedRatio,
            level = PreviewResourceWarningLevel.NORMAL
        )
    )

    // 6. Complex container load & nesting depth
    val complexRatio = (complexBlocks / 30f).coerceIn(0f, 1f)
    val complexLevel = when {
        complexBlocks >= 35 || maxDepth >= 5 -> PreviewResourceWarningLevel.CRITICAL
        complexBlocks >= 20 || maxDepth >= 4 -> PreviewResourceWarningLevel.WARNING
        else -> PreviewResourceWarningLevel.NORMAL
    }
    metrics.add(
        PreviewResourceMetric(
            key = "app_complex_blocks",
            label = "复杂结构负载",
            valueText = "${complexBlocks} 项 · 嵌套 ${maxDepth} 层",
            usageRatio = complexRatio,
            level = complexLevel
        )
    )

    val badge = "本地解析 ${formatDurationMs(safeParseMs)}"
    return metrics to badge
}

private fun isSpecializedNativeBlock(block: WikiBlock): Boolean = when (block) {
    is WikiBlock.Paragraph,
    is WikiBlock.Heading,
    is WikiBlock.ListBlock,
    is WikiBlock.DefinitionList,
    is WikiBlock.Quote,
    is WikiBlock.Poem,
    is WikiBlock.ImageFigure,
    is WikiBlock.DataTable,
    is WikiBlock.Collapsible,
    is WikiBlock.Divider -> false
    else -> true
}

private fun isComplexLayoutBlock(block: WikiBlock): Boolean = when (block) {
    is WikiBlock.DataTable,
    is WikiBlock.Infobox,
    is WikiBlock.Tabber,
    is WikiBlock.Gallery,
    is WikiBlock.NavboxCard,
    is WikiBlock.AlbumTracklist,
    is WikiBlock.LyricsTrackInfo,
    is WikiBlock.Collapsible,
    is WikiBlock.CodeBlock,
    is WikiBlock.BilingualSection,
    is WikiBlock.VolumeInfoCatalog,
    is WikiBlock.TranslationTable,
    is WikiBlock.BoothDirectory -> true
    else -> false
}

private fun formatDurationMs(ms: Long): String = when {
    ms >= 1000L -> String.format(Locale.US, "%.2f s", ms / 1000.0)
    else -> "$ms ms"
}

private fun formatCompactByteSize(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatThroughput(bytesPerSec: Double): String = when {
    bytesPerSec >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
    bytesPerSec >= 1024.0 -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
    else -> "${bytesPerSec.toInt()} B/s"
}
