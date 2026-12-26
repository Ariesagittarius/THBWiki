package cc.thbwiki.reader.data.parser.templates.navbox

import cc.thbwiki.reader.data.model.NavboxGroup
import cc.thbwiki.reader.data.model.NavboxLink
import cc.thbwiki.reader.data.model.NavboxSection
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element

/**
 * Decoupled hierarchical parser for THBWiki `.navbox` / `.navbox-subgroup` templates.
 *
 * Verified against live THBWiki MediaWiki API HTML (`八云紫` -> `官方角色导航`, `东方凭依华`, etc.):
 * - Outer `<table class="navbox">` wrapping inner `<table class="nowraplinks mw-collapsible">`
 * - `<th class="navbox-title">` (stripping `.navbar` "查 • 编")
 * - `<td class="navbox-abovebelow">` (above / below rich editorial notes)
 * - Recursive `<td/th class="navbox-group">` + `<td class="navbox-list">` rows
 * - Nested `<table class="... navbox-subgroup">` (including collapsible subgroups like `PC-98平台` / `Windows平台`)
 * - Preserves ALL links without truncation and flags `<a class="mw-selflink">` as `isCurrentPage = true`.
 */
object NavboxParser {

    fun parse(navEl: Element, ctx: TemplateParseContext): NavboxGroup? {
        if (TemplateContract.isExcludedFromNavbox(navEl)) return null
        // Unwrap outer wrapper table if it contains an inner navbox table
        val innerTable = navEl.selectFirst("> tbody > tr > td > table, > tr > td > table") ?: navEl

        val titleEl = innerTable.selectFirst("> tbody > tr > th.navbox-title, > tr > th.navbox-title")
            ?: navEl.selectFirst(".navbox-title")
        val (titleText, titleTarget) = extractTitleAndTarget(titleEl, ctx)
        val finalTitle = titleText.ifBlank { "相关导航" }

        val isCollapsed = innerTable.hasClass("mw-collapsed") || navEl.hasClass("mw-collapsed")
        val isUncollapsed = innerTable.hasClass("uncollapsed") || navEl.hasClass("uncollapsed")
        val initialExpanded = isUncollapsed && !isCollapsed

        val imageEl = innerTable.selectFirst(
            "> tbody > tr > td.navbox-image img, > tr > td.navbox-image img, " +
                "> tbody > tr > td.navbox-imageleft img, > tr > td.navbox-imageleft img"
        ) ?: innerTable.selectFirst("td.navbox-image img, td.navbox-imageleft img")
        val rawImageUrl = imageEl?.let { ctx.extractBestImageUrl(it) }
        val isDecorativeSmallIcon = imageEl != null && run {
            val urlLower = rawImageUrl.orEmpty().lowercase()
            val w = imageEl.attr("width").trim().toIntOrNull()
            val h = imageEl.attr("height").trim().toIntOrNull()
            urlLower.contains("/template/") ||
                urlLower.contains("info.png") ||
                (w != null && w in 1..64) ||
                (h != null && h in 1..64)
        }
        val imageUrl = if (isDecorativeSmallIcon) null else rawImageUrl
        val imageAlt = if (imageUrl == null) "" else imageEl?.attr("alt")?.trim().orEmpty()

        var aboveSpans: List<WikiInlineSpan> = emptyList()
        var belowSpans: List<WikiInlineSpan> = emptyList()
        val sections = mutableListOf<NavboxSection>()

        val directRows = directTableRows(innerTable)
        var seenBodyRow = false

        for (tr in directRows) {
            if (tr.selectFirst("> th.navbox-title") != null) continue

            val aboveBelowEl = tr.selectFirst("> td.navbox-abovebelow, > th.navbox-abovebelow")
            if (aboveBelowEl != null) {
                val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(aboveBelowEl.childNodes()))
                if (spans.isNotEmpty()) {
                    if (!seenBodyRow && aboveSpans.isEmpty()) {
                        aboveSpans = spans
                    } else {
                        belowSpans = spans
                    }
                }
                continue
            }

            val parsedRowSections = parseNavboxRow(tr, ctx)
            if (parsedRowSections.isNotEmpty()) {
                seenBodyRow = true
                sections += parsedRowSections
            }
        }

        // Flatten all links (no 45-item truncation) for backward compatibility & total count
        val flatLinks = mutableListOf<NavboxLink>()
        val seenKeys = HashSet<String>()
        fun collectLinks(sec: NavboxSection) {
            sec.links.forEach { link ->
                val key = "${link.title}|${link.targetPage}"
                if (seenKeys.add(key)) flatLinks += link
            }
            sec.children.forEach(::collectLinks)
        }
        sections.forEach(::collectLinks)

        // Fallback for non-standard navboxes without .navbox-list structure
        if (flatLinks.isEmpty()) {
            val fallbackLinks = extractLinksFromElement(innerTable, ctx)
            if (fallbackLinks.isEmpty()) return null
            return NavboxGroup(
                title = finalTitle,
                links = fallbackLinks,
                titleTargetPage = titleTarget,
                aboveSpans = aboveSpans,
                belowSpans = belowSpans,
                sections = listOf(NavboxSection(links = fallbackLinks)),
                totalLinkCount = fallbackLinks.size,
                initialExpanded = initialExpanded,
                imageUrl = imageUrl,
                imageAlt = imageAlt
            )
        }

        return NavboxGroup(
            title = finalTitle,
            links = flatLinks,
            titleTargetPage = titleTarget,
            aboveSpans = aboveSpans,
            belowSpans = belowSpans,
            sections = sections,
            totalLinkCount = flatLinks.size,
            initialExpanded = initialExpanded,
            imageUrl = imageUrl,
            imageAlt = imageAlt
        )
    }

    private fun parseNavboxRow(tr: Element, ctx: TemplateParseContext): List<NavboxSection> {
        val groupEl = tr.selectFirst("> th.navbox-group, > td.navbox-group")
        val listEl = tr.selectFirst("> td.navbox-list, > th.navbox-list")
        if (groupEl == null && listEl == null) return emptyList()

        val (groupLabel, groupTarget) = extractLabelAndTarget(groupEl, ctx)

        if (listEl == null) return emptyList()

        // Check for nested navbox-subgroup tables inside this list cell (supporting arbitrary div wrappers
        // without double-matching tables inside deeper nested subgroups).
        val directSubTables = listEl.select("table.navbox-subgroup, > table").filter { sub ->
            var p = sub.parent()
            var nestedInTable = false
            while (p != null && p !== listEl) {
                if (p.tagName().equals("table", ignoreCase = true)) {
                    nestedInTable = true
                    break
                }
                p = p.parent()
            }
            !nestedInTable
        }
        if (directSubTables.isNotEmpty()) {
            val childSections = mutableListOf<NavboxSection>()
            for (subTable in directSubTables) {
                childSections += parseSubgroupTable(subTable, ctx)
            }
            if (childSections.isEmpty()) return emptyList()
            return if (groupLabel.isNotBlank()) {
                listOf(
                    NavboxSection(
                        label = groupLabel,
                        labelTargetPage = groupTarget,
                        children = childSections
                    )
                )
            } else {
                childSections
            }
        }

        // Leaf list cell
        val links = extractLinksFromElement(listEl, ctx)
        if (links.isEmpty()) return emptyList()
        return listOf(
            NavboxSection(
                label = groupLabel,
                labelTargetPage = groupTarget,
                links = links
            )
        )
    }

    private fun parseSubgroupTable(subTable: Element, ctx: TemplateParseContext): List<NavboxSection> {
        val titleEl = subTable.selectFirst("> tbody > tr > th.navbox-title, > tr > th.navbox-title")
        val (subTitle, subTarget) = extractTitleAndTarget(titleEl, ctx)
        val isCollapsible = subTable.hasClass("mw-collapsible")
        val isCollapsed = subTable.hasClass("mw-collapsed") && !subTable.hasClass("uncollapsed")

        val children = mutableListOf<NavboxSection>()
        for (tr in directTableRows(subTable)) {
            if (tr.selectFirst("> th.navbox-title") != null) continue
            children += parseNavboxRow(tr, ctx)
        }
        if (children.isEmpty()) return emptyList()

        return if (subTitle.isNotBlank()) {
            listOf(
                NavboxSection(
                    label = subTitle,
                    labelTargetPage = subTarget,
                    collapsible = isCollapsible,
                    initiallyCollapsed = isCollapsed,
                    children = children
                )
            )
        } else {
            children
        }
    }

    private fun directTableRows(table: Element): List<Element> {
        val out = mutableListOf<Element>()
        for (child in table.children()) {
            val tag = child.tagName().lowercase()
            if (tag == "tr") {
                out += child
            } else if (tag == "tbody" || tag == "thead" || tag == "tfoot") {
                out += child.select("> tr")
            }
        }
        return out
    }

    private fun extractTitleAndTarget(titleEl: Element?, ctx: TemplateParseContext): Pair<String, String?> {
        if (titleEl == null) return "" to null
        val clone = titleEl.clone()
        clone.select(".navbar, .mw-collapsible-toggle").remove()
        val text = clone.text().replace(Regex("\\s+"), " ").trim()
        val linkEl = clone.selectFirst("a[href]")
        val target = linkEl?.let { ctx.extractWikiTarget(it) }
            ?.takeIf { !it.startsWith("模板:") && !it.startsWith("Template:") }
        return text to target
    }

    private fun extractLabelAndTarget(groupEl: Element?, ctx: TemplateParseContext): Pair<String, String?> {
        if (groupEl == null) return "" to null
        val text = groupEl.text().replace(Regex("\\s+"), " ").trim()
        val linkEl = groupEl.selectFirst("a[href]")
        val target = linkEl?.let { ctx.extractWikiTarget(it) }
            ?.takeIf { !it.startsWith("模板:") && !it.startsWith("Template:") }
        return text to target
    }

    private fun extractLinksFromElement(el: Element, ctx: TemplateParseContext): List<NavboxLink> {
        val out = mutableListOf<NavboxLink>()
        val seen = HashSet<String>()
        for (a in el.select("a")) {
            if (a.parents().any { it.hasClass("navbar") || it.hasClass("mw-editsection") }) continue
            val label = a.text().replace(Regex("\\s+"), " ").trim()
            if (label.isBlank() || label in setOf("查", "论", "编", "讨", "看", "折叠", "展开")) continue

            val isSelfLink = a.hasClass("mw-selflink") || a.hasClass("selflink")
            if (isSelfLink) {
                if (seen.add("SELF:$label")) {
                    out += NavboxLink(
                        title = label,
                        targetPage = label,
                        isRedLink = false,
                        isCurrentPage = true
                    )
                }
                continue
            }

            val target = ctx.extractWikiTarget(a) ?: continue
            if (target.startsWith("文件:") || target.startsWith("File:") ||
                target.startsWith("分类:") || target.startsWith("Category:")
            ) continue
            val isRed = a.hasClass("new") || a.attr("href").contains("redlink=1")
            if (seen.add("$label|$target")) {
                out += NavboxLink(
                    title = label,
                    targetPage = target,
                    isRedLink = isRed,
                    isCurrentPage = false
                )
            }
        }
        return out
    }
}
