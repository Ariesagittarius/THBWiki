package cc.thbwiki.reader.data.parser.templates.musictemplate

import cc.thbwiki.reader.data.parser.templates.TemplateParseContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * Decoupled parser for THBWiki `音乐名模板目录` (`type=1` 中文 / `type=2` 日文 / `type=3` 英文).
 *
 * Verified directly against live `thwiki.cc` HTML:
 * - Language switcher `<div>` containing `"目前是<b>...</b>——切换语言："` + links with `type=1/2/3`.
 * - Work sections `<h2>` followed by one or more `<dl>` (full titles + map links) and
 *   `<table class="wikitable sortable">` with:
 *   - Row 0: `<th colspan="4">XXX音乐名</th><th colspan="2">YYY音乐名/不存在</th>` or `<th colspan="6">XXX音乐名</th>`
 *   - Row 1: `<th colspan="2">游戏内序号</th><th colspan="2">游戏关卡号</th><th colspan="2">专辑内序号</th>`
 *   - Data rows: 6 `<td>` cells (`gameIdx, gameTitle, stageCode, stageTitle, albumIdx, albumTitle`).
 */
object MusicTemplateCatalogParser {

    data class ParseOutcome(
        val data: MusicTemplateCatalogData,
        val anchorElement: Element,
        val consumedElements: List<Element>
    )

    fun parseFromRoot(
        root: Element,
        @Suppress("UNUSED_PARAMETER") ctx: TemplateParseContext? = null,
        queryParams: Map<String, String> = emptyMap()
    ): ParseOutcome? {
        val topChildren = root.children().toList()
        val switcherEl = findLanguageSwitcher(topChildren)
        val hasCatalogTables = topChildren.any { isMusicTemplateTable(it) }
        if (switcherEl == null && !hasCatalogTables) return null
        if (!hasCatalogTables) return null

        val detectedLang = detectLanguage(switcherEl, queryParams)
        val consumed = mutableListOf<Element>()
        switcherEl?.let { consumed += it }

        val sections = mutableListOf<MusicTemplateSection>()
        var currentSectionHeading: Element? = null
        var currentSectionTitle = ""
        var currentGroups = mutableListOf<MusicTemplateWorkGroup>()
        var pendingDl: Element? = null
        var firstTableOrHeading: Element? = switcherEl

        fun flushSection() {
            if (currentGroups.isNotEmpty()) {
                val secTitle = currentSectionTitle.ifBlank { "曲目目录" }
                val secId = "sec_${sections.size}_$secTitle"
                sections += MusicTemplateSection(
                    sectionId = secId,
                    sectionTitle = secTitle,
                    groups = currentGroups.toList()
                )
                currentGroups = mutableListOf()
            }
        }

        val startIdx = switcherEl?.let { topChildren.indexOf(it) + 1 } ?: 0
        for (i in startIdx until topChildren.size) {
            val child = topChildren[i]
            val tag = child.tagName().lowercase()

            // Remove empty TOC placeholder div right after switcher
            if (tag == "div" && child.text().isBlank() && child.children().isEmpty() && sections.isEmpty() && currentSectionHeading == null) {
                consumed += child
                continue
            }

            val hLevel = extractHeadingLevel(child)
            if (hLevel == 2) {
                flushSection()
                currentSectionHeading = child
                currentSectionTitle = extractHeadingText(child)
                pendingDl = null
                if (firstTableOrHeading == null) firstTableOrHeading = child
                continue
            }

            if (tag == "dl" && child.select("dt").isNotEmpty()) {
                pendingDl = child
                continue
            }

            if (tag == "table" && isMusicTemplateTable(child)) {
                currentSectionHeading?.let {
                    if (it !in consumed) consumed += it
                }
                pendingDl?.let {
                    if (it !in consumed) consumed += it
                }
                consumed += child
                if (firstTableOrHeading == null) firstTableOrHeading = child

                val group = parseWorkTable(
                    table = child,
                    dlEl = pendingDl,
                    sectionTitle = currentSectionTitle.ifBlank { "曲目目录" },
                    groupIdx = currentGroups.size,
                    lang = detectedLang
                )
                if (group != null) {
                    currentGroups += group
                }
                pendingDl = null
            }
        }
        flushSection()

        if (sections.isEmpty()) return null
        val anchor = firstTableOrHeading ?: return null

        return ParseOutcome(
            data = MusicTemplateCatalogData(
                language = detectedLang,
                sections = sections
            ),
            anchorElement = anchor,
            consumedElements = consumed
        )
    }

    /**
     * Standalone HTML parser used by [MusicTemplateCatalogRepository] when silently fetching
     * another language (`type=1/2/3`) via `api.php?action=parse`.
     */
    fun parseFromHtml(
        html: String,
        expectedLang: MusicTemplateLang
    ): MusicTemplateCatalogData? {
        if (html.isBlank()) return null
        val doc = Jsoup.parseBodyFragment(html)
        val root = doc.selectFirst(".mw-parser-output") ?: doc.body()
        return parseFromRoot(
            root = root,
            ctx = null,
            queryParams = mapOf("type" to expectedLang.urlType.toString())
        )?.data
    }

    private fun findLanguageSwitcher(children: List<Element>): Element? {
        return children.firstOrNull { el ->
            val txt = el.text()
            txt.contains("切换语言") && el.select("a[href]").any { a ->
                val href = a.attr("href")
                href.contains("type=1") || href.contains("type=2") || href.contains("type=3")
            }
        }
    }

    private fun detectLanguage(
        switcherEl: Element?,
        queryParams: Map<String, String>
    ): MusicTemplateLang {
        val boldLabel = switcherEl?.selectFirst("b, strong")?.text()?.trim().orEmpty()
        if (boldLabel.isNotEmpty()) {
            return MusicTemplateLang.fromDisplayLabel(boldLabel)
        }
        return MusicTemplateLang.fromUrlType(queryParams["type"])
    }

    internal fun isMusicTemplateTable(el: Element): Boolean {
        if (!el.tagName().equals("table", ignoreCase = true)) return false
        val rows = el.select("tbody > tr, > tr")
        if (rows.size < 3) return false
        val subHeaders = rows[1].select("> th, > td").map { it.text().trim() }
        return subHeaders.size == 3 &&
            subHeaders[0].contains("游戏内序号") &&
            subHeaders[1].contains("游戏关卡号") &&
            subHeaders[2].contains("专辑内序号")
    }

    private fun parseWorkTable(
        table: Element,
        dlEl: Element?,
        sectionTitle: String,
        groupIdx: Int,
        lang: MusicTemplateLang
    ): MusicTemplateWorkGroup? {
        val rows = table.select("tbody > tr, > tr")
        if (rows.size < 3) return null

        val topThs = rows[0].select("> th, > td")
        val gameTplName: String?
        val albumTplName: String?

        when (topThs.size) {
            1 -> {
                val single = cleanTemplateName(topThs[0].text())
                gameTplName = single
                albumTplName = single
            }
            else -> {
                gameTplName = cleanTemplateName(topThs.getOrNull(0)?.text().orEmpty())
                albumTplName = cleanTemplateName(topThs.getOrNull(1)?.text().orEmpty())
            }
        }

        val dtTexts = dlEl?.select("dt")?.map { it.text().trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val workFullTitle = dtTexts.firstOrNull()
            ?: gameTplName?.removeSuffix("音乐名")?.takeIf { it.isNotBlank() }
            ?: albumTplName?.removeSuffix("音乐名")?.takeIf { it.isNotBlank() }
            ?: sectionTitle
        val albumFullTitle = dtTexts.getOrNull(1).orEmpty()

        val tracks = mutableListOf<MusicTemplateTrack>()
        for (rIdx in 2 until rows.size) {
            val tds = rows[rIdx].select("> td")
            if (tds.size < 6) continue

            val gameIdx = tds[0].text().trim()
            val gameTitle = tds[1].text().trim()
            val stageCode = tds[2].text().trim()
            val stageTitle = tds[3].text().trim()
            val albumIdx = tds[4].text().trim()
            val albumTitle = tds[5].text().trim()

            val displayTitle = gameTitle.ifBlank { stageTitle }.ifBlank { albumTitle }
            if (displayTitle.isBlank()) continue

            val albumVariant = albumTitle.takeIf {
                it.isNotBlank() && !it.equals(displayTitle, ignoreCase = true)
            }.orEmpty()

            val primaryCode = when {
                gameTplName != null && gameIdx.isNotBlank() ->
                    formatTemplateCall(gameTplName, lang, gameIdx)
                gameTplName != null && stageCode.isNotBlank() ->
                    formatTemplateCall(gameTplName, lang, stageCode)
                albumTplName != null && albumIdx.isNotBlank() ->
                    formatTemplateCall(albumTplName, lang, albumIdx)
                else -> ""
            }

            val stageCodeCall = if (gameTplName != null && stageCode.isNotBlank()) {
                val candidate = formatTemplateCall(gameTplName, lang, stageCode)
                candidate.takeIf { it != primaryCode }
            } else null

            val albumCodeCall = if (albumTplName != null && albumIdx.isNotBlank()) {
                val candidate = formatTemplateCall(albumTplName, lang, albumIdx)
                candidate.takeIf { it != primaryCode && it != stageCodeCall }
            } else null

            val slotKey = "$sectionTitle|$groupIdx|${rIdx - 2}"
            val searchable = buildString {
                append(displayTitle).append(' ')
                if (albumVariant.isNotBlank()) append(albumVariant).append(' ')
                append(gameIdx).append(' ').append(stageCode).append(' ').append(albumIdx).append(' ')
                append(primaryCode).append(' ')
                if (stageCodeCall != null) append(stageCodeCall).append(' ')
                if (albumCodeCall != null) append(albumCodeCall).append(' ')
                append(sectionTitle).append(' ').append(workFullTitle)
            }.lowercase()

            tracks += MusicTemplateTrack(
                slotKey = slotKey,
                gameIndex = gameIdx,
                stageCode = stageCode,
                albumIndex = albumIdx,
                displayTitle = displayTitle,
                albumVariantTitle = albumVariant,
                wikiTarget = displayTitle,
                primaryTemplateCode = primaryCode,
                stageTemplateCode = stageCodeCall,
                albumTemplateCode = albumCodeCall,
                searchableText = searchable
            )
        }

        if (tracks.isEmpty()) return null

        return MusicTemplateWorkGroup(
            groupId = "${sectionTitle}_grp_$groupIdx",
            workFullTitle = workFullTitle,
            albumFullTitle = albumFullTitle,
            gameTemplateName = gameTplName,
            albumTemplateName = albumTplName,
            tracks = tracks
        )
    }

    internal fun formatTemplateCall(
        templateName: String,
        lang: MusicTemplateLang,
        indexCode: String
    ): String = "{{${templateName.trim()}|${lang.templateArg}|${indexCode.trim()}}}"

    private fun cleanTemplateName(raw: String): String? {
        val clean = raw.trim()
        if (clean.isEmpty() || clean == "不存在" || clean == "-") return null
        return clean
    }

    private fun extractHeadingLevel(el: Element): Int? {
        val tag = el.tagName().lowercase()
        if (tag in setOf("h2", "h3")) return tag.substring(1).toIntOrNull()
        if (tag == "div" && el.hasClass("mw-heading")) {
            val inner = el.selectFirst("> h2, > h3") ?: return null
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
