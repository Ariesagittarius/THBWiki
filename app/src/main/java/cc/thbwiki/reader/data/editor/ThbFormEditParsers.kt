package cc.thbwiki.reader.data.editor

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pure, JVM-testable parsers and evaluation engines faithfully implementing THBWiki's official
 * web editing extensions:
 * 1. Official page framework boilerplates (`模板:页面模板/...` / `分类:页面插入模板`) with MediaWiki preload semantics.
 * 2. Form Edit Extension 0.7.2 parameter & category hints (`MediaWiki:Edit-hint-definition`).
 * 3. Form Edit / Suggest Engine (`MediaWiki:Suggest-definition` + `MediaWiki:Suggest-list-*`)
 *    supporting `cat=`, `sep=`, `number=@`/`start=`, `:+`/`:−` conditional rules, `get=`, and initial snippets.
 */
object ThbFormEditParsers {

    const val BOILERPLATE_PREFIX = "模板:页面模板/"
    const val EDIT_HINT_DEFINITION_TITLE = "MediaWiki:Edit-hint-definition"
    const val SUGGEST_DEFINITION_TITLE = "MediaWiki:Suggest-definition"
    const val SUGGEST_LIST_PREFIX = "MediaWiki:Suggest-list-"

    private val ONLYINCLUDE_REGEX = Regex(
        pattern = "<onlyinclude>(.*?)</onlyinclude>",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val NOINCLUDE_REGEX = Regex(
        pattern = "<noinclude>.*?</noinclude>",
        options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val INCLUDEONLY_TAG_REGEX = Regex(
        pattern = "</?includeonly\\s*/?>",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val PRE_NOWIKI_TAG_REGEX = Regex(
        pattern = "</?(?:pre|nowiki)\\s*/?>",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val CATEGORY_LINK_REGEX = Regex(
        pattern = "\\[\\[(?:分类|分類|Category):([^\\]|#]+)(?:\\|[^\\]]*)?\\]\\]",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val BR_TAG_REGEX = Regex(
        pattern = "<br\\s*/?>",
        options = setOf(RegexOption.IGNORE_CASE)
    )
    private val SECTION_HEADER_REGEX = Regex("^==\\s*(.+?)\\s*==\\s*$")
    private val RULE_LINE_REGEX = Regex("^\\*\\s*([^\\[]*?)\\s*\\[(.+)\\]\\s*$")
    private val TRAILING_DIGITS_REGEX = Regex("^(.+?)(\\d+)$")
    private val TEMPLATE_HEADER_REGEX = Regex("\\{\\{\\s*([^|{}\\[\\]#<>\\n]+)")

    /**
     * Verified official 23 `模板:页面模板/...` entries on `thwiki.cc` (offline fallback only;
     * production always refreshes dynamically from `list=allpages&apnamespace=10&apprefix=页面模板/`).
     */
    val FALLBACK_BOILERPLATE_NAMES: List<String> = listOf(
        "同人专辑",
        "同人志",
        "同人社团",
        "同人游戏",
        "同人视频",
        "周边",
        "模型周边",
        "单曲页面",
        "同人曲目评分",
        "CD列表",
        "同人展会",
        "同人活动",
        "活动摊位列表",
        "官方角色",
        "官方角色（旧作）",
        "西方角色",
        "现实人物",
        "东方关联人物",
        "官方场景",
        "原曲页面",
        "符卡页面",
        "曲目歌词",
        "游戏对话"
    )

    fun buildBoilerplateEntry(fullOrBareTitle: String): ThbPageBoilerplateEntry {
        val trimmed = fullOrBareTitle.trim()
        val name = when {
            trimmed.startsWith(BOILERPLATE_PREFIX) -> trimmed.removePrefix(BOILERPLATE_PREFIX)
            trimmed.startsWith("Template:页面模板/") -> trimmed.removePrefix("Template:页面模板/")
            trimmed.startsWith("页面模板/") -> trimmed.removePrefix("页面模板/")
            else -> trimmed
        }.trim()
        val canonicalFull = "$BOILERPLATE_PREFIX$name"
        return ThbPageBoilerplateEntry(
            name = name,
            fullTitle = canonicalFull,
            group = inferBoilerplateGroup(name),
            recommendedNamespaceId = inferRecommendedNamespaceId(name),
            linkedCategories = inferCategoriesForBoilerplateName(name)
        )
    }

    fun buildFallbackBoilerplateCatalog(): CachedBoilerplateCatalog = CachedBoilerplateCatalog(
        entries = FALLBACK_BOILERPLATE_NAMES.map { buildBoilerplateEntry(it) },
        fetchedAtMs = 0L,
        isFallback = true
    )

    fun parseBoilerplateAllPages(root: JsonObject): List<ThbPageBoilerplateEntry> {
        val query = root["query"]?.jsonObject ?: return emptyList()
        val allPages = query["allpages"]?.jsonArray ?: return emptyList()
        val out = ArrayList<ThbPageBoilerplateEntry>(allPages.size)
        val seen = HashSet<String>()
        for (elem in allPages) {
            val title = elem.jsonObject["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank()) continue
            val entry = buildBoilerplateEntry(title)
            if (entry.name.isNotBlank() && seen.add(entry.fullTitle)) {
                out.add(entry)
            }
        }
        return out.sortedWith(compareBy<ThbPageBoilerplateEntry> { it.group.ordinal }.thenBy { it.name })
    }

    fun inferBoilerplateGroup(name: String): ThbBoilerplateGroup = when {
        name.contains("歌词") || name.contains("对话") -> ThbBoilerplateGroup.LYRICS_DIALOGUE
        name.contains("角色") || name.contains("人物") -> ThbBoilerplateGroup.CHARACTERS_PEOPLE
        name.contains("展会") || name.contains("活动") || name.contains("摊位") || name.contains("列表") ->
            ThbBoilerplateGroup.EVENTS_LISTS
        name.contains("同人") || name.contains("周边") || name.contains("单曲") ->
            ThbBoilerplateGroup.DOUJIN_WORKS
        else -> ThbBoilerplateGroup.OFFICIAL_DATA
    }

    fun inferRecommendedNamespaceId(name: String): Int = when (name) {
        "曲目歌词" -> 512
        "游戏对话" -> 508
        else -> 0
    }

    fun inferCategoriesForBoilerplateName(name: String): List<String> = when (name) {
        "同人社团" -> listOf("同人社团")
        "同人专辑" -> listOf("同人专辑")
        "同人志" -> listOf("同人志")
        "同人游戏" -> listOf("同人游戏", "同人软件")
        "同人视频" -> listOf("同人视频")
        "周边" -> listOf("周边")
        "模型周边" -> listOf("模型周边")
        "同人展会" -> listOf("同人展会", "同人活动", "活动")
        "同人活动" -> listOf("同人活动", "活动")
        "活动摊位列表" -> listOf("活动摊位列表")
        "曲目歌词" -> listOf("曲目歌词", "歌词")
        "现实人物" -> listOf("现实人物")
        else -> emptyList()
    }

    /**
     * Implements MediaWiki `EditPage::getPreloadedContent` semantics for `preload=模板:页面模板/...`:
     * 1. If `<onlyinclude>...</onlyinclude>` blocks exist, keep only their inner contents.
     * 2. Remove `<noinclude>...</noinclude>` blocks (e.g. `[[分类:页面插入模板]]`).
     * 3. Unwrap `<includeonly>` / `</includeonly>` tags while preserving inner wikitext.
     * 4. Normalize CRLF and trim redundant outer blank lines.
     */
    fun stripMediaWikiPreloadMarkup(raw: String): String {
        if (raw.isEmpty()) return ""
        val normalized = raw.replace("\r\n", "\n").replace("\r", "\n")
        val onlyMatches = ONLYINCLUDE_REGEX.findAll(normalized).toList()
        val afterOnlyInclude = if (onlyMatches.isNotEmpty()) {
            onlyMatches.joinToString(separator = "") { it.groupValues[1] }
        } else {
            normalized
        }
        val withoutNoInclude = NOINCLUDE_REGEX.replace(afterOnlyInclude, "")
        val unwrapped = INCLUDEONLY_TAG_REGEX.replace(withoutNoInclude, "")
        val trimmed = unwrapped.trim('\n', '\r')
        return if (trimmed.isEmpty()) "" else "$trimmed\n"
    }

    /**
     * Parses `MediaWiki:Edit-hint-definition` into a structured [ThbEditHintIndex].
     */
    fun parseEditHintDefinition(wikitext: String, fetchedAtMs: Long = 0L): ThbEditHintIndex {
        if (wikitext.isBlank()) return ThbEditHintIndex(emptyList(), fetchedAtMs)
        val rules = ArrayList<ThbEditHintRule>(128)
        var currentSection = ""
        val lines = wikitext.replace("\r\n", "\n").split('\n')
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("[[")) continue
            val secMatch = SECTION_HEADER_REGEX.matchEntire(line)
            if (secMatch != null) {
                currentSection = secMatch.groupValues[1].trim()
                continue
            }
            val ruleMatch = RULE_LINE_REGEX.matchEntire(line) ?: continue
            val paramName = ruleMatch.groupValues[1].trim()
            val bracketBody = ruleMatch.groupValues[2]
            val parts = splitUnescapedPipes(bracketBody)
            if (parts.isEmpty()) continue
            val hintText = cleanHintMarkup(parts[0])
            if (hintText.isBlank()) continue

            val categories = LinkedHashSet<String>()
            var supportsNumbered = false
            var cssClass = "edit-tip"
            for (i in 1 until parts.size) {
                val opt = parts[i].trim()
                when {
                    opt.startsWith("cat=", ignoreCase = true) -> {
                        opt.substring(4).split(',', '，').forEach { c ->
                            val clean = c.trim()
                            if (clean.isNotEmpty()) categories.add(clean)
                        }
                    }
                    opt.startsWith("count=", ignoreCase = true) -> {
                        if (opt.substring(6).trim().isNotEmpty()) {
                            supportsNumbered = true
                        }
                    }
                    opt.startsWith("class=", ignoreCase = true) -> {
                        cssClass = opt.substring(6).trim().ifEmpty { "edit-tip" }
                    }
                }
            }
            if (categories.isEmpty() && currentSection.isNotEmpty()) {
                categories.add(currentSection)
            }
            rules.add(
                ThbEditHintRule(
                    section = currentSection,
                    paramName = paramName,
                    hintText = hintText,
                    categories = categories,
                    supportsNumberedSuffix = supportsNumbered,
                    cssClass = cssClass
                )
            )
        }
        return ThbEditHintIndex(rules = rules, fetchedAtMs = fetchedAtMs)
    }

    /**
     * Resolves the best-matching [ThbEditHintRule] for [paramName] given inferred [activeCategories].
     */
    fun resolveEditHint(
        index: ThbEditHintIndex,
        paramName: String,
        activeCategories: Set<String>
    ): ThbEditHintRule? {
        val cleanParam = paramName.trim()
        if (cleanParam.isEmpty() || index.rules.isEmpty()) return null
        val digitMatch = TRAILING_DIGITS_REGEX.matchEntire(cleanParam)
        val baseWithoutDigits = digitMatch?.groupValues?.get(1)?.trim()

        var bestRule: ThbEditHintRule? = null
        var bestScore = -1
        for (rule in index.rules) {
            if (rule.paramName.isEmpty()) continue
            val exactMatch = rule.paramName == cleanParam
            val numberedMatch = !exactMatch &&
                rule.supportsNumberedSuffix &&
                baseWithoutDigits != null &&
                rule.paramName == baseWithoutDigits
            if (!exactMatch && !numberedMatch) continue

            val categoryOverlap = activeCategories.isNotEmpty() &&
                rule.categories.any { it in activeCategories }
            val score = (if (categoryOverlap) 100 else 0) +
                (if (exactMatch) 20 else 10) +
                (if (rule.categories.size <= 2) 5 else 0)
            if (score > bestScore) {
                bestScore = score
                bestRule = rule
            }
        }
        // Only return a non-category-matched fallback if the user has no inferred category or
        // the hint is shared across common doujin works.
        if (bestRule != null && activeCategories.isNotEmpty() && bestScore < 100) {
            val isGenericDoujin = bestRule.section == "同人作品通用" || bestRule.section == "同人作品工艺"
            if (!isGenericDoujin && bestRule.categories.none { it in activeCategories }) {
                return null
            }
        }
        return bestRule
    }

    fun resolveCategoryGeneralHint(
        index: ThbEditHintIndex,
        activeCategories: Set<String>
    ): ThbEditHintRule? {
        if (activeCategories.isEmpty()) return null
        return index.rules.firstOrNull { rule ->
            rule.isCategoryGeneralHint && rule.categories.any { it in activeCategories }
        }
    }

    /**
     * Parses `MediaWiki:Suggest-definition` into a structured [ThbSuggestIndex].
     * Preserves block-level category inheritance from `*[...初始建议|cat=...]`.
     */
    fun parseSuggestDefinition(wikitext: String, fetchedAtMs: Long = 0L): ThbSuggestIndex {
        if (wikitext.isBlank()) return ThbSuggestIndex(emptyList(), fetchedAtMs)
        val rules = ArrayList<ThbSuggestRule>(128)
        var inheritedCategories: Set<String> = emptySet()

        val lines = wikitext.replace("\r\n", "\n").split('\n')
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                inheritedCategories = emptySet()
                continue
            }
            if (line.startsWith("[[")) continue
            val match = RULE_LINE_REGEX.matchEntire(line) ?: continue
            val lhs = match.groupValues[1].trim()
            val bracketParts = splitUnescapedPipes(match.groupValues[2])
            if (bracketParts.isEmpty()) continue
            val listName = bracketParts[0].trim()
            if (listName.isEmpty()) continue

            val explicitCategories = LinkedHashSet<String>()
            var separator: String? = null
            var numberPlaceholder: String? = null
            var numberStart = 1
            var isFullMatch = false
            var isAjax = false
            var isRaw = false
            var limit: Int? = null
            val getFromParams = ArrayList<String>()
            var splitDelimiter: String? = null

            for (i in 1 until bracketParts.size) {
                val opt = bracketParts[i].trim()
                when {
                    opt.startsWith("cat=", ignoreCase = true) -> {
                        opt.substring(4).split(',', '，').forEach { c ->
                            val clean = c.trim()
                            if (clean.isNotEmpty()) explicitCategories.add(clean)
                        }
                    }
                    opt.startsWith("sep=", ignoreCase = true) -> {
                        separator = opt.substring(4)
                    }
                    opt.startsWith("number=", ignoreCase = true) -> {
                        numberPlaceholder = opt.substring(7).ifEmpty { "@" }
                    }
                    opt.startsWith("start=", ignoreCase = true) -> {
                        numberStart = opt.substring(6).trim().toIntOrNull() ?: 1
                    }
                    opt.equals("full", ignoreCase = true) -> isFullMatch = true
                    opt.equals("ajax", ignoreCase = true) -> isAjax = true
                    opt.equals("raw", ignoreCase = true) -> isRaw = true
                    opt.startsWith("limit=", ignoreCase = true) -> {
                        limit = opt.substring(6).trim().toIntOrNull()
                    }
                    opt.startsWith("get=", ignoreCase = true) -> {
                        opt.substring(4).split(',', '，').forEach { p ->
                            val clean = p.trim()
                            if (clean.isNotEmpty()) getFromParams.add(clean)
                        }
                    }
                    opt.startsWith("split=", ignoreCase = true) -> {
                        splitDelimiter = opt.substring(6)
                    }
                }
            }

            if (lhs.isEmpty() && explicitCategories.isNotEmpty()) {
                inheritedCategories = explicitCategories.toSet()
            } else if (explicitCategories.isNotEmpty() && inheritedCategories.isEmpty() && lhs.endsWith("信息")) {
                inheritedCategories = explicitCategories.toSet()
            }
            val effectiveCategories = if (explicitCategories.isNotEmpty()) {
                explicitCategories.toSet()
            } else {
                inheritedCategories
            }

            val (targetTemplate, targetParam) = when {
                lhs.isEmpty() -> null to null
                lhs.contains('|') -> {
                    val idx = lhs.indexOf('|')
                    lhs.substring(0, idx).trim().ifEmpty { null } to
                        lhs.substring(idx + 1).trim().ifEmpty { null }
                }
                lhs.endsWith("信息") || lhs.endsWith("框架") || lhs.endsWith("单届") -> {
                    lhs to null
                }
                else -> null to lhs
            }

            rules.add(
                ThbSuggestRule(
                    targetTemplate = targetTemplate,
                    targetParam = targetParam,
                    listName = listName,
                    categories = effectiveCategories,
                    separator = separator,
                    numberPlaceholder = numberPlaceholder,
                    numberStart = numberStart,
                    isFullMatch = isFullMatch,
                    isAjax = isAjax,
                    isRaw = isRaw,
                    limit = limit,
                    getFromParams = getFromParams,
                    splitDelimiter = splitDelimiter
                )
            )
        }
        return ThbSuggestIndex(rules = rules, fetchedAtMs = fetchedAtMs)
    }

    /**
     * Parses a `MediaWiki:Suggest-list-<name>` page into [ThbSuggestListEntry] items.
     * Supports `*Display`, `:*Alias`, `:+RequiredParam`, `:-ForbiddenParam`, and `#InsertValue`.
     */
    fun parseSuggestList(wikitext: String): List<ThbSuggestListEntry> {
        if (wikitext.isBlank()) return emptyList()
        val cleaned = CATEGORY_LINK_REGEX.replace(
            PRE_NOWIKI_TAG_REGEX.replace(wikitext.replace("\r\n", "\n"), ""),
            ""
        )
        val entries = ArrayList<ThbSuggestListEntry>(64)

        var currentDisplay: String? = null
        var currentInsert: String? = null
        val currentAliases = ArrayList<String>()
        val currentRequired = LinkedHashSet<String>()
        val currentForbidden = LinkedHashSet<String>()

        fun flush() {
            val disp = currentDisplay ?: return
            val ins = (currentInsert ?: disp).replace("\\n", "\n")
            entries.add(
                ThbSuggestListEntry(
                    display = disp,
                    insertValue = ins,
                    aliases = currentAliases.toList(),
                    requiredExistingParams = currentRequired.toSet(),
                    forbiddenExistingParams = currentForbidden.toSet()
                )
            )
            currentDisplay = null
            currentInsert = null
            currentAliases.clear()
            currentRequired.clear()
            currentForbidden.clear()
        }

        for (rawLine in cleaned.split('\n')) {
            val line = rawLine.trimEnd('\r')
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            when {
                line.startsWith("*") -> {
                    flush()
                    currentDisplay = line.substring(1).trim()
                }
                line.startsWith(":*") -> {
                    val alias = line.substring(2).trim()
                    if (alias.isNotEmpty()) currentAliases.add(alias)
                }
                line.startsWith(":+") -> {
                    val req = line.substring(2).trim()
                    if (req.isNotEmpty()) currentRequired.add(req)
                }
                line.startsWith(":-") -> {
                    val forb = line.substring(2).trim()
                    if (forb.isNotEmpty()) currentForbidden.add(forb)
                }
                line.startsWith("#") -> {
                    val v = line.substring(1)
                    if (currentInsert == null) {
                        currentInsert = v
                    } else {
                        val extraAlias = v.trim()
                        if (extraAlias.isNotEmpty()) currentAliases.add(extraAlias)
                    }
                }
            }
        }
        flush()
        return entries
    }

    /**
     * Resolves the best-matching parameter-value [ThbSuggestRule] for `(templateName, paramName, activeCategories)`.
     */
    fun resolveValueSuggestRule(
        index: ThbSuggestIndex,
        templateName: String,
        paramName: String,
        activeCategories: Set<String>
    ): ThbSuggestRule? {
        val cleanTpl = templateName.trim()
        val cleanParam = paramName.trim()
        if (cleanParam.isEmpty() || index.rules.isEmpty()) return null
        val digitMatch = TRAILING_DIGITS_REGEX.matchEntire(cleanParam)
        val baseWithoutDigits = digitMatch?.groupValues?.get(1)?.trim()

        var best: ThbSuggestRule? = null
        var bestScore = -1
        for (rule in index.rules) {
            if (!rule.isParamValueRule) continue
            val ruleParam = rule.targetParam ?: continue
            val paramExact = ruleParam == cleanParam
            val paramNumbered = !paramExact && baseWithoutDigits != null && ruleParam == baseWithoutDigits
            if (!paramExact && !paramNumbered) continue

            if (!rule.targetTemplate.isNullOrBlank() && rule.targetTemplate != cleanTpl) continue

            val tplExact = !rule.targetTemplate.isNullOrBlank() && rule.targetTemplate == cleanTpl
            val catMatch = activeCategories.isNotEmpty() && rule.categories.any { it in activeCategories }
            val score = (if (tplExact) 200 else 0) +
                (if (catMatch) 100 else 0) +
                (if (paramExact) 20 else 10) +
                (if (!rule.isAjax) 5 else 0)
            if (score > bestScore) {
                bestScore = score
                best = rule
            }
        }
        return best
    }

    /**
     * Resolves the template parameter-list suggestion rule (e.g. `*同人专辑信息 [同人专辑信息建议]`).
     */
    fun resolveTemplateParamSuggestRule(
        index: ThbSuggestIndex,
        templateName: String,
        activeCategories: Set<String>
    ): ThbSuggestRule? {
        val cleanTpl = templateName.trim()
        if (cleanTpl.isEmpty()) return null
        return index.rules
            .filter { it.isTemplateParamListRule && it.targetTemplate == cleanTpl }
            .maxByOrNull { rule ->
                if (activeCategories.isNotEmpty() && rule.categories.any { it in activeCategories }) 10 else 0
            }
    }

    /**
     * Returns all initial/snippet suggestion rules matching [activeCategories], or all initial snippet rules
     * when [activeCategories] is empty.
     */
    fun resolveInitialSnippetRules(
        index: ThbSuggestIndex,
        activeCategories: Set<String>
    ): List<ThbSuggestRule> {
        val allInitial = index.rules.filter { it.isInitialSnippetRule }
        if (activeCategories.isEmpty()) return allInitial
        val matched = allInitial.filter { rule -> rule.categories.any { it in activeCategories } }
        return if (matched.isNotEmpty()) matched else allInitial
    }

    /**
     * Filters and formats [entries] against the user's current parameter value token, honoring:
     * - `sep=` multi-value splitting (replaces the active segment containing [cursorOffset],
     *   or the trailing segment when [cursorOffset] is `null`)
     * - `number=@` numeric placeholder expansion (e.g. typing `21` expands `第@回 博麗神社例大祭` -> `{{例大祭|3|21}}`)
     * - `:+` / `:-` conditional visibility against [existingParams]
     */
    fun filterAndEvaluateSuggestEntries(
        rule: ThbSuggestRule,
        entries: List<ThbSuggestListEntry>,
        rawValueText: String,
        valueStart: Int,
        valueEnd: Int,
        existingParams: Set<String> = emptySet(),
        maxResults: Int = 16,
        cursorOffset: Int? = null
    ): List<ThbResolvedSuggestion> {
        val effectiveLimit = (rule.limit ?: maxResults).coerceAtMost(maxResults)

        // Compute active segment range when sep= is specified (e.g., sep=，)
        val sep = rule.separator?.takeIf { it.isNotEmpty() }
        val (activeQuery, replaceStart, replaceEnd) = if (sep != null) {
            val segStartInValue: Int
            val segEndInValue: Int
            if (cursorOffset != null) {
                val cursorInValue = (cursorOffset - valueStart).coerceIn(0, rawValueText.length)
                val lastSepBefore = if (cursorInValue >= sep.length) {
                    rawValueText.lastIndexOf(sep, startIndex = cursorInValue - sep.length)
                } else {
                    -1
                }
                segStartInValue = if (lastSepBefore >= 0) lastSepBefore + sep.length else 0
                val nextSepAfter = rawValueText.indexOf(sep, startIndex = segStartInValue)
                segEndInValue = if (nextSepAfter >= 0) nextSepAfter else rawValueText.length
            } else {
                val lastSepIdx = rawValueText.lastIndexOf(sep)
                segStartInValue = if (lastSepIdx >= 0) lastSepIdx + sep.length else 0
                segEndInValue = rawValueText.length
            }
            val segRaw = rawValueText.substring(segStartInValue, segEndInValue)
            val leadingSpaces = countLeadingHorizontalSpaces(segRaw)
            val trailingSpaces = countTrailingHorizontalSpaces(segRaw, leadingSpaces)
            val rStart = (valueStart + segStartInValue + leadingSpaces).coerceAtMost(valueEnd)
            val rEnd = (valueStart + segEndInValue - trailingSpaces).coerceIn(rStart, valueEnd)
            val query = segRaw.substring(leadingSpaces, segRaw.length - trailingSpaces).trim()
            Triple(query, rStart, rEnd)
        } else {
            val leadingSpaces = countLeadingHorizontalSpaces(rawValueText)
            val trailingSpaces = countTrailingHorizontalSpaces(rawValueText, leadingSpaces)
            val rStart = (valueStart + leadingSpaces).coerceAtMost(valueEnd)
            val rEnd = (valueStart + rawValueText.length - trailingSpaces).coerceIn(rStart, valueEnd)
            val query = rawValueText.substring(leadingSpaces, rawValueText.length - trailingSpaces).trim()
            Triple(query, rStart, rEnd)
        }

        val placeholder = rule.numberPlaceholder?.takeIf { it.isNotEmpty() }
        val extractedDigits = if (placeholder != null) {
            Regex("\\d+(?:\\.\\d+)?").find(activeQuery)?.value
        } else {
            null
        }
        val queryWithoutDigits = if (extractedDigits != null) {
            activeQuery.replace(extractedDigits, "").trim()
        } else {
            activeQuery
        }

        val out = ArrayList<ThbResolvedSuggestion>(effectiveLimit)
        val seenInserts = HashSet<String>()

        for (entry in entries) {
            if (entry.requiredExistingParams.any { it !in existingParams }) continue
            if (entry.forbiddenExistingParams.any { it in existingParams }) continue

            val hasPlaceholder = placeholder != null &&
                (entry.display.contains(placeholder) || entry.insertValue.contains(placeholder))

            val resolvedDisplay: String
            val resolvedInsert: String
            val matched: Boolean

            if (hasPlaceholder && placeholder != null) {
                val numberToUse = extractedDigits
                    ?: if (activeQuery.isEmpty()) rule.numberStart.toString() else null
                if (numberToUse == null) {
                    // User typed non-numeric text (e.g. "例大祭" or "CM") — match against display/aliases
                    matched = matchesQuery(entry, activeQuery, placeholder)
                    resolvedDisplay = entry.display.replace(placeholder, rule.numberStart.toString())
                    resolvedInsert = entry.insertValue.replace(placeholder, rule.numberStart.toString())
                } else {
                    matched = queryWithoutDigits.isEmpty() || matchesQuery(entry, queryWithoutDigits, placeholder)
                    resolvedDisplay = entry.display.replace(placeholder, numberToUse)
                    resolvedInsert = entry.insertValue.replace(placeholder, numberToUse)
                }
            } else {
                matched = activeQuery.isEmpty() || matchesQuery(entry, activeQuery, placeholder = null)
                resolvedDisplay = entry.display
                resolvedInsert = entry.insertValue
            }

            if (!matched) continue
            if (!seenInserts.add(resolvedInsert)) continue
            out.add(
                ThbResolvedSuggestion(
                    displayLabel = resolvedDisplay,
                    insertText = resolvedInsert,
                    detail = if (resolvedDisplay != resolvedInsert) resolvedInsert else "",
                    replaceStart = replaceStart,
                    replaceEnd = replaceEnd,
                    sourceListName = rule.listName
                )
            )
            if (out.size >= effectiveLimit) break
        }
        return out
    }

    /**
     * Dynamically extracts candidate values from existing parameters in [wikitext] for `get=参数1,参数2`
     * rules (such as `*替换 [替换建议|get=编曲,再编曲,演唱,...]` and `*原名称 [原名称建议|get=名称]`).
     */
    fun extractValuesForGetRule(
        wikitext: String,
        rule: ThbSuggestRule,
        valueStart: Int,
        valueEnd: Int,
        maxResults: Int = 16
    ): List<ThbResolvedSuggestion> {
        if (rule.getFromParams.isEmpty() || wikitext.isBlank()) return emptyList()
        val found = LinkedHashSet<String>()
        val paramPattern = rule.getFromParams.joinToString("|") { Regex.escape(it) }
        val regex = Regex("\\|\\s*(?:$paramPattern)\\s*=\\s*([^|\\n{}]+)")
        for (m in regex.findAll(wikitext)) {
            val rawVal = m.groupValues[1].trim()
            if (rawVal.isEmpty()) continue
            rawVal.split('，', ',').forEach { token ->
                val clean = token.trim()
                if (clean.isNotEmpty() && clean.length <= 48) {
                    found.add(clean)
                }
            }
            if (found.size >= maxResults) break
        }
        return found.take(maxResults).map { v ->
            val insertion = if (rule.targetParam == "替换") "$v = " else v
            ThbResolvedSuggestion(
                displayLabel = v,
                insertText = insertion,
                replaceStart = valueStart,
                replaceEnd = valueEnd,
                sourceListName = rule.listName
            )
        }
    }

    /**
     * Infers THBWiki Form Edit categories directly from the current document's templates,
     * magic words, categories, and page title namespace.
     */
    fun inferPageFormCategories(wikitext: String, pageTitle: String = ""): Set<String> {
        val cats = LinkedHashSet<String>()
        val trimmedTitle = pageTitle.trim()
        if (trimmedTitle.startsWith("歌词:") || trimmedTitle.startsWith("歌詞:") ||
            wikitext.contains("__LYRICS__")
        ) {
            cats.add("曲目歌词")
            cats.add("歌词")
        }

        // Scan explicit [[分类:...]] tags
        for (m in CATEGORY_LINK_REGEX.findAll(wikitext)) {
            val c = m.groupValues[1].trim()
            if (c.isNotEmpty()) cats.add(c)
        }

        // Scan template invocations for authoritative THBWiki header/infobox templates
        for (m in TEMPLATE_HEADER_REGEX.findAll(wikitext)) {
            val name = m.groupValues[1].trim()
            when {
                name == "社团头部" || name == "同人社团信息" || name == "社团参展列表" -> {
                    cats.add("同人社团")
                }
                name == "同人专辑头部" || name == "同人专辑信息" || name == "专辑人员列表" ||
                    name == "专辑曲目列表" || name == "同人曲目信息" -> {
                    cats.add("同人专辑")
                    if (name == "同人曲目信息") cats.add("同人曲目")
                }
                name == "同人志头部" || name == "同人志信息" -> {
                    cats.add("同人志")
                }
                name == "同人软件信息" || name == "同人游戏头部" -> {
                    cats.add("同人软件")
                    cats.add("同人游戏")
                }
                name == "同人视频头部" || name == "同人视频信息" -> {
                    cats.add("同人视频")
                }
                name == "周边头部" || name == "周边信息" -> {
                    cats.add("周边")
                }
                name == "模型周边头部" || name == "模型周边信息" -> {
                    cats.add("模型周边")
                }
                name == "活动信息" || name == "展会信息框架" || name == "展会单届" -> {
                    cats.add("同人活动")
                    cats.add("同人展会")
                    cats.add("活动")
                }
                name == "摊位信息" || name == "摊位列表" -> {
                    cats.add("活动摊位列表")
                }
                name == "人物信息" -> {
                    cats.add("现实人物")
                }
                name == "歌词信息" -> {
                    cats.add("曲目歌词")
                    cats.add("歌词")
                }
            }
        }
        return cats
    }

    private fun matchesQuery(
        entry: ThbSuggestListEntry,
        query: String,
        placeholder: String?
    ): Boolean {
        val q = query.lowercase()
        val disp = (if (placeholder != null) entry.display.replace(placeholder, "") else entry.display).lowercase()
        if (disp.contains(q)) return true
        val ins = (if (placeholder != null) entry.insertValue.replace(placeholder, "") else entry.insertValue).lowercase()
        if (ins.contains(q)) return true
        for (alias in entry.aliases) {
            val a = (if (placeholder != null) alias.replace(placeholder, "") else alias).lowercase()
            if (a.contains(q)) return true
        }
        return false
    }

    private fun splitUnescapedPipes(text: String): List<String> {
        val out = ArrayList<String>(4)
        val sb = StringBuilder()
        var bracketDepth = 0
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (ch == '[' && i + 1 < text.length && text[i + 1] == '[') {
                bracketDepth++
                sb.append("[[")
                i += 2
                continue
            }
            if (ch == ']' && i + 1 < text.length && text[i + 1] == ']' && bracketDepth > 0) {
                bracketDepth--
                sb.append("]]")
                i += 2
                continue
            }
            if (ch == '|' && bracketDepth == 0) {
                out.add(sb.toString())
                sb.setLength(0)
            } else {
                sb.append(ch)
            }
            i++
        }
        out.add(sb.toString())
        return out
    }

    internal fun cleanHintMarkup(raw: String): String {
        var s = BR_TAG_REGEX.replace(raw, "\n")
        s = PRE_NOWIKI_TAG_REGEX.replace(s, "")
        s = s.replace("&#124;", "|")
            .replace("&#91;", "[")
            .replace("&#93;", "]")
            .replace("&#58;", ":")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
        return s.lines().joinToString("\n") { it.trim() }.trim()
    }

    private fun countLeadingHorizontalSpaces(text: CharSequence): Int {
        var count = 0
        while (count < text.length && (text[count] == ' ' || text[count] == '\t')) {
            count++
        }
        return count
    }

    private fun countTrailingHorizontalSpaces(text: CharSequence, startBound: Int): Int {
        var count = 0
        var idx = text.length - 1
        while (idx >= startBound && (text[idx] == ' ' || text[idx] == '\t')) {
            count++
            idx--
        }
        return count
    }
}
