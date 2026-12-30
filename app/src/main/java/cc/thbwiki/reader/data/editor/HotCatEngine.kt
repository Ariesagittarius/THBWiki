package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiTargetRef

@Immutable
data class HotCatCategoryMatch(
    val rawMatch: String,
    val namespacePrefix: String,
    val categoryName: String,
    val canonicalKey: String,
    val sortKey: String?,
    val startOffset: Int,
    val endOffset: Int
)

@Immutable
data class HotCatEditableCategory(
    val name: String,
    val canonicalKey: String,
    val sortKey: String?,
    val occurrenceCount: Int,
    val isHidden: Boolean = false
)

@Immutable
data class HotCatReadOnlyCategory(
    val name: String,
    val canonicalKey: String,
    val isHidden: Boolean = false
)

@Immutable
data class HotCatPageCategoryAnalysis(
    val editableCategories: List<HotCatEditableCategory>,
    val templateCategories: List<HotCatReadOnlyCategory>,
    val sourceMatches: List<HotCatCategoryMatch>
)

@Immutable
sealed interface HotCatOperation {
    @Immutable
    data class Add(
        val categoryName: String,
        val sortKey: String? = null
    ) : HotCatOperation

    @Immutable
    data class Remove(
        val categoryName: String
    ) : HotCatOperation

    @Immutable
    data class Replace(
        val oldCategoryName: String,
        val newCategoryName: String,
        val newSortKey: String? = null,
        val preserveOriginalSortKey: Boolean = true
    ) : HotCatOperation

    @Immutable
    data class ChangeSortKey(
        val categoryName: String,
        val newSortKey: String?
    ) : HotCatOperation
}

@Immutable
data class HotCatApplyResult(
    val updatedWikitext: String,
    val appliedOperations: List<HotCatOperation>,
    val editSummary: String,
    val hasChanges: Boolean
)

/**
 * Pure-Kotlin, zero-Android-dependency category manipulation engine modeled strictly after
 * THBWiki's `MediaWiki:Gadget-HotCat.js` (Wikimedia Commons HotCat v2.x architecture):
 *
 * - Masks `<!-- ... -->`, `<nowiki>`, `<pre>`, `<syntaxhighlight>`, and `<source>` blocks with
 *   equal-length spaces (preserving 1:1 character offsets and line breaks).
 * - Matches `[[分类:...]]`, `[[分類:...]]`, and `[[Category:...]]` (case-insensitive for `Category`)
 *   with optional bidi/horizontal whitespace and `|sortKey`, ignoring colon-escaped `[[:分类:...]]`.
 * - Enforces MediaWiki title canonicalization (space == underscore, ASCII first-character case folding).
 * - Distinguishes source-direct editable categories from template-transcluded read-only categories.
 * - Executes single and batched Add / Remove / Replace / ChangeSortKey operations with HotCat
 *   whitespace/newline cleanup, sortKey preservation, duplicate prevention, and `{{Uncategorized}}` cleanup.
 */
object HotCatEngine {

    const val CANONICAL_CATEGORY_NAMESPACE = "分类"
    const val HOTCAT_SUMMARY_SUFFIX = "（通过[[帮助:Gadget-HotCat|HotCat]]）"
    const val MAX_SUMMARY_LENGTH = 200

    private val VERBATIM_CATEGORY_MASK_TAGS = listOf(
        "nowiki",
        "pre",
        "syntaxhighlight",
        "source"
    )

    // Horizontal whitespace + Unicode bidi / zero-width control chars allowed inside category tags
    private const val HORIZONTAL_OR_BIDI =
        "[ \\t\\u200E\\u200F\\u202A-\\u202E\\u2066-\\u2069\\u200B\\uFEFF]*"

    private val CATEGORY_TAG_REGEX = Regex(
        pattern = "\\[\\[$HORIZONTAL_OR_BIDI(分类|分類|[Cc][Aa][Tt][Ee][Gg][Oo][Rr][Yy])$HORIZONTAL_OR_BIDI:$HORIZONTAL_OR_BIDI([^\\n\\r\\]|]+?)(?:\\|([^\\n\\r\\]]*))?\\]\\]"
    )

    private val UNCATEGORIZED_TEMPLATE_REGEX = Regex(
        pattern = "\\{\\{[ \\t]*(?:Template:|模板:)?(?:Uncategorized|Uncat|未分类|無分類)[ \\t]*(?:\\|[^\\r\\n}]*)?\\}\\}",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    /**
     * Gate matching `hotcat.js`'s `disable()` rules:
     * Disabled on special/virtual namespaces (`ns < 0`), MediaWiki (`ns = 8`), Template (`ns = 10`),
     * Module (`ns = 828`), Flow Topic (`ns = 2600`), and `.js` / `.css` / `.json` code/data pages.
     */
    fun isSupportedForPage(
        title: String,
        namespaceId: Int? = null
    ): Boolean {
        val cleanTitle = WikiTargetRef.parse(title).pageTitle.trim()
        if (cleanTitle.isEmpty()) return false
        val effectiveNs = namespaceId ?: WikiNamespaceMapper.resolveNamespaceId(cleanTitle)
        if (effectiveNs < 0 ||
            effectiveNs == 8 ||
            effectiveNs == 10 ||
            effectiveNs == 828 ||
            effectiveNs == 2600
        ) {
            return false
        }
        val lower = cleanTitle.lowercase()
        if (lower.endsWith(".js") || lower.endsWith(".css") || lower.endsWith(".json")) {
            return false
        }
        return true
    }

    /**
     * Replaces non-category verbatim/comment regions (`<!-- ... -->`, `<nowiki>`, `<pre>`,
     * `<syntaxhighlight>`, `<source>`) with spaces while preserving `\r`/`\n` and exact 1:1
     * character offsets (`result.length == wikitext.length`).
     */
    fun maskNonCategoryRegions(wikitext: String): String {
        if (wikitext.isEmpty()) return wikitext
        val chars = wikitext.toCharArray()
        val len = chars.size
        var i = 0
        while (i < len) {
            if (startsWithAt(chars, "<!--", i, len)) {
                val closeStart = indexOfIgnoreCase(chars, "-->", i + 4, len)
                val end = if (closeStart >= 0) closeStart + 3 else len
                blankRangePreservingNewlines(chars, i, end)
                i = end
                continue
            }
            if (chars[i] == '<') {
                val maskedEnd = tryMaskVerbatimTag(chars, i, len)
                if (maskedEnd > i) {
                    i = maskedEnd
                    continue
                }
            }
            i++
        }
        return String(chars)
    }

    /**
     * Normalizes a category name (without namespace prefix): strips bidi marks, converts `'_'`
     * to `' '`, collapses consecutive whitespace, and trims edges.
     */
    fun normalizeCategoryName(raw: String): String {
        if (raw.isEmpty()) return ""
        val sb = StringBuilder(raw.length)
        var lastWasSpace = false
        for (ch in raw) {
            if (isBidiOrZeroWidth(ch)) continue
            val mapped = if (ch == '_' || ch == '\t' || ch == '\n' || ch == '\r') ' ' else ch
            if (mapped == ' ') {
                if (sb.isNotEmpty() && !lastWasSpace) {
                    sb.append(' ')
                    lastWasSpace = true
                }
            } else {
                sb.append(mapped)
                lastWasSpace = false
            }
        }
        if (sb.isNotEmpty() && sb[sb.length - 1] == ' ') {
            sb.setLength(sb.length - 1)
        }
        return sb.toString()
    }

    /**
     * Strips one leading `分类:` / `分類:` / `Category:` (and optional `:`) prefix if present,
     * then normalizes the category name.
     */
    fun stripCategoryNamespacePrefix(raw: String): String {
        var s = stripBidiChars(raw).trim()
        if (s.startsWith(":")) {
            s = s.substring(1).trim()
        }
        for (prefix in listOf("分类:", "分類:", "Category:", "category:")) {
            val colonIdx = s.indexOf(':')
            if (colonIdx > 0) {
                val nsPart = s.substring(0, colonIdx).trim()
                if (nsPart == "分类" || nsPart == "分類" || nsPart.equals("Category", ignoreCase = true)) {
                    return normalizeCategoryName(s.substring(colonIdx + 1))
                }
            }
            if (s.startsWith(prefix, ignoreCase = true)) {
                return normalizeCategoryName(s.substring(prefix.length))
            }
        }
        return normalizeCategoryName(s)
    }

    /**
     * MediaWiki canonical comparison key: normalizes spaces/underscores and folds ASCII first
     * letter to uppercase (`wgCapitalLinks = true`), keeping subsequent characters case-sensitive.
     */
    fun canonicalComparisonKey(rawName: String): String {
        val clean = normalizeCategoryName(rawName)
        if (clean.isEmpty()) return ""
        val first = clean[0]
        return if (first in 'a'..'z') {
            first.uppercaseChar() + clean.substring(1)
        } else {
            clean
        }
    }

    /**
     * Finds all genuine category membership tags in [wikitext] (ignoring comments, verbatim tags,
     * and `[[:分类:...]]` inline links).
     */
    fun findCategoryMatches(wikitext: String): List<HotCatCategoryMatch> {
        if (wikitext.isEmpty()) return emptyList()
        val masked = maskNonCategoryRegions(wikitext)
        val matches = ArrayList<HotCatCategoryMatch>()
        for (m in CATEGORY_TAG_REGEX.findAll(masked)) {
            val nsPrefix = m.groupValues[1]
            val rawCat = m.groupValues[2]
            val cleanCat = normalizeCategoryName(rawCat)
            if (cleanCat.isEmpty()) continue
            val sortKey = m.groups[3]?.value
            val start = m.range.first
            val end = m.range.last + 1
            matches.add(
                HotCatCategoryMatch(
                    rawMatch = wikitext.substring(start, end),
                    namespacePrefix = nsPrefix,
                    categoryName = cleanCat,
                    canonicalKey = canonicalComparisonKey(cleanCat),
                    sortKey = sortKey,
                    startOffset = start,
                    endOffset = end
                )
            )
        }
        return matches
    }

    /**
     * Separates source-direct categories (editable/removable in page wikitext) from
     * template-transcluded categories (read-only on this page).
     */
    fun classifyPageCategories(
        wikitext: String,
        renderedVisibleCategories: List<String>,
        renderedHiddenCategories: List<String> = emptyList()
    ): HotCatPageCategoryAnalysis {
        val sourceMatches = findCategoryMatches(wikitext)
        val hiddenKeySet = renderedHiddenCategories
            .mapNotNull { canonicalComparisonKey(stripCategoryNamespacePrefix(it)).takeIf(String::isNotEmpty) }
            .toSet()

        val groupedSource = LinkedHashMap<String, MutableList<HotCatCategoryMatch>>()
        for (match in sourceMatches) {
            groupedSource.getOrPut(match.canonicalKey) { mutableListOf() }.add(match)
        }

        val editable = groupedSource.map { (key, list) ->
            val first = list.first()
            HotCatEditableCategory(
                name = first.categoryName,
                canonicalKey = key,
                sortKey = first.sortKey,
                occurrenceCount = list.size,
                isHidden = key in hiddenKeySet
            )
        }

        val templateOnly = ArrayList<HotCatReadOnlyCategory>()
        val seenTemplateKeys = HashSet<String>()

        fun addReadOnlyIfMissing(raw: String, isHidden: Boolean) {
            val clean = stripCategoryNamespacePrefix(raw)
            if (clean.isEmpty()) return
            val key = canonicalComparisonKey(clean)
            if (key in groupedSource) return
            if (seenTemplateKeys.add(key)) {
                templateOnly.add(
                    HotCatReadOnlyCategory(
                        name = clean,
                        canonicalKey = key,
                        isHidden = isHidden || key in hiddenKeySet
                    )
                )
            }
        }

        renderedVisibleCategories.forEach { addReadOnlyIfMissing(it, isHidden = false) }
        renderedHiddenCategories.forEach { addReadOnlyIfMissing(it, isHidden = true) }

        return HotCatPageCategoryAnalysis(
            editableCategories = editable,
            templateCategories = templateOnly,
            sourceMatches = sourceMatches
        )
    }

    /**
     * Applies one or more [operations] sequentially onto [wikitext] following `hotcat.js`
     * semantics: duplicate prevention, sortKey preservation on Replace, full-match removal with
     * line/whitespace cleanup, insertion after the last existing category, and `{{Uncategorized}}`
     * removal when a non-hidden category is added.
     */
    fun applyCategoryOperations(
        wikitext: String,
        operations: List<HotCatOperation>,
        hiddenCategories: Set<String> = emptySet()
    ): HotCatApplyResult {
        if (operations.isEmpty()) {
            return HotCatApplyResult(
                updatedWikitext = wikitext,
                appliedOperations = emptyList(),
                editSummary = "",
                hasChanges = false
            )
        }

        val hiddenKeys = hiddenCategories
            .mapNotNull { canonicalComparisonKey(stripCategoryNamespacePrefix(it)).takeIf(String::isNotEmpty) }
            .toSet()
        val lineBreak = if (wikitext.contains("\r\n")) "\r\n" else "\n"
        var current = wikitext
        val appliedOps = ArrayList<HotCatOperation>(operations.size)
        var addedNonHiddenCategory = false

        for (op in operations) {
            when (op) {
                is HotCatOperation.Add -> {
                    val cleanName = stripCategoryNamespacePrefix(op.categoryName)
                    if (cleanName.isEmpty()) continue
                    val targetKey = canonicalComparisonKey(cleanName)
                    val matches = findCategoryMatches(current)
                    if (matches.any { it.canonicalKey == targetKey }) {
                        // cat_exists: never insert duplicate category
                        continue
                    }
                    val formatted = formatCategoryTag(cleanName, op.sortKey)
                    current = insertCategoryTag(current, matches, formatted, lineBreak)
                    appliedOps.add(HotCatOperation.Add(cleanName, op.sortKey))
                    if (targetKey !in hiddenKeys) {
                        addedNonHiddenCategory = true
                    }
                }

                is HotCatOperation.Remove -> {
                    val cleanName = stripCategoryNamespacePrefix(op.categoryName)
                    if (cleanName.isEmpty()) continue
                    val targetKey = canonicalComparisonKey(cleanName)
                    val matches = findCategoryMatches(current).filter { it.canonicalKey == targetKey }
                    if (matches.isEmpty()) continue
                    var updated = current
                    for (m in matches.asReversed()) {
                        updated = removeSpanWithHotCatCleanup(updated, m.startOffset, m.endOffset, lineBreak)
                    }
                    current = updated
                    appliedOps.add(HotCatOperation.Remove(cleanName))
                }

                is HotCatOperation.Replace -> {
                    val cleanOld = stripCategoryNamespacePrefix(op.oldCategoryName)
                    val cleanNew = stripCategoryNamespacePrefix(op.newCategoryName)
                    if (cleanOld.isEmpty() || cleanNew.isEmpty()) continue
                    val oldKey = canonicalComparisonKey(cleanOld)
                    val newKey = canonicalComparisonKey(cleanNew)
                    val allMatches = findCategoryMatches(current)
                    val oldMatches = allMatches.filter { it.canonicalKey == oldKey }
                    if (oldMatches.isEmpty()) continue

                    val newAlreadyExists = newKey != oldKey && allMatches.any { it.canonicalKey == newKey }
                    if (newAlreadyExists) {
                        var updated = current
                        for (m in oldMatches.asReversed()) {
                            updated = removeSpanWithHotCatCleanup(updated, m.startOffset, m.endOffset, lineBreak)
                        }
                        current = updated
                        appliedOps.add(
                            HotCatOperation.Replace(
                                oldCategoryName = cleanOld,
                                newCategoryName = cleanNew,
                                newSortKey = op.newSortKey,
                                preserveOriginalSortKey = op.preserveOriginalSortKey
                            )
                        )
                    } else {
                        val first = oldMatches.first()
                        val effectiveSortKey = when {
                            op.newSortKey != null -> op.newSortKey
                            op.preserveOriginalSortKey -> first.sortKey
                            else -> null
                        }
                        if (oldKey == newKey && first.sortKey == effectiveSortKey && oldMatches.size == 1) {
                            continue
                        }
                        var updated = current
                        // Remove duplicate occurrences of old category after the first one
                        for (dup in oldMatches.drop(1).asReversed()) {
                            updated = removeSpanWithHotCatCleanup(updated, dup.startOffset, dup.endOffset, lineBreak)
                        }
                        val replacementTag = formatCategoryTag(cleanNew, effectiveSortKey)
                        updated = updated.substring(0, first.startOffset) +
                            replacementTag +
                            updated.substring(first.endOffset)
                        current = updated
                        appliedOps.add(
                            HotCatOperation.Replace(
                                oldCategoryName = cleanOld,
                                newCategoryName = cleanNew,
                                newSortKey = effectiveSortKey,
                                preserveOriginalSortKey = op.preserveOriginalSortKey
                            )
                        )
                        if (newKey != oldKey && newKey !in hiddenKeys) {
                            addedNonHiddenCategory = true
                        }
                    }
                }

                is HotCatOperation.ChangeSortKey -> {
                    val cleanName = stripCategoryNamespacePrefix(op.categoryName)
                    if (cleanName.isEmpty()) continue
                    val targetKey = canonicalComparisonKey(cleanName)
                    val matches = findCategoryMatches(current).filter { it.canonicalKey == targetKey }
                    if (matches.isEmpty()) continue
                    val first = matches.first()
                    if (first.sortKey == op.newSortKey && matches.size == 1) continue
                    var updated = current
                    for (dup in matches.drop(1).asReversed()) {
                        updated = removeSpanWithHotCatCleanup(updated, dup.startOffset, dup.endOffset, lineBreak)
                    }
                    val replacementTag = formatCategoryTag(first.categoryName, op.newSortKey)
                    current = updated.substring(0, first.startOffset) +
                        replacementTag +
                        updated.substring(first.endOffset)
                    appliedOps.add(HotCatOperation.ChangeSortKey(first.categoryName, op.newSortKey))
                }
            }
        }

        if (addedNonHiddenCategory) {
            current = removeUncategorizedTemplates(current, lineBreak)
        }

        val hasChanges = current != wikitext
        val summary = if (hasChanges) buildEditSummary(appliedOps) else ""
        return HotCatApplyResult(
            updatedWikitext = current,
            appliedOperations = appliedOps,
            editSummary = summary,
            hasChanges = hasChanges
        )
    }

    /**
     * Generates a concise, MediaWiki-compliant HotCat edit summary (`<= 200` chars).
     * Automatically switches to compact counts (`−X +Y ±Z`) when the detailed summary exceeds [maxLength].
     */
    fun buildEditSummary(
        operations: List<HotCatOperation>,
        maxLength: Int = MAX_SUMMARY_LENGTH
    ): String {
        if (operations.isEmpty()) return ""
        val detailed = if (operations.size == 1) {
            when (val op = operations.first()) {
                is HotCatOperation.Add -> "添加[[分类:${stripCategoryNamespacePrefix(op.categoryName)}]]"
                is HotCatOperation.Remove -> "移除[[分类:${stripCategoryNamespacePrefix(op.categoryName)}]]"
                is HotCatOperation.Replace -> {
                    val oldClean = stripCategoryNamespacePrefix(op.oldCategoryName)
                    val newClean = stripCategoryNamespacePrefix(op.newCategoryName)
                    if (canonicalComparisonKey(oldClean) == canonicalComparisonKey(newClean)) {
                        "修改[[分类:$newClean]]排序键"
                    } else {
                        "修改[[分类:$oldClean]]→[[分类:$newClean]]"
                    }
                }
                is HotCatOperation.ChangeSortKey -> {
                    "修改[[分类:${stripCategoryNamespacePrefix(op.categoryName)}]]排序键"
                }
            }
        } else {
            operations.joinToString("；") { op ->
                when (op) {
                    is HotCatOperation.Remove -> "−[[分类:${stripCategoryNamespacePrefix(op.categoryName)}]]"
                    is HotCatOperation.Add -> "+[[分类:${stripCategoryNamespacePrefix(op.categoryName)}]]"
                    is HotCatOperation.Replace -> {
                        val oldClean = stripCategoryNamespacePrefix(op.oldCategoryName)
                        val newClean = stripCategoryNamespacePrefix(op.newCategoryName)
                        if (canonicalComparisonKey(oldClean) == canonicalComparisonKey(newClean)) {
                            "±[[分类:$newClean]]"
                        } else {
                            "±[[分类:$oldClean]]→[[分类:$newClean]]"
                        }
                    }
                    is HotCatOperation.ChangeSortKey -> "±[[分类:${stripCategoryNamespacePrefix(op.categoryName)}]]"
                }
            }
        }

        val full = "$detailed$HOTCAT_SUMMARY_SUFFIX"
        if (full.length <= maxLength) {
            return full
        }

        var removedCount = 0
        var addedCount = 0
        var modifiedCount = 0
        for (op in operations) {
            when (op) {
                is HotCatOperation.Remove -> removedCount++
                is HotCatOperation.Add -> addedCount++
                is HotCatOperation.Replace,
                is HotCatOperation.ChangeSortKey -> modifiedCount++
            }
        }
        val compactParts = buildList {
            if (removedCount > 0) add("−$removedCount")
            if (addedCount > 0) add("+$addedCount")
            if (modifiedCount > 0) add("±$modifiedCount")
        }
        val compactBody = if (compactParts.isEmpty()) {
            "调整分类"
        } else {
            "批量调整分类（${compactParts.joinToString(" ")}）"
        }
        val compactFull = "$compactBody$HOTCAT_SUMMARY_SUFFIX"
        return if (compactFull.length <= maxLength) {
            compactFull
        } else {
            compactFull.take(maxLength)
        }
    }

    private fun formatCategoryTag(cleanName: String, sortKey: String?): String =
        if (sortKey != null) {
            "[[$CANONICAL_CATEGORY_NAMESPACE:$cleanName|$sortKey]]"
        } else {
            "[[$CANONICAL_CATEGORY_NAMESPACE:$cleanName]]"
        }

    /**
     * `hotcat.js` `find_insertionpoint`:
     * - When existing categories exist, inserts after the last category on a new line.
     * - When no categories exist, appends at the end of the document with clean blank-line separation.
     */
    private fun insertCategoryTag(
        text: String,
        existingMatches: List<HotCatCategoryMatch>,
        tag: String,
        lineBreak: String
    ): String {
        if (existingMatches.isNotEmpty()) {
            val last = existingMatches.last()
            val insertAt = last.endOffset
            return text.substring(0, insertAt) + lineBreak + tag + text.substring(insertAt)
        }
        if (text.isBlank()) {
            return tag
        }
        val trimmedEnd = text.trimEnd('\r', '\n', ' ', '\t')
        return if (trimmedEnd.isEmpty()) {
            tag
        } else {
            "$trimmedEnd$lineBreak$lineBreak$tag"
        }
    }

    private fun removeUncategorizedTemplates(text: String, lineBreak: String): String {
        val masked = maskNonCategoryRegions(text)
        val matches = UNCATEGORIZED_TEMPLATE_REGEX.findAll(masked).toList()
        if (matches.isEmpty()) return text
        var current = text
        for (m in matches.asReversed()) {
            current = removeSpanWithHotCatCleanup(current, m.range.first, m.range.last + 1, lineBreak)
        }
        return current
    }

    /**
     * Replicates `hotcat.js` whitespace & blank-line collapsing when removing a category tag:
     * - Standalone category line: removes the entire line (and collapses 3+ adjacent newlines down
     *   to 2 newlines, or trims dangling trailing blank lines when removing the final line).
     * - Inline category tag: cleans up adjacent duplicate spaces without eating surrounding prose.
     */
    private fun removeSpanWithHotCatCleanup(
        text: String,
        start: Int,
        end: Int,
        lineBreak: String
    ): String {
        val lineStart = findLineStart(text, start)
        val lineEnd = findLineEnd(text, end)
        val onlyWsBefore = isOnlyHorizontalWs(text, lineStart, start)
        val onlyWsAfter = isOnlyHorizontalWs(text, end, lineEnd)

        if (onlyWsBefore && onlyWsAfter) {
            if (lineEnd < text.length) {
                val nlLen = newlineLengthAt(text, lineEnd)
                var updated = text.substring(0, lineStart) + text.substring(lineEnd + nlLen)
                if (lineStart == 0) {
                    // Do not leave leading blank lines if the very first line was removed
                    updated = updated.trimStart('\r', '\n')
                } else {
                    updated = collapseExcessNewlinesAround(updated, lineStart, lineBreak)
                    // If removing the line left only whitespace/newlines at EOF, trim trailing blank lines
                    if (isOnlyWhitespace(updated, lineStart, updated.length)) {
                        updated = updated.trimEnd('\r', '\n', ' ', '\t')
                    }
                }
                return updated
            } else {
                // Standalone line at the very end of the document
                var cutFrom = lineStart
                while (cutFrom > 0 && isLineBreakChar(text[cutFrom - 1])) {
                    // Stop once we reach non-whitespace content on a preceding line,
                    // keeping at most zero trailing newlines if preceding line ended right before blank lines
                    var scan = cutFrom - 1
                    while (scan > 0 && (text[scan - 1] == ' ' || text[scan - 1] == '\t')) {
                        scan--
                    }
                    if (scan == 0 || isLineBreakChar(text[scan - 1])) {
                        // Preceding line is blank: absorb it
                        cutFrom = scan
                    } else {
                        // Preceding line has content; strip just the newline separating it from this EOF category
                        cutFrom--
                        if (cutFrom > 0 && text[cutFrom] == '\n' && text[cutFrom - 1] == '\r') {
                            cutFrom--
                        }
                        break
                    }
                }
                // Check if there are still trailing blank lines right before cutFrom
                val result = text.substring(0, cutFrom)
                return result.trimEnd('\r', '\n')
            }
        }

        // Inline removal on a shared line
        var wsBefore = 0
        while (start - wsBefore > lineStart &&
            (text[start - wsBefore - 1] == ' ' || text[start - wsBefore - 1] == '\t')
        ) {
            wsBefore++
        }
        var wsAfter = 0
        while (end + wsAfter < lineEnd &&
            (text[end + wsAfter] == ' ' || text[end + wsAfter] == '\t')
        ) {
            wsAfter++
        }

        return when {
            start == lineStart -> text.substring(0, start) + text.substring(end + wsAfter)
            end == lineEnd -> text.substring(0, start - wsBefore) + text.substring(end)
            wsBefore > 0 && wsAfter > 0 -> text.substring(0, start) + text.substring(end + wsAfter)
            else -> text.substring(0, start) + text.substring(end)
        }
    }

    private fun collapseExcessNewlinesAround(
        text: String,
        pivot: Int,
        lineBreak: String
    ): String {
        val safePivot = pivot.coerceIn(0, text.length)
        var left = safePivot
        while (left > 0 && (text[left - 1] == '\r' || text[left - 1] == '\n' || text[left - 1] == ' ' || text[left - 1] == '\t')) {
            // Only absorb blank lines (lines with no non-ws content)
            val prevLineStart = findLineStart(text, left - 1)
            if (isOnlyHorizontalWs(text, prevLineStart, left - 1) && isLineBreakChar(text[left - 1])) {
                left = prevLineStart
            } else {
                break
            }
        }
        var right = safePivot
        while (right < text.length && (text[right] == '\r' || text[right] == '\n' || text[right] == ' ' || text[right] == '\t')) {
            val nlLen = newlineLengthAt(text, right)
            if (nlLen > 0) {
                right += nlLen
            } else {
                val curLineEnd = findLineEnd(text, right)
                if (curLineEnd < text.length && isOnlyHorizontalWs(text, right, curLineEnd)) {
                    right = curLineEnd + newlineLengthAt(text, curLineEnd)
                } else {
                    break
                }
            }
        }
        // Count how many line breaks exist in [left, right)
        var nlCount = 0
        var idx = left
        while (idx < right) {
            val nlLen = newlineLengthAt(text, idx)
            if (nlLen > 0) {
                nlCount++
                idx += nlLen
            } else {
                idx++
            }
        }
        if (nlCount <= 2) return text
        return text.substring(0, left) + lineBreak + lineBreak + text.substring(right)
    }

    private fun findLineStart(text: String, pos: Int): Int {
        var i = pos.coerceIn(0, text.length)
        while (i > 0 && text[i - 1] != '\n' && text[i - 1] != '\r') {
            i--
        }
        return i
    }

    private fun findLineEnd(text: String, pos: Int): Int {
        var i = pos.coerceIn(0, text.length)
        while (i < text.length && text[i] != '\n' && text[i] != '\r') {
            i++
        }
        return i
    }

    private fun isOnlyHorizontalWs(text: String, start: Int, end: Int): Boolean {
        for (i in start until end) {
            if (text[i] != ' ' && text[i] != '\t') return false
        }
        return true
    }

    private fun isOnlyWhitespace(text: String, start: Int, end: Int): Boolean {
        for (i in start until end) {
            val c = text[i]
            if (c != ' ' && c != '\t' && c != '\r' && c != '\n') return false
        }
        return true
    }

    private fun isLineBreakChar(c: Char): Boolean = c == '\n' || c == '\r'

    private fun newlineLengthAt(text: String, pos: Int): Int {
        if (pos < 0 || pos >= text.length) return 0
        return when {
            text[pos] == '\r' && pos + 1 < text.length && text[pos + 1] == '\n' -> 2
            text[pos] == '\r' || text[pos] == '\n' -> 1
            else -> 0
        }
    }

    private fun tryMaskVerbatimTag(chars: CharArray, index: Int, limit: Int): Int {
        for (tag in VERBATIM_CATEGORY_MASK_TAGS) {
            val afterName = index + 1 + tag.length
            if (afterName <= limit && startsWithIgnoreCaseAt(chars, tag, index + 1, limit)) {
                val boundary = if (afterName < limit) chars[afterName] else null
                if (boundary == null || (!boundary.isLetterOrDigit() && boundary != '-' && boundary != '_')) {
                    val openEnd = findTagEnd(chars, afterName, limit)
                    if (openEnd < 0) {
                        blankRangePreservingNewlines(chars, index, limit)
                        return limit
                    }
                    // Self-closing `<nowiki />`
                    if (openEnd >= index + 2 && chars[openEnd - 1] == '/') {
                        blankRangePreservingNewlines(chars, index, openEnd + 1)
                        return openEnd + 1
                    }
                    val closePrefix = "</$tag"
                    var search = openEnd + 1
                    while (search < limit) {
                        val found = indexOfIgnoreCase(chars, closePrefix, search, limit)
                        if (found < 0) {
                            blankRangePreservingNewlines(chars, index, limit)
                            return limit
                        }
                        var afterCloseName = found + closePrefix.length
                        while (afterCloseName < limit && chars[afterCloseName].isWhitespace()) {
                            afterCloseName++
                        }
                        if (afterCloseName < limit && chars[afterCloseName] == '>') {
                            val end = afterCloseName + 1
                            blankRangePreservingNewlines(chars, index, end)
                            return end
                        }
                        search = found + closePrefix.length
                    }
                    blankRangePreservingNewlines(chars, index, limit)
                    return limit
                }
            }
        }
        return index
    }

    private fun findTagEnd(chars: CharArray, start: Int, limit: Int): Int {
        var quote: Char? = null
        for (i in start until limit) {
            val c = chars[i]
            if (quote != null) {
                if (c == quote) quote = null
            } else {
                if (c == '"' || c == '\'') quote = c
                else if (c == '>') return i
            }
        }
        return -1
    }

    private fun blankRangePreservingNewlines(chars: CharArray, start: Int, end: Int) {
        for (i in start until end) {
            if (chars[i] != '\n' && chars[i] != '\r') {
                chars[i] = ' '
            }
        }
    }

    private fun startsWithAt(chars: CharArray, prefix: String, index: Int, limit: Int): Boolean {
        if (index < 0 || index + prefix.length > limit) return false
        for (j in prefix.indices) {
            if (chars[index + j] != prefix[j]) return false
        }
        return true
    }

    private fun startsWithIgnoreCaseAt(chars: CharArray, prefix: String, index: Int, limit: Int): Boolean {
        if (index < 0 || index + prefix.length > limit) return false
        for (j in prefix.indices) {
            val a = chars[index + j]
            val b = prefix[j]
            if (a != b && a.lowercaseChar() != b.lowercaseChar()) return false
        }
        return true
    }

    private fun indexOfIgnoreCase(chars: CharArray, needle: String, start: Int, limit: Int): Int {
        val maxStart = limit - needle.length
        var i = start
        while (i <= maxStart) {
            if (startsWithIgnoreCaseAt(chars, needle, i, limit)) return i
            i++
        }
        return -1
    }

    private fun stripBidiChars(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (!isBidiOrZeroWidth(ch)) sb.append(ch)
        }
        return sb.toString()
    }

    private fun isBidiOrZeroWidth(ch: Char): Boolean {
        val code = ch.code
        return code == 0x200B || code == 0x200E || code == 0x200F || code == 0xFEFF ||
            code in 0x202A..0x202E || code in 0x2066..0x2069
    }
}
