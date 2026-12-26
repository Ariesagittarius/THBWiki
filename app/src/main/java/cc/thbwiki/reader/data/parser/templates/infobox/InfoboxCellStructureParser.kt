package cc.thbwiki.reader.data.parser.templates.infobox

import cc.thbwiki.reader.data.model.InfoboxCellContent
import cc.thbwiki.reader.data.model.InfoboxEndpoint
import cc.thbwiki.reader.data.model.InfoboxEndpointKind
import cc.thbwiki.reader.data.model.InfoboxNestedEntry
import cc.thbwiki.reader.data.model.InfoboxSubGroup
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Result of parsing an Infobox value `<td>` cell into a structured [InfoboxCellContent]
 * alongside non-glued [fallbackSpans] for in-page search and legacy callers.
 */
data class InfoboxCellParseResult(
    val content: InfoboxCellContent,
    val fallbackSpans: List<WikiInlineSpan>
)

/**
 * Pure DOM structure parser for THBWiki Infobox value `<td>` cells (zero UI dependencies,
 * zero article-name hardcoding).
 *
 * Resolution priority:
 * 1. Nested 2-column `<table>`: promotes to [InfoboxCellContent.EndpointChips] (with left column as
 *    explicit label) when every row is a URL / `a.external` / Email; otherwise produces
 *    [InfoboxCellContent.NestedKeyValues] (with per-row endpoint extraction when applicable).
 * 2. Grouped sections: `<b>...</b>` followed by indented/grouped `<div>` or `<dl><dt>/<dd></dl>`,
 *    producing [InfoboxCellContent.GroupedSections] with tone & entity splitting delegated to
 *    [InfoboxSemanticRules].
 * 3. Pure external link / email cells (e.g. `官网页面`, `官方通贩`, allowing short trailing notes),
 *    producing [InfoboxCellContent.EndpointChips].
 * 4. Global anti-gluing fallback: [InfoboxCellContent.Rich] with guaranteed newline boundaries
 *    across block-level descendants (`<div>`, `<p>`, `<tr>`, `<li>`, `<dt>`, `<dd>`, etc.).
 */
object InfoboxCellStructureParser {

    private val BLOCK_CONTAINER_TAGS: Set<String> = setOf(
        "div", "p", "tr", "li", "dt", "dd", "ul", "ol", "dl",
        "table", "thead", "tbody", "tfoot", "blockquote",
        "h1", "h2", "h3", "h4", "h5", "h6", "section", "article", "header", "footer"
    )

    private val TABLE_WRAPPER_TAGS: Set<String> = setOf(
        "table", "thead", "tbody", "tfoot", "ul", "ol", "dl"
    )

    private val INLINE_URL_OR_EMAIL_REGEX: Regex = Regex(
        """(?:https?://[^\s\u3000<>"'\[\]{}|\\^`，。；：、（）【】《》「」『』·]+|mailto:[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}|[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,})""",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_URL_PUNCT: CharArray = charArrayOf(
        '.', ',', ';', ':', '>', '，', '。', '；', '：', '）', '】', '、', '·', '」', '』', '》'
    )

    fun parseCell(td: Element, ctx: TemplateParseContext): InfoboxCellParseResult {
        val container = unwrapTransparentDiv(td)

        // Priority 1: Nested 2-column <table>
        tryParseNestedTwoColumnTable(container, ctx)?.let { return it }

        // Priority 2: Title + indented <div> OR <dl><dt>/<dd></dl>
        tryParseGroupedSections(container, ctx)?.let { return it }

        // Priority 3: Pure external link / email cell (with optional short trailing note)
        tryParsePureEndpointCell(container, ctx)?.let { return it }

        // Priority 4: Global anti-gluing Rich fallback
        val safeSpans = parseBlockAwareInlineSpans(td, ctx)
        return InfoboxCellParseResult(
            content = InfoboxCellContent.Rich(safeSpans),
            fallbackSpans = safeSpans
        )
    }

    /**
     * Traverses [container] into [WikiInlineSpan] while enforcing newline boundaries around
     * block-level descendants (`<div>`, `<p>`, `<tr>`, `<li>`, `<dt>`, `<dd>`, etc.) and space
     * boundaries between sibling `<td>`/`<th>` cells inside a `<tr>`, eliminating implicit
     * cross-block text gluing.
     */
    fun parseBlockAwareInlineSpans(
        container: Element,
        ctx: TemplateParseContext
    ): List<WikiInlineSpan> {
        val out = mutableListOf<WikiInlineSpan>()
        var pendingBlockBreak = false

        fun ensureLineBreak() {
            if (out.isEmpty()) return
            val last = out.last()
            if (last is WikiInlineSpan.Text && last.text.endsWith("\n")) return
            out += WikiInlineSpan.Text("\n")
        }

        fun flushInlineBatch(batch: MutableList<Node>) {
            if (batch.isEmpty()) return
            val parsed = ctx.parseInlineNodes(batch.toList())
            batch.clear()
            if (parsed.isEmpty()) return
            val hasVisible = parsed.any { it !is WikiInlineSpan.Text || it.text.isNotBlank() }
            if (!hasVisible) return
            if (pendingBlockBreak) {
                ensureLineBreak()
                pendingBlockBreak = false
            }
            out += parsed
        }

        fun walkNodes(nodes: List<Node>) {
            val inlineBatch = mutableListOf<Node>()
            for (node in nodes) {
                if (node is Element && isBlockBoundaryElement(node)) {
                    flushInlineBatch(inlineBatch)
                    val tag = node.tagName().lowercase()
                    when {
                        tag == "tr" -> {
                            ensureLineBreak()
                            val cells = node.select("> th, > td")
                            if (cells.isNotEmpty()) {
                                var emittedCell = false
                                for (cell in cells) {
                                    val cellSpans = parseBlockAwareInlineSpans(cell, ctx)
                                    if (cellSpans.isNotEmpty()) {
                                        if (emittedCell) {
                                            out += WikiInlineSpan.Text("  ")
                                        }
                                        out += cellSpans
                                        emittedCell = true
                                    }
                                }
                                if (emittedCell) pendingBlockBreak = true
                            } else {
                                walkNodes(node.childNodes())
                                pendingBlockBreak = true
                            }
                        }
                        tag in TABLE_WRAPPER_TAGS -> {
                            ensureLineBreak()
                            walkNodes(node.childNodes())
                            pendingBlockBreak = true
                        }
                        hasNestedBlockBoundary(node) -> {
                            ensureLineBreak()
                            walkNodes(node.childNodes())
                            pendingBlockBreak = true
                        }
                        else -> {
                            val blockSpans = if (tag == "p") {
                                ctx.parseInlineNodes(node.childNodes())
                            } else {
                                ctx.parseInlineNodes(listOf(node))
                            }
                            val hasVisible = blockSpans.any {
                                it !is WikiInlineSpan.Text || it.text.isNotBlank()
                            }
                            if (hasVisible) {
                                ensureLineBreak()
                                out += blockSpans
                                pendingBlockBreak = true
                            }
                        }
                    }
                } else if (node is Element && node.tagName().equals("hr", ignoreCase = true)) {
                    flushInlineBatch(inlineBatch)
                    pendingBlockBreak = true
                } else {
                    if (pendingBlockBreak && node is TextNode && node.text().isBlank()) {
                        // Drop indentation whitespace sitting between adjacent block elements
                        continue
                    }
                    inlineBatch += node
                }
            }
            flushInlineBatch(inlineBatch)
        }

        walkNodes(container.childNodes())
        return normalizeBlockSpans(out, ctx)
    }

    // -------------------------------------------------------------------------
    // Priority 1: Nested 2-column <table>
    // -------------------------------------------------------------------------

    private fun tryParseNestedTwoColumnTable(
        container: Element,
        ctx: TemplateParseContext
    ): InfoboxCellParseResult? {
        val meaningfulChildren = container.childNodes().filter { !isBlankTextOrBr(it) }
        val tables = meaningfulChildren.filterIsInstance<Element>()
            .filter { it.tagName().equals("table", ignoreCase = true) }
        if (tables.size != 1) return null

        val nestedTable = tables.single()
        val tableIdx = meaningfulChildren.indexOf(nestedTable)
        // Reject if there is non-blank content before the nested table
        if (tableIdx > 0) return null

        val trailingNodes = meaningfulChildren.drop(tableIdx + 1)
        val outsideTrailingSpans = if (trailingNodes.isNotEmpty()) {
            val wrapper = Element("div")
            trailingNodes.forEach { wrapper.appendChild(it.clone()) }
            val parsed = parseBlockAwareInlineSpans(wrapper, ctx)
            val plainLen = extractPlainText(parsed).length
            if (plainLen > 40) return null
            parsed
        } else {
            emptyList()
        }

        val trs = nestedTable.select("> thead > tr, > tbody > tr, > tfoot > tr, > tr")
        if (trs.isEmpty()) return null

        val rowPairs = mutableListOf<Pair<Element, Element>>()
        for (tr in trs) {
            if (TemplateContract.isMobileDuplicate(tr)) continue
            val cells = tr.select("> th, > td")
            if (cells.isEmpty()) continue
            val allCellsBlank = cells.all { it.text().isBlank() && it.selectFirst("a, img") == null }
            if (allCellsBlank) continue
            if (cells.size != 2) return null
            rowPairs += cells[0] to cells[1]
        }
        if (rowPairs.isEmpty()) return null

        val promotedEndpoints = mutableListOf<InfoboxEndpoint>()
        var allRowsArePureEndpoints = true
        val nestedEntries = mutableListOf<InfoboxNestedEntry>()

        for ((keyCell, valueCell) in rowPairs) {
            val key = InfoboxSemanticRules.normalizeNestedKey(keyCell.text())
            val rowValueSpans = parseBlockAwareInlineSpans(valueCell, ctx)
            if (key.isBlank() && rowValueSpans.isEmpty()) continue

            // Check strict pure endpoint extraction (with left-column key as explicit label)
            val strictEndpoints = extractEndpointsFromElement(
                element = valueCell,
                preferredKey = key.takeIf { it.isNotBlank() },
                ctx = ctx,
                allowTrailingNote = false
            )
            if (strictEndpoints != null && strictEndpoints.endpoints.isNotEmpty()) {
                promotedEndpoints += strictEndpoints.endpoints
            } else {
                allRowsArePureEndpoints = false
            }

            // Also prepare NestedKeyValues entry (per-row endpoint support without repeating key)
            val perRowEndpoints = extractEndpointsFromElement(
                element = valueCell,
                preferredKey = null,
                ctx = ctx,
                allowTrailingNote = true
            )
            nestedEntries += InfoboxNestedEntry(
                key = key,
                valueSpans = rowValueSpans,
                endpoints = perRowEndpoints?.endpoints.orEmpty(),
                trailingSpans = perRowEndpoints?.trailingSpans.orEmpty()
            )
        }

        if (nestedEntries.isEmpty()) return null

        val fallbackSpans = buildNestedFallbackSpans(nestedEntries, outsideTrailingSpans)

        if (allRowsArePureEndpoints && promotedEndpoints.isNotEmpty()) {
            val deduped = deduplicateEndpoints(promotedEndpoints)
            return InfoboxCellParseResult(
                content = InfoboxCellContent.EndpointChips(
                    endpoints = deduped,
                    trailingSpans = outsideTrailingSpans
                ),
                fallbackSpans = fallbackSpans
            )
        }

        return InfoboxCellParseResult(
            content = InfoboxCellContent.NestedKeyValues(entries = nestedEntries),
            fallbackSpans = fallbackSpans
        )
    }

    // -------------------------------------------------------------------------
    // Priority 2: Grouped Sections (<b> + indented <div> OR <dl><dt>/<dd></dl>)
    // -------------------------------------------------------------------------

    private fun tryParseGroupedSections(
        container: Element,
        ctx: TemplateParseContext
    ): InfoboxCellParseResult? {
        tryParseDefinitionListGroups(container, ctx)?.let { return it }
        tryParseBoldDivGroups(container, ctx)?.let { return it }
        return null
    }

    private fun tryParseDefinitionListGroups(
        container: Element,
        ctx: TemplateParseContext
    ): InfoboxCellParseResult? {
        val meaningful = container.childNodes().filter { !isBlankTextOrBr(it) }
        if (meaningful.isEmpty()) return null
        if (!meaningful.all { it is Element && it.tagName().equals("dl", ignoreCase = true) }) {
            return null
        }

        val groups = mutableListOf<InfoboxSubGroup>()
        var currentTitle: String? = null
        val currentItems = mutableListOf<List<WikiInlineSpan>>()

        fun flushGroup() {
            val title = currentTitle ?: return
            if (title.isNotBlank() && currentItems.isNotEmpty()) {
                groups += InfoboxSubGroup(
                    title = title,
                    tone = InfoboxSemanticRules.classifyGroupTone(title),
                    items = currentItems.toList()
                )
            }
            currentTitle = null
            currentItems.clear()
        }

        for (node in meaningful) {
            val dl = node as Element
            for (child in dl.children()) {
                when (child.tagName().lowercase()) {
                    "dt" -> {
                        if (currentTitle != null && currentItems.isEmpty()) return null
                        flushGroup()
                        val title = InfoboxSemanticRules.normalizeGroupTitle(child.text())
                        if (title.isBlank() || title.length > InfoboxSemanticRules.GROUP_TITLE_MAX_LENGTH) {
                            return null
                        }
                        currentTitle = title
                    }
                    "dd" -> {
                        if (currentTitle == null) return null
                        val ddSpans = parseBlockAwareInlineSpans(child, ctx)
                        currentItems += InfoboxSemanticRules.splitGroupItems(ddSpans)
                    }
                    else -> return null
                }
            }
        }
        if (currentTitle != null && currentItems.isEmpty()) return null
        flushGroup()

        if (groups.isEmpty()) return null
        return InfoboxCellParseResult(
            content = InfoboxCellContent.GroupedSections(groups),
            fallbackSpans = buildGroupedFallbackSpans(groups)
        )
    }

    private fun tryParseBoldDivGroups(
        container: Element,
        ctx: TemplateParseContext
    ): InfoboxCellParseResult? {
        val children = container.childNodes()
        if (children.isEmpty()) return null

        val groups = mutableListOf<InfoboxSubGroup>()
        var currentTitle: String? = null
        val currentItems = mutableListOf<List<WikiInlineSpan>>()
        var anyIndentedDiv = false

        fun flushGroup(): Boolean {
            val title = currentTitle ?: return true
            if (currentItems.isEmpty()) return false
            groups += InfoboxSubGroup(
                title = title,
                tone = InfoboxSemanticRules.classifyGroupTone(title),
                items = currentItems.toList()
            )
            currentTitle = null
            currentItems.clear()
            return true
        }

        for (node in children) {
            if (isBlankTextOrBr(node)) continue
            if (node is TextNode && currentTitle != null && currentItems.isEmpty()) {
                val t = node.text().trim()
                if (t == ":" || t == "：") continue
            }

            val boldTitle = extractStandaloneBoldTitle(node)
            if (boldTitle != null) {
                if (!flushGroup()) return null
                currentTitle = boldTitle
                continue
            }

            if (node is Element &&
                node.tagName().equals("div", ignoreCase = true) &&
                currentTitle != null &&
                !isSpecialInlineTemplateNode(node) &&
                node.selectFirst("table") == null
            ) {
                if (InfoboxSemanticRules.hasIndentedStyle(node.attr("style"))) {
                    anyIndentedDiv = true
                }
                val bodySpans = parseBlockAwareInlineSpans(node, ctx)
                val split = InfoboxSemanticRules.splitGroupItems(bodySpans)
                if (split.isNotEmpty()) {
                    currentItems += split
                }
                continue
            }

            // Encountered content outside a title+div pattern: do not risk dropping anything
            return null
        }

        if (!flushGroup()) return null
        if (groups.isEmpty()) return null

        // Avoid turning a single unindented generic bold+div paragraph into grouped pills
        val qualifies = anyIndentedDiv ||
            groups.size >= 2 ||
            groups.any { it.tone != cc.thbwiki.reader.data.model.InfoboxGroupTone.NEUTRAL }
        if (!qualifies) return null

        return InfoboxCellParseResult(
            content = InfoboxCellContent.GroupedSections(groups),
            fallbackSpans = buildGroupedFallbackSpans(groups)
        )
    }

    private fun extractStandaloneBoldTitle(node: Node): String? {
        if (node !is Element) return null
        val tag = node.tagName().lowercase()
        val boldEl: Element = when (tag) {
            "b", "strong" -> node
            "p", "div" -> {
                if (InfoboxSemanticRules.hasIndentedStyle(node.attr("style"))) return null
                val inner = node.childNodes().filter { !isBlankTextOrBr(it) }
                if (inner.size != 1) return null
                val only = inner.single() as? Element ?: return null
                if (!only.tagName().equals("b", ignoreCase = true) &&
                    !only.tagName().equals("strong", ignoreCase = true)
                ) {
                    return null
                }
                only
            }
            else -> return null
        }

        if (boldEl.selectFirst("a[href], img, table, div, ul, ol") != null) return null
        val title = InfoboxSemanticRules.normalizeGroupTitle(boldEl.text())
        if (title.isBlank() || title.contains('\n') || title.length > InfoboxSemanticRules.GROUP_TITLE_MAX_LENGTH) {
            return null
        }
        return title
    }

    // -------------------------------------------------------------------------
    // Priority 3: Pure External Link / Email Cell
    // -------------------------------------------------------------------------

    private data class EndpointExtraction(
        val endpoints: List<InfoboxEndpoint>,
        val trailingSpans: List<WikiInlineSpan>
    )

    /**
     * Reusable entry point for general data-table cells (e.g. `社团信息` -> `官网页面` inside a
     * `wikitable`) that consist of bare external URLs / emails with optional short labels or notes.
     */
    fun parsePureEndpointCell(
        container: Element,
        ctx: TemplateParseContext
    ): InfoboxCellContent.EndpointChips? {
        return tryParsePureEndpointCell(container, ctx)?.content as? InfoboxCellContent.EndpointChips
    }

    private fun tryParsePureEndpointCell(
        container: Element,
        ctx: TemplateParseContext
    ): InfoboxCellParseResult? {
        val extracted = extractEndpointsFromElement(
            element = container,
            preferredKey = null,
            ctx = ctx,
            allowTrailingNote = true
        ) ?: return null

        val fallbackSpans = parseBlockAwareInlineSpans(container, ctx)
        return InfoboxCellParseResult(
            content = InfoboxCellContent.EndpointChips(
                endpoints = extracted.endpoints,
                trailingSpans = extracted.trailingSpans
            ),
            fallbackSpans = fallbackSpans
        )
    }

    private fun extractEndpointsFromElement(
        element: Element,
        preferredKey: String?,
        ctx: TemplateParseContext,
        allowTrailingNote: Boolean
    ): EndpointExtraction? {
        if (element.selectFirst("table, .heimu, .inside, .smj-container, .thcsearchlinks, sup.reference") != null) {
            return null
        }
        val spans = parseBlockAwareInlineSpans(element, ctx)
        if (spans.isEmpty()) return null

        // Reject cells containing internal wiki links or specialized inline widgets
        for (span in spans) {
            when (span) {
                is WikiInlineSpan.Text -> Unit
                is WikiInlineSpan.Link -> if (!span.isExternal) return null
                else -> return null
            }
        }

        val linkCount = spans.count { it is WikiInlineSpan.Link }
        val endpoints = mutableListOf<InfoboxEndpoint>()
        val residualNotes = mutableListOf<String>()
        var lastUnlabeledLinkIdx = -1

        for (span in spans) {
            when (span) {
                is WikiInlineSpan.Link -> {
                    val rawTarget = (span.externalUrl ?: span.targetPage).trim()
                    if (rawTarget.isBlank()) return null

                    val email = InfoboxSemanticRules.extractEmail(rawTarget)
                    if (email != null) {
                        val label = resolveEndpointLabel(
                            preferredKey = preferredKey,
                            anchorText = span.text,
                            target = email,
                            isEmail = true,
                            totalLinksInCell = linkCount
                        )
                        endpoints += InfoboxEndpoint(
                            label = label,
                            target = email,
                            kind = InfoboxEndpointKind.EMAIL
                        )
                        lastUnlabeledLinkIdx = if (label.isBlank()) endpoints.lastIndex else -1
                    } else if (
                        rawTarget.startsWith("http://", ignoreCase = true) ||
                        rawTarget.startsWith("https://", ignoreCase = true) ||
                        rawTarget.startsWith("//")
                    ) {
                        val normalized = ctx.normalizeUrl(rawTarget).ifBlank {
                            if (rawTarget.startsWith("//")) "https:$rawTarget" else rawTarget
                        }
                        val label = resolveEndpointLabel(
                            preferredKey = preferredKey,
                            anchorText = span.text,
                            target = normalized,
                            isEmail = false,
                            totalLinksInCell = linkCount
                        )
                        endpoints += InfoboxEndpoint(
                            label = label,
                            target = normalized,
                            kind = InfoboxEndpointKind.URL
                        )
                        lastUnlabeledLinkIdx = if (label.isBlank()) endpoints.lastIndex else -1
                    } else {
                        return null
                    }
                }

                is WikiInlineSpan.Text -> {
                    val rawText = span.text
                    if (InfoboxSemanticRules.isPureEndpointSeparator(rawText)) {
                        if (rawText.contains('\n')) lastUnlabeledLinkIdx = -1
                        continue
                    }

                    val exactEmail = InfoboxSemanticRules.extractEmail(rawText)
                    if (exactEmail != null) {
                        endpoints += InfoboxEndpoint(
                            label = preferredKey.orEmpty(),
                            target = exactEmail,
                            kind = InfoboxEndpointKind.EMAIL
                        )
                        lastUnlabeledLinkIdx = if (preferredKey.isNullOrBlank()) endpoints.lastIndex else -1
                        continue
                    }

                    val exactUrl = sanitizeCandidateUrl(rawText.trim())
                    if (InfoboxSemanticRules.isBareHttpUrl(exactUrl)) {
                        endpoints += InfoboxEndpoint(
                            label = preferredKey.orEmpty(),
                            target = exactUrl,
                            kind = InfoboxEndpointKind.URL
                        )
                        lastUnlabeledLinkIdx = if (preferredKey.isNullOrBlank()) endpoints.lastIndex else -1
                        continue
                    }

                    // Scan mixed text for embedded bare URLs or emails
                    val matches = INLINE_URL_OR_EMAIL_REGEX.findAll(rawText).toList()
                    if (matches.isNotEmpty()) {
                        lastUnlabeledLinkIdx = -1
                        var cursor = 0
                        for (m in matches) {
                            if (m.range.first > cursor) {
                                val before = cleanNoteFragment(rawText.substring(cursor, m.range.first))
                                if (before.isNotEmpty()) residualNotes += before
                            }
                            val token = m.value
                            val tokenEmail = InfoboxSemanticRules.extractEmail(token)
                            if (tokenEmail != null) {
                                endpoints += InfoboxEndpoint(
                                    label = preferredKey.orEmpty(),
                                    target = tokenEmail,
                                    kind = InfoboxEndpointKind.EMAIL
                                )
                            } else {
                                val cleanUrl = sanitizeCandidateUrl(token)
                                if (InfoboxSemanticRules.isBareHttpUrl(cleanUrl)) {
                                    endpoints += InfoboxEndpoint(
                                        label = preferredKey.orEmpty(),
                                        target = cleanUrl,
                                        kind = InfoboxEndpointKind.URL
                                    )
                                }
                            }
                            cursor = m.range.last + 1
                        }
                        if (cursor < rawText.length) {
                            val tail = cleanNoteFragment(rawText.substring(cursor))
                            if (tail.isNotEmpty()) residualNotes += tail
                        }
                    } else {
                        // Attach a short inline label immediately following a bare URL link
                        // (e.g. `https://www.melonbooks.co.jp/... Melonbooks\n`) directly to that chip
                        // instead of duplicating it as trailing residual text.
                        val newlineIdx = rawText.indexOf('\n')
                        val sameLinePart = if (newlineIdx >= 0) rawText.substring(0, newlineIdx) else rawText
                        val afterNewlinePart = if (newlineIdx >= 0) rawText.substring(newlineIdx + 1) else ""
                        val sameLineLabel = cleanNoteFragment(sameLinePart)
                        if (
                            linkCount > 1 &&
                            lastUnlabeledLinkIdx >= 0 &&
                            sameLineLabel.isNotEmpty() &&
                            sameLineLabel.length <= 24 &&
                            !sameLineLabel.any { it == '。' || it == '！' || it == '？' || it == '；' }
                        ) {
                            endpoints[lastUnlabeledLinkIdx] =
                                endpoints[lastUnlabeledLinkIdx].copy(label = sameLineLabel)
                            lastUnlabeledLinkIdx = -1
                            val tailNote = cleanNoteFragment(afterNewlinePart)
                            if (tailNote.isNotEmpty()) residualNotes += tailNote
                        } else {
                            lastUnlabeledLinkIdx = -1
                            val cleaned = cleanNoteFragment(rawText)
                            if (cleaned.isNotEmpty()) residualNotes += cleaned
                        }
                    }
                }
            }
        }

        val deduped = deduplicateEndpoints(endpoints)
        if (deduped.isEmpty()) return null

        if (residualNotes.isNotEmpty()) {
            if (!allowTrailingNote) return null
            val joined = residualNotes.joinToString(" · ")
            if (joined.length > InfoboxSemanticRules.ENDPOINT_CELL_MAX_TRAILING_CHARS) {
                return null
            }
            return EndpointExtraction(
                endpoints = deduped,
                trailingSpans = listOf(WikiInlineSpan.Text(joined))
            )
        }

        return EndpointExtraction(
            endpoints = deduped,
            trailingSpans = emptyList()
        )
    }

    private fun resolveEndpointLabel(
        preferredKey: String?,
        anchorText: String,
        target: String,
        isEmail: Boolean,
        totalLinksInCell: Int
    ): String {
        val cleanKey = preferredKey?.trim().orEmpty()
        val cleanAnchor = anchorText.trim()
        val anchorRedundant = if (isEmail) {
            cleanAnchor.isEmpty() ||
                cleanAnchor.equals(target, ignoreCase = true) ||
                cleanAnchor.equals("mailto:$target", ignoreCase = true)
        } else {
            InfoboxSemanticRules.isExternalUrlLabelRedundant(cleanAnchor, target)
        }

        return when {
            cleanKey.isNotEmpty() && anchorRedundant -> cleanKey
            cleanKey.isNotEmpty() && cleanAnchor.contains(cleanKey, ignoreCase = true) -> cleanAnchor
            cleanKey.isNotEmpty() && totalLinksInCell > 1 -> cleanAnchor
            cleanKey.isNotEmpty() -> "$cleanKey · $cleanAnchor"
            !anchorRedundant -> cleanAnchor
            else -> ""
        }
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private fun unwrapTransparentDiv(root: Element): Element {
        var current = root
        repeat(4) {
            val meaningful = current.childNodes().filter { !isBlankTextOrBr(it) }
            if (meaningful.size == 1) {
                val only = meaningful.single()
                if (only is Element &&
                    only.tagName().equals("div", ignoreCase = true) &&
                    !isSpecialInlineTemplateNode(only) &&
                    !only.hasClass("mw-collapsible")
                ) {
                    current = only
                } else {
                    return current
                }
            } else {
                return current
            }
        }
        return current
    }

    private fun isBlankTextOrBr(node: Node): Boolean = when (node) {
        is TextNode -> node.text().isBlank()
        is Element -> node.tagName().equals("br", ignoreCase = true)
        else -> true
    }

    private fun isBlockBoundaryElement(el: Element): Boolean {
        val tag = el.tagName().lowercase()
        if (tag !in BLOCK_CONTAINER_TAGS) return false
        if (isSpecialInlineTemplateNode(el)) return false
        if (InfoboxSemanticRules.hasInlineDisplayStyle(el.attr("style"))) return false
        return true
    }

    private fun isSpecialInlineTemplateNode(el: Element): Boolean {
        return el.hasClass("heimu") ||
            el.hasClass("colormu") ||
            el.hasClass("inside") ||
            el.hasClass("smj-container") ||
            el.hasClass("thcsearchlinks") ||
            el.hasClass("Template-Fact") ||
            TemplateContract.hasAnyClass(
                el,
                TemplateContract.CLASS_HEIMU,
                TemplateContract.CLASS_SEARCH_LINK,
                TemplateContract.CLASS_FACT,
                TemplateContract.CLASS_NOFACT,
                TemplateContract.CLASS_FANWORK_REF
            )
    }

    private fun hasNestedBlockBoundary(el: Element): Boolean {
        for (child in el.children()) {
            if (isBlockBoundaryElement(child)) return true
            if (hasNestedBlockBoundary(child)) return true
        }
        return false
    }

    private fun normalizeBlockSpans(
        spans: List<WikiInlineSpan>,
        ctx: TemplateParseContext
    ): List<WikiInlineSpan> {
        val trimmed = ctx.trimLeadingTrailingBlankLines(spans)
        if (trimmed.isEmpty()) return emptyList()

        val collapsed = mutableListOf<WikiInlineSpan>()
        for (span in trimmed) {
            if (span is WikiInlineSpan.Text && span.text.contains('\n') && span.text.isBlank()) {
                val prev = collapsed.lastOrNull()
                if (prev == null) continue
                if (prev is WikiInlineSpan.Text && prev.text.endsWith("\n")) continue
                collapsed += WikiInlineSpan.Text("\n")
            } else {
                collapsed += span
            }
        }
        return ctx.trimLeadingTrailingBlankLines(collapsed)
    }

    private fun deduplicateEndpoints(endpoints: List<InfoboxEndpoint>): List<InfoboxEndpoint> {
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<InfoboxEndpoint>()
        for (ep in endpoints) {
            val key = "${ep.kind}:${ep.target.lowercase()}"
            if (seen.add(key)) {
                result += ep
            }
        }
        return result
    }

    private fun sanitizeCandidateUrl(raw: String): String {
        var s = raw.trim()
        while (s.isNotEmpty()) {
            val last = s.last()
            when {
                last in TRAILING_URL_PUNCT -> s = s.dropLast(1)
                last == ')' && s.count { it == ')' } > s.count { it == '(' } -> s = s.dropLast(1)
                last == ']' && s.count { it == ']' } > s.count { it == '[' } -> s = s.dropLast(1)
                else -> break
            }
        }
        return s
    }

    private fun cleanNoteFragment(raw: String): String {
        val trimmed = raw.trim()
            .trim('、', '，', ',', ';', '；', '/', '／', '·', '•', '・', '|', '-', '—', ':', '：')
            .trim()
        return if (InfoboxSemanticRules.isPureEndpointSeparator(trimmed)) "" else trimmed
    }

    private fun buildGroupedFallbackSpans(groups: List<InfoboxSubGroup>): List<WikiInlineSpan> {
        val out = mutableListOf<WikiInlineSpan>()
        groups.forEachIndexed { gIdx, group ->
            if (gIdx > 0) out += WikiInlineSpan.Text("\n")
            out += WikiInlineSpan.Text(group.title, bold = true)
            out += WikiInlineSpan.Text("\n")
            group.items.forEachIndexed { iIdx, item ->
                if (iIdx > 0) out += WikiInlineSpan.Text("、")
                out += item
            }
        }
        return out
    }

    private fun buildNestedFallbackSpans(
        entries: List<InfoboxNestedEntry>,
        outsideTrailingSpans: List<WikiInlineSpan>
    ): List<WikiInlineSpan> {
        val out = mutableListOf<WikiInlineSpan>()
        entries.forEachIndexed { idx, entry ->
            if (idx > 0) out += WikiInlineSpan.Text("\n")
            if (entry.key.isNotBlank()) {
                out += WikiInlineSpan.Text(entry.key, bold = true)
                if (entry.valueSpans.isNotEmpty()) {
                    out += WikiInlineSpan.Text(": ")
                }
            }
            out += entry.valueSpans
        }
        if (outsideTrailingSpans.isNotEmpty()) {
            if (out.isNotEmpty()) out += WikiInlineSpan.Text("\n")
            out += outsideTrailingSpans
        }
        return out
    }

    private fun extractPlainText(spans: List<WikiInlineSpan>): String = buildString {
        for (span in spans) {
            when (span) {
                is WikiInlineSpan.Text -> append(span.text)
                is WikiInlineSpan.Link -> append(span.text)
                is WikiInlineSpan.Ruby -> append(span.base)
                is WikiInlineSpan.Heimu -> append(span.text)
                is WikiInlineSpan.KeyCap -> append(span.text)
                is WikiInlineSpan.Tooltip -> append(span.text)
                is WikiInlineSpan.MathFormula -> append(span.displayText)
                else -> Unit
            }
        }
    }.trim()
}
