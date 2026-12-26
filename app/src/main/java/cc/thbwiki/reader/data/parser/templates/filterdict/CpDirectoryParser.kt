package cc.thbwiki.reader.data.parser.templates.filterdict

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki `东方CP列表` (`{{列表角色筛选}}` + `双人CP` / `多人CP` tables).
 *
 * Verified directly against live `thwiki.cc` HTML:
 * - Filter table: `<table class="navbox" id="filter">` with `td.navbox-group` (work name) and
 *   `td.navbox-list` character anchors (`?title=东方CP列表&char=博丽灵梦#filter`).
 * - Two CP tables with DIFFERENT column order (handled dynamically by header text):
 *   - `双人CP`: `角色 | 名称 | 来源 | 简介`
 *   - `多人CP`: `名称 | 成员 | 来源 | 简介`
 */
object CpDirectoryParser {

    data class ParseOutcome(
        val data: FilterDictionaryData,
        val anchorElement: Element,
        val consumedElements: List<Element>
    )

    fun parseFromRoot(
        root: Element,
        ctx: TemplateParseContext,
        queryParams: Map<String, String> = emptyMap()
    ): ParseOutcome? {
        val filterTable = findCpFilterTable(root) ?: return null
        val topChildren = root.children().toList()
        val filterIndex = topChildren.indexOf(filterTable)
        if (filterIndex < 0) return null

        val filterGroups = parseCharacterFilterGroups(filterTable)
        if (filterGroups.isEmpty()) return null

        val consumed = mutableListOf<Element>()
        consumed += filterTable

        val entries = mutableListOf<DictionaryEntry>()
        val sectionOrder = LinkedHashSet<String>()
        var currentSectionHeading: Element? = null
        var currentSectionTitle = "双人CP"
        var pendingSummaryList: Element? = null

        var idx = filterIndex + 1
        while (idx < topChildren.size) {
            val child = topChildren[idx]
            val headingLevel = extractHeadingLevel(child)
            if (headingLevel == 2) {
                val title = extractHeadingText(child)
                if (title.contains("外部链接") || title.contains("注释") || title.contains("参考")) {
                    break
                }
                currentSectionHeading = child
                currentSectionTitle = title.ifBlank { "CP列表" }
                pendingSummaryList = null
                idx++
                continue
            }

            if (child.tagName().equals("ul", ignoreCase = true) &&
                (child.text().contains("CP") || child.text().contains("对CP") || child.text().contains("组合"))
            ) {
                pendingSummaryList = child
                idx++
                continue
            }

            if (child.tagName().equals("table", ignoreCase = true) && isCpTable(child)) {
                currentSectionHeading?.let {
                    if (it !in consumed) consumed += it
                }
                pendingSummaryList?.let {
                    if (it !in consumed) consumed += it
                }
                consumed += child
                sectionOrder += currentSectionTitle
                parseCpTable(
                    table = child,
                    sectionTitle = currentSectionTitle,
                    ctx = ctx,
                    out = entries
                )
                pendingSummaryList = null
            }
            idx++
        }

        if (entries.isEmpty()) return null

        val sectionTabs = sectionOrder.map { sec ->
            FilterSectionTab(id = sec, label = sec)
        }

        val initialChars = buildList {
            queryParams["char"]?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            queryParams["角色"]?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
        }.distinct()

        return ParseOutcome(
            data = FilterDictionaryData(
                kind = FilterDictionaryKind.CP,
                title = FilterDictionaryKind.CP.displayTitle,
                filterGroups = filterGroups,
                sectionTabs = sectionTabs,
                entries = entries,
                initialSelectedTags = initialChars
            ),
            anchorElement = filterTable,
            consumedElements = consumed
        )
    }

    private fun findCpFilterTable(root: Element): Element? {
        val candidate = root.children().firstOrNull { el ->
            el.tagName().equals("table", ignoreCase = true) && (
                el.id().equals("filter", ignoreCase = true) ||
                    el.hasClass(TemplateContract.CLASS_LIST_FILTER)
                )
        } ?: return null

        val hasCharLinks = candidate.select("a[href]").any { a ->
            val href = a.attr("href")
            href.contains("char=", ignoreCase = true)
        }
        val hasCpTable = root.children().any { el ->
            el.tagName().equals("table", ignoreCase = true) && isCpTable(el)
        }
        return if (hasCharLinks && hasCpTable) candidate else null
    }

    internal fun parseCharacterFilterGroups(filterTable: Element): List<FilterTagGroup> {
        val rows = filterTable.select("tbody > tr, > tr")
        val groups = mutableListOf<FilterTagGroup>()
        for (tr in rows) {
            val groupTd = tr.selectFirst("> td.navbox-group, > th.navbox-group") ?: continue
            val listTd = tr.selectFirst("> td.navbox-list") ?: continue
            val groupName = groupTd.text().trim().ifBlank { "角色" }

            val options = listTd.select("a[href]").mapNotNull { a ->
                val label = a.text().trim()
                if (label.isEmpty()) return@mapNotNull null
                val rawHref = a.attr("href")
                val rawQuery = rawHref.substringAfter('?', "").substringBefore('#')
                val charValue = WikiQueryParams.extractRawQueryParam(rawQuery, "char")
                    ?.let(WikiQueryParams::decodeQueryComponent)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: label
                FilterTagOption(
                    value = charValue,
                    label = label,
                    category = FilterTagCategory.CHARACTER,
                    targetPage = charValue
                )
            }.distinctBy { it.value }

            if (options.isNotEmpty()) {
                groups += FilterTagGroup(
                    groupName = groupName,
                    category = FilterTagCategory.CHARACTER,
                    options = options
                )
            }
        }
        return groups
    }

    private fun isCpTable(table: Element): Boolean {
        val firstRow = table.selectFirst("tbody > tr, thead > tr, > tr") ?: return false
        val headers = firstRow.select("> th, > td").map { it.text().trim() }
        if (headers.size < 3) return false
        val hasMemberCol = headers.any { it.contains("角色") || it.contains("成员") }
        val hasNameCol = headers.any { it.contains("名称") }
        return hasMemberCol && hasNameCol
    }

    private fun parseCpTable(
        table: Element,
        sectionTitle: String,
        ctx: TemplateParseContext,
        out: MutableList<DictionaryEntry>
    ) {
        val rows = table.select("tbody > tr, > tr")
        if (rows.size < 2) return

        val headerRow = rows[0]
        val headers = headerRow.select("> th, > td").map { it.text().trim() }
        val memberCol = headers.indexOfFirst { it.contains("角色") || it.contains("成员") }.takeIf { it >= 0 } ?: 0
        val nameCol = headers.indexOfFirst { it.contains("名称") }.takeIf { it >= 0 } ?: 1
        val sourceCol = headers.indexOfFirst { it.contains("来源") }
        val introCol = headers.indexOfFirst { it.contains("简介") }

        for (rIdx in 1 until rows.size) {
            val cells = rows[rIdx].select("> td, > th")
            if (cells.size <= maxOf(memberCol, nameCol)) continue

            val memberCell = cells[memberCol]
            val nameCell = cells[nameCol]
            val sourceCell = sourceCol.takeIf { it in cells.indices }?.let { cells[it] }
            val introCell = introCol.takeIf { it in cells.indices }?.let { cells[it] }

            val members = extractMembers(memberCell, ctx)
            val nameLines = ctx.extractLinePreservingText(nameCell)
                .lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val primaryTitle = nameLines.firstOrNull()
                ?: members.joinToString(" × ") { it.label }
            if (primaryTitle.isBlank()) continue
            val aliases = if (nameLines.size > 1) nameLines.drop(1) else emptyList()

            val nameSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(nameCell.childNodes()))
            val hasLinkedTitle = nameSpans.any { it is WikiInlineSpan.Link } && aliases.isEmpty()

            val originBlocks = sourceCell?.let { parseCellBlocks(it, ctx) }.orEmpty()
            val bodyBlocks = introCell?.let { parseCellBlocks(it, ctx) }.orEmpty()

            val introPlain = introCell?.let { ctx.extractLinePreservingText(it) }.orEmpty()
            val originPlain = sourceCell?.let { ctx.extractLinePreservingText(it) }.orEmpty()
            val extraTags = extractCpTagBadges(introPlain)

            val searchable = buildString {
                append(primaryTitle).append(' ')
                aliases.forEach { append(it).append(' ') }
                append(sectionTitle).append(' ')
                members.forEach { append(it.label).append(' ').append(it.value).append(' ') }
                extraTags.forEach { append(it).append(' ') }
                append(originPlain).append(' ')
                append(introPlain)
            }.lowercase()

            out += DictionaryEntry(
                id = "cp_${sectionTitle}_${out.size}_$primaryTitle",
                title = primaryTitle,
                titleSpans = if (hasLinkedTitle) nameSpans else emptyList(),
                aliases = aliases,
                sectionKey = sectionTitle,
                tags = members,
                extraBadges = extraTags,
                originBlocks = originBlocks,
                bodyBlocks = bodyBlocks,
                searchableText = searchable
            )
        }
    }

    private fun extractMembers(cell: Element, ctx: TemplateParseContext): List<DictionaryEntryTag> {
        val result = mutableListOf<DictionaryEntryTag>()
        val seen = HashSet<String>()

        cell.select("a[href]").forEach { a ->
            val label = a.text().trim()
            if (label.isEmpty()) return@forEach
            val target = ctx.extractWikiTarget(a)
                ?.let { WikiTargetRef.parse(it).pageTitle }
                ?.takeIf { it.isNotBlank() }
                ?: a.attr("title").trim().takeIf { it.isNotBlank() }
                ?: label
            val isOptional = a.parents().any { it.tagName().equals("i", ignoreCase = true) || it.tagName().equals("em", ignoreCase = true) }
            if (seen.add(label.lowercase())) {
                result += DictionaryEntryTag(
                    value = label,
                    label = label,
                    category = FilterTagCategory.CHARACTER,
                    targetPage = target,
                    isOptional = isOptional
                )
            }
        }

        // Fallback for non-linked plain-text member names
        if (result.isEmpty()) {
            val rawLines = ctx.extractLinePreservingText(cell)
                .split(Regex("[\\n、，,]+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            rawLines.forEach { name ->
                if (seen.add(name.lowercase())) {
                    result += DictionaryEntryTag(
                        value = name,
                        label = name,
                        category = FilterTagCategory.CHARACTER,
                        targetPage = name
                    )
                }
            }
        }
        return result
    }

    private fun parseCellBlocks(cell: Element, ctx: TemplateParseContext): List<WikiBlock> {
        val textCheck = cell.text().trim()
        if (textCheck.isEmpty() && cell.selectFirst("img") == null) return emptyList()
        val parsed = ctx.parseContainerBlocks(cell)
        if (parsed.isNotEmpty()) return parsed
        val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cell.childNodes()))
        return if (spans.isNotEmpty()) listOf(WikiBlock.Paragraph(spans)) else emptyList()
    }

    private fun extractCpTagBadges(introPlain: String): List<String> {
        if (introPlain.isBlank()) return emptyList()
        val out = mutableListOf<String>()
        introPlain.lines().forEach { line ->
            val trimmed = line.trim()
            val match = CP_TAG_LINE_REGEX.matchEntire(trimmed) ?: return@forEach
            val body = match.groupValues[1].trim()
            if (body.isNotEmpty()) {
                body.split(Regex("[、/／]+"))
                    .map { it.trim() }
                    .filter { it.isNotEmpty() && it.length <= 42 }
                    .forEach { out += it }
            }
        }
        return out.distinct().take(4)
    }

    private fun extractHeadingLevel(el: Element): Int? {
        val tag = el.tagName().lowercase()
        if (tag in setOf("h2", "h3", "h4")) return tag.substring(1).toIntOrNull()
        if (tag == "div" && el.hasClass("mw-heading")) {
            val inner = el.selectFirst("> h2, > h3, > h4") ?: return null
            return inner.tagName().substring(1).toIntOrNull()
        }
        return null
    }

    private fun extractHeadingText(el: Element): String {
        val headline = el.selectFirst(".mw-headline")
        if (headline != null) return headline.text().trim()
        val clone = el.clone()
        clone.select(".mw-editsection").remove()
        return clone.text().trim()
    }

    private val CP_TAG_LINE_REGEX = Regex("""^(?:tag|标签)\s*[：:]\s*(.+)$""", RegexOption.IGNORE_CASE)
}
