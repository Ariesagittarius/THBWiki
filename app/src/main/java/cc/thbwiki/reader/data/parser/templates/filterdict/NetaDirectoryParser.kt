package cc.thbwiki.reader.data.parser.templates.filterdict

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.model.WikiQueryParams
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki `捏他列表` (`{{捏他列表筛选}}` + `.neta-card` entries grouped by A–Z).
 *
 * Verified directly against live `thwiki.cc` HTML:
 * - Filter table: `<table class="navbox" id="filter">` with `.navbox-abovebelow` section rows
 *   (`作品标签`, `角色标签`, `其他标签`) and `td.navbox-group` + `td.navbox-list` tag rows (`tag=...#filter`).
 * - Cards: `<div class="neta-card" id="...">` under `<h2>列表</h2>` and `<h3>A</h3>`..`<h3>Z</h3>`,
 *   with `.neta-title` (optionally containing inline `<span class="neta-warning">`), `.neta-content`,
 *   and `.neta-footer` tag anchors (`#TagName`).
 */
object NetaDirectoryParser {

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
        val filterTable = findNetaFilterTable(root) ?: return null
        val topChildren = root.children().toList()
        val filterIndex = topChildren.indexOf(filterTable)
        if (filterIndex < 0) return null

        val filterGroups = parseFilterGroups(filterTable)
        if (filterGroups.isEmpty()) return null

        val tagLookup = buildTagLookup(filterGroups)
        val consumed = mutableListOf<Element>()
        consumed += filterTable

        val entries = mutableListOf<DictionaryEntry>()
        val letterOrder = LinkedHashSet<String>()
        var currentLetter = ""
        var inListSection = false

        var idx = filterIndex + 1
        while (idx < topChildren.size) {
            val child = topChildren[idx]
            val headingLevel = extractHeadingLevel(child)
            val headingText = if (headingLevel != null) extractHeadingText(child) else ""

            if (headingLevel == 2) {
                if (!inListSection && (headingText == "列表" || headingText.contains("捏他"))) {
                    inListSection = true
                    consumed += child
                    idx++
                    continue
                } else if (inListSection) {
                    // Stop before trailing sections such as `== 注释 ==` or `== 外部链接 ==`
                    break
                }
            }

            if (!inListSection) {
                if (child.tagName().equals("ul", ignoreCase = true) &&
                    child.text().contains("条捏他")
                ) {
                    consumed += child
                    idx++
                    continue
                }
                // If neta-cards start directly without `<h2>列表</h2>`, accept seamlessly
                if (child.hasClass("neta-card") || child.hasClass(TemplateContract.CLASS_NETA_CARD)) {
                    inListSection = true
                } else {
                    idx++
                    continue
                }
            }

            // Inside list section: track H3 pinyin letters & parse `.neta-card`
            if (headingLevel == 3) {
                val letter = headingText.trim().uppercase()
                if (letter.isNotBlank()) {
                    currentLetter = letter
                    letterOrder += letter
                }
                consumed += child
            } else if (child.hasClass("neta-card") || child.hasClass(TemplateContract.CLASS_NETA_CARD)) {
                parseNetaCard(
                    cardEl = child,
                    sectionLetter = currentLetter,
                    tagLookup = tagLookup,
                    ctx = ctx,
                    index = entries.size
                )?.let { entries += it }
                consumed += child
            } else if (child.tagName().equals("style", ignoreCase = true) ||
                child.tagName().equals("link", ignoreCase = true)
            ) {
                consumed += child
            }
            idx++
        }

        // Guard: require at least 3 neta cards so single-card example pages fall back to NetaCardParser
        if (entries.size < 3) return null

        val sectionTabs = letterOrder.map { letter ->
            FilterSectionTab(id = letter, label = letter)
        }

        val initialTags = buildList {
            queryParams["tag"]?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            queryParams["作品"]?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            queryParams["角色"]?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
        }.distinct()

        return ParseOutcome(
            data = FilterDictionaryData(
                kind = FilterDictionaryKind.NETA,
                title = FilterDictionaryKind.NETA.displayTitle,
                filterGroups = filterGroups,
                sectionTabs = sectionTabs,
                entries = entries,
                initialSelectedTags = initialTags
            ),
            anchorElement = filterTable,
            consumedElements = consumed
        )
    }

    private fun findNetaFilterTable(root: Element): Element? {
        val candidate = root.children().firstOrNull { el ->
            el.tagName().equals("table", ignoreCase = true) && (
                el.id().equals("filter", ignoreCase = true) ||
                    el.hasClass(TemplateContract.CLASS_NETA_FILTER)
                )
        } ?: return null

        val hasTagFilterLink = candidate.select("a[href]").any { a ->
            val href = a.attr("href")
            href.contains("tag=", ignoreCase = true) ||
                href.contains("%E6%8D%8F%E4%BB%96%E5%88%97%E8%A1%A8", ignoreCase = true) ||
                href.contains("捏他列表")
        }
        val hasNetaCards = root.selectFirst(".neta-card, .${TemplateContract.CLASS_NETA_CARD}") != null
        return if (hasTagFilterLink && hasNetaCards) candidate else null
    }

    internal fun parseFilterGroups(filterTable: Element): List<FilterTagGroup> {
        val rows = filterTable.select("tbody > tr, > tr")
        if (rows.isEmpty()) return emptyList()

        val groups = mutableListOf<FilterTagGroup>()
        var currentCategory = FilterTagCategory.WORK

        for (tr in rows) {
            val aboveBelow = tr.selectFirst("> td.navbox-abovebelow, > th.navbox-abovebelow")
            if (aboveBelow != null) {
                val heading = aboveBelow.text().trim()
                currentCategory = when {
                    heading.contains("作品") -> FilterTagCategory.WORK
                    heading.contains("角色") -> FilterTagCategory.CHARACTER
                    heading.contains("其他") -> FilterTagCategory.OTHER
                    else -> currentCategory
                }
                continue
            }

            val groupTd = tr.selectFirst("> td.navbox-group, > th.navbox-group") ?: continue
            val listTd = tr.selectFirst("> td.navbox-list") ?: continue
            val groupName = groupTd.text().trim().ifBlank { currentCategory.label }

            val options = listTd.select("a[href]").mapNotNull { a ->
                val label = a.text().trim()
                if (label.isEmpty()) return@mapNotNull null
                val rawHref = a.attr("href")
                val rawQuery = rawHref.substringAfter('?', "").substringBefore('#')
                val tagValue = WikiQueryParams.extractRawQueryParam(rawQuery, "tag")
                    ?.let(WikiQueryParams::decodeQueryComponent)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: label
                val targetPage = when (currentCategory) {
                    FilterTagCategory.WORK, FilterTagCategory.CHARACTER -> tagValue
                    FilterTagCategory.OTHER -> null
                }
                FilterTagOption(
                    value = tagValue,
                    label = label,
                    category = currentCategory,
                    targetPage = targetPage
                )
            }.distinctBy { it.value }

            if (options.isNotEmpty()) {
                groups += FilterTagGroup(
                    groupName = groupName,
                    category = currentCategory,
                    options = options
                )
            }
        }
        return groups
    }

    private fun buildTagLookup(groups: List<FilterTagGroup>): Map<String, FilterTagOption> {
        val map = LinkedHashMap<String, FilterTagOption>()
        // Prefer CHARACTER/WORK classification over OTHER if a tag appears in multiple sections
        for (g in groups) {
            for (opt in g.options) {
                val key = opt.value.lowercase()
                val existing = map[key]
                if (existing == null || existing.category == FilterTagCategory.OTHER) {
                    map[key] = opt
                }
            }
        }
        return map
    }

    private fun parseNetaCard(
        cardEl: Element,
        sectionLetter: String,
        tagLookup: Map<String, FilterTagOption>,
        ctx: TemplateParseContext,
        index: Int
    ): DictionaryEntry? {
        val titleEl = cardEl.selectFirst(".neta-body > .neta-title, > .neta-title, .neta-title")
        val contentEl = cardEl.selectFirst(".neta-body > .neta-content, > .neta-content, .neta-content")
        val footerEl = cardEl.selectFirst("> .neta-footer, .neta-footer")

        // Real HTML puts `<span class="neta-warning">（建议谨慎使用）</span>` inside `.neta-title`
        val warningParts = mutableListOf<String>()
        val cleanTitleEl = titleEl?.clone()
        cleanTitleEl?.select(".neta-warning")?.forEach { warn ->
            val cleaned = cleanWarningText(warn.text())
            if (cleaned.isNotEmpty()) warningParts += cleaned
            warn.remove()
        }
        cardEl.select(".neta-body > .neta-warning, > .neta-warning").forEach { warn ->
            val cleaned = cleanWarningText(warn.text())
            if (cleaned.isNotEmpty()) warningParts += cleaned
        }

        val titlePlain = cleanTitleEl?.text()?.trim().orEmpty()
            .ifBlank { cardEl.id().trim() }
            .ifBlank { "捏他条目 #${index + 1}" }
        val titleSpans = cleanTitleEl?.let {
            ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(it.childNodes()))
        }.orEmpty()
        val hasRichTitle = titleSpans.any { it is WikiInlineSpan.Link || it is WikiInlineSpan.Ruby }

        val bodyBlocks = mutableListOf<WikiBlock>()
        if (contentEl != null) {
            val parsed = ctx.parseContainerBlocks(contentEl)
            if (parsed.isNotEmpty()) {
                bodyBlocks += parsed
            } else {
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(contentEl.childNodes()))
                if (spans.isNotEmpty()) {
                    bodyBlocks += WikiBlock.Paragraph(spans)
                }
            }
        }

        val tags = footerEl?.select("a")?.mapNotNull { a ->
            val rawHref = a.attr("href")
            val rawQuery = rawHref.substringAfter('?', "").substringBefore('#')
            val label = a.text().trim().removePrefix("#").trim()
            val tagValue = WikiQueryParams.extractRawQueryParam(rawQuery, "tag")
                ?.let(WikiQueryParams::decodeQueryComponent)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: label
            if (tagValue.isEmpty()) return@mapNotNull null
            val meta = tagLookup[tagValue.lowercase()]
            DictionaryEntryTag(
                value = tagValue,
                label = label.ifEmpty { tagValue },
                category = meta?.category ?: FilterTagCategory.OTHER,
                targetPage = meta?.targetPage
            )
        }?.distinctBy { it.value.lowercase() }.orEmpty()

        val warningText = warningParts.distinct().joinToString(" · ")
        val contentPlain = contentEl?.text()?.trim().orEmpty()
        val searchable = buildString {
            append(titlePlain).append(' ')
            append(sectionLetter).append(' ')
            if (warningText.isNotBlank()) append(warningText).append(' ')
            tags.forEach { append(it.label).append(' ').append(it.value).append(' ') }
            append(contentPlain)
        }.lowercase()

        val cardId = cardEl.id().trim().ifBlank { "neta_${index}_$titlePlain" }

        return DictionaryEntry(
            id = cardId,
            title = titlePlain,
            titleSpans = if (hasRichTitle) titleSpans else emptyList(),
            sectionKey = sectionLetter,
            warningText = warningText,
            tags = tags,
            bodyBlocks = bodyBlocks,
            searchableText = searchable
        )
    }

    private fun cleanWarningText(raw: String): String =
        raw.trim()
            .removePrefix("（").removeSuffix("）")
            .removePrefix("(").removeSuffix(")")
            .trim()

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
}
