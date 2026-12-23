package cc.thbwiki.reader.data.parser.templates.collapsible

import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiInlineSpan
import cc.thbwiki.reader.data.parser.templates.TemplateContract
import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Decoupled parser for MediaWiki `.mw-collapsible` containers (including nested collapsibles
 * inside `wikitable` cells such as `人类村落` -> `基本信息` -> `出现作品` -> `游戏作品` / `书籍作品`).
 *
 * Verified against real THBWiki MediaWiki API HTML where the collapsible title is often a
 * direct [TextNode] (`游戏作品`) or inline `<a>` link (`<a href="/东方永夜抄">东方永夜抄</a>`)
 * preceding `<div class="mw-collapsible-content">`.
 */
object CollapsibleParser {

    fun parse(el: Element, ctx: TemplateParseContext): WikiBlock.Collapsible? {
        val collapsed = el.hasClass("mw-collapsed")
        val contentEl = el.selectFirst("> .mw-collapsible-content")
        val explicitTitleEl = el.selectFirst("> .${TemplateContract.CLASS_COLLAPSIBLE_TITLE}, > [${TemplateContract.ATTR_SLOT}=\"title\"]")

        val headerNodes = mutableListOf<Node>()
        if (explicitTitleEl != null) {
            headerNodes += explicitTitleEl.childNodes()
        } else if (contentEl != null) {
            for (node in el.childNodes()) {
                if (node === contentEl) break
                if (node is Element && node.hasClass("mw-collapsible-toggle")) continue
                headerNodes += node
            }
        } else {
            val firstNonEmpty = el.childNodes().firstOrNull { node ->
                when (node) {
                    is TextNode -> node.wholeText.isNotBlank()
                    is Element -> !node.hasClass("mw-collapsible-toggle") && node.text().isNotBlank()
                    else -> false
                }
            }
            if (firstNonEmpty != null) headerNodes += firstNonEmpty
        }

        val rawTitleSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(headerNodes))
        val plainTitle = buildString {
            rawTitleSpans.forEach { span ->
                when (span) {
                    is WikiInlineSpan.Text -> append(span.text)
                    is WikiInlineSpan.Link -> append(span.text)
                    is WikiInlineSpan.Heimu -> append(span.text)
                    is WikiInlineSpan.Ruby -> append(span.base)
                    is WikiInlineSpan.SourceBadge -> append("[${span.label}]")
                    is WikiInlineSpan.KeyCap -> append("[${span.text}]")
                    is WikiInlineSpan.MathFormula -> append(span.displayText)
                    is WikiInlineSpan.Tooltip -> append(span.text)
                    else -> Unit
                }
            }
        }.replace(Regex("\\s+"), " ").trim().ifBlank { "展开查看" }

        val hasRichTitle = rawTitleSpans.any { it is WikiInlineSpan.Link || it is WikiInlineSpan.Ruby }

        val blocks = if (contentEl != null) {
            ctx.parseContainerBlocks(contentEl)
        } else {
            val copy = el.clone()
            copy.select("> .mw-collapsible-toggle").remove()
            val firstIdx = copy.childNodes().indexOfFirst { node ->
                when (node) {
                    is TextNode -> node.wholeText.isNotBlank()
                    is Element -> node.text().isNotBlank()
                    else -> false
                }
            }
            if (firstIdx >= 0) {
                copy.childNode(firstIdx).remove()
            }
            ctx.parseContainerBlocks(copy)
        }

        if (blocks.isEmpty()) return null
        return WikiBlock.Collapsible(
            title = plainTitle,
            initiallyCollapsed = collapsed,
            blocks = blocks,
            titleSpans = if (hasRichTitle) rawTitleSpans else emptyList()
        )
    }

    /**
     * Parses table-based collapsible boxes such as `模板:Hide`
     * (`<table class="mw-collapsible mw-collapsed wikitable"><tr><th>标题</th></tr><tr><td>内容</td></tr></table>`).
     */
    fun parseTable(table: Element, ctx: TemplateParseContext): WikiBlock.Collapsible? {
        val trs = table.select("> thead > tr, > tbody > tr, > tfoot > tr, > tr")
        if (trs.size < 2) return null
        val collapsed = table.hasClass("mw-collapsed")
        val headerRow = trs.firstOrNull() ?: return null
        // If row 0 itself is a MediaWiki custom row toggle (`mw-customtoggle-*`), let DataTableParser
        // handle the table directly so row-level folding stays interactive without losing row 0.
        val firstRowIsCustomToggle = headerRow.className().contains("mw-customtoggle-") ||
            headerRow.selectFirst("[class*=mw-customtoggle-]") != null
        if (firstRowIsCustomToggle && !collapsed) return null

        val explicitTitleCell = table.selectFirst(".${TemplateContract.CLASS_HIDE_TITLE}, .${TemplateContract.CLASS_COLLAPSIBLE_TITLE}")
        val headerCells = if (explicitTitleCell != null) listOf(explicitTitleCell) else headerRow.select("> th, > td")
        val titleNodes = headerCells.flatMap { it.childNodes() }
        val rawTitleSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(titleNodes))
        val plainTitle = buildString {
            rawTitleSpans.forEach { span ->
                when (span) {
                    is WikiInlineSpan.Text -> append(span.text)
                    is WikiInlineSpan.Link -> append(span.text)
                    is WikiInlineSpan.Heimu -> append(span.text)
                    is WikiInlineSpan.Ruby -> append(span.base)
                    is WikiInlineSpan.SourceBadge -> append("[${span.label}]")
                    is WikiInlineSpan.KeyCap -> append("[${span.text}]")
                    is WikiInlineSpan.MathFormula -> append(span.displayText)
                    is WikiInlineSpan.Tooltip -> append(span.text)
                    else -> Unit
                }
            }
        }.replace(Regex("\\s+"), " ").trim().ifBlank { "展开查看" }
        val hasRichTitle = rawTitleSpans.any { it is WikiInlineSpan.Link || it is WikiInlineSpan.Ruby }

        val bodyRows = trs.drop(1)
        val hasCustomRowToggle = table.selectFirst("tr[id^=mw-customcollapsible-], [class*=mw-customtoggle-]") != null
        val isExplicitHideBox = table.hasClass(TemplateContract.CLASS_HIDE) ||
            table.selectFirst(".${TemplateContract.CLASS_HIDE_CONTENT}") != null
        val isSingleColumnHideBox = !hasCustomRowToggle &&
            (isExplicitHideBox || bodyRows.all { it.select("> th, > td").size == 1 })
        val blocks = if (isSingleColumnHideBox) {
            bodyRows.flatMap { tr ->
                val cell = tr.selectFirst("> td, > th") ?: return@flatMap emptyList()
                val nested = ctx.parseContainerBlocks(cell)
                if (nested.isNotEmpty()) nested else {
                    val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(cell.childNodes()))
                    if (spans.isNotEmpty()) listOf(WikiBlock.Paragraph(spans)) else emptyList()
                }
            }
        } else {
            val tableClone = table.clone().removeClass("mw-collapsible").removeClass("mw-collapsed")
            val parsedTable = cc.thbwiki.reader.data.parser.templates.datatable.DataTableParser.parse(
                tableClone,
                tableClone.select("> thead > tr, > tbody > tr, > tfoot > tr, > tr"),
                ctx
            )
            listOfNotNull(parsedTable)
        }
        if (blocks.isEmpty()) return null
        return WikiBlock.Collapsible(
            title = plainTitle,
            initiallyCollapsed = collapsed,
            blocks = blocks,
            titleSpans = if (hasRichTitle) rawTitleSpans else emptyList()
        )
    }

    /**
     * Parses legacy MediaWiki `.NavFrame` collapsible boxes (`.NavHead` + `.NavContent`).
     */
    fun parseNavFrame(el: Element, ctx: TemplateParseContext): WikiBlock.Collapsible? {
        val head = el.selectFirst("> .NavHead") ?: return null
        val content = el.selectFirst("> .NavContent") ?: return null
        val rawTitleSpans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(head.childNodes()))
        val plainTitle = head.text().trim().ifBlank { "展开查看" }
        val blocks = ctx.parseContainerBlocks(content).ifEmpty {
            val spans = ctx.trimLeadingTrailingBlankLines(ctx.parseInlineNodes(content.childNodes()))
            if (spans.isNotEmpty()) listOf(WikiBlock.Paragraph(spans)) else emptyList()
        }
        if (blocks.isEmpty()) return null
        return WikiBlock.Collapsible(
            title = plainTitle,
            initiallyCollapsed = true,
            blocks = blocks,
            titleSpans = if (rawTitleSpans.any { it is WikiInlineSpan.Link }) rawTitleSpans else emptyList()
        )
    }
}
