package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.network.MediaWikiApiException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Pure Kotlin, Android-free parsers and helpers for Wave 3 [EditorWorkflowRepository] features:
 * - Page protection & watched state (`prop=info&inprop=protection|watched`)
 * - User recent edit summaries (`list=usercontribs`)
 * - `MediaWiki:Edittools` `<charinsert>` symbol extraction + built-in fallback
 * - `action=expandtemplates` & `action=smwbrowse` response parsers
 * - `action=spamblacklist`, `action=titleblacklist`, and `action=upload` parsers
 * - Pure helpers `extractAddedExternalUrls` and `extractTemplateCallAtCursor`
 */
object EditorWorkflowParsers {

    private val SECTION_COMMENT_PREFIX_REGEX = Regex("""^\s*/\*[^*]*\*/\s*""")
    private val CHARINSERT_BLOCK_REGEX = Regex(
        """<charinsert\b[^>]*>([\s\S]*?)</charinsert>""",
        setOf(RegexOption.IGNORE_CASE)
    )
    private val HTML_TAG_REGEX = Regex("<[^>]+>")
    private val EXTERNAL_URL_REGEX = Regex("""https?://[^\s\[\]<>"{}|\\^`\u3000-\u303F\uFF00-\uFFEF]+""")
    private val SMW_WIKIPAGE_REGEX = Regex("""#\d+#""")
    private val SMW_CURRENCY_REGEX = Regex("""^([A-Z]{3})\s+0*(\d+(?:\.\d+)?)$""")
    private val SMW_SORTKEY_REGEX = Regex("""^[A-Z]\s+\d+\s+0{4,}""")

    private val ADMIN_GROUPS = setOf("sysop", "administrator", "bureaucrat", "interface-admin")
    private val AUTOCONFIRMED_GROUPS = setOf("autoconfirmed", "confirmed") + ADMIN_GROUPS
    private val TEMPLATE_EDITOR_GROUPS = setOf("templateeditor", "extendedconfirmed") + ADMIN_GROUPS

    val DEFAULT_EDIT_TOOLS_GROUPS: List<EditToolGroup> = listOf(
        EditToolGroup(
            title = "标点与引号",
            tokens = listOf(
                EditToolToken("「」", "「", "」"),
                EditToolToken("『』", "『", "』"),
                EditToolToken("《》", "《", "》"),
                EditToolToken("【】", "【", "】"),
                EditToolToken("（）", "（", "）"),
                EditToolToken("—", "—"),
                EditToolToken("……", "……"),
                EditToolToken("·", "·"),
                EditToolToken("•", "•"),
                EditToolToken("～", "～"),
                EditToolToken("、", "、"),
                EditToolToken("；", "；")
            )
        ),
        EditToolGroup(
            title = "数学与箭头",
            tokens = listOf(
                EditToolToken("≈", "≈"),
                EditToolToken("≠", "≠"),
                EditToolToken("≤", "≤"),
                EditToolToken("≥", "≥"),
                EditToolToken("±", "±"),
                EditToolToken("×", "×"),
                EditToolToken("÷", "÷"),
                EditToolToken("∞", "∞"),
                EditToolToken("←", "←"),
                EditToolToken("→", "→"),
                EditToolToken("↑", "↑"),
                EditToolToken("↓", "↓"),
                EditToolToken("↔", "↔"),
                EditToolToken("⇒", "⇒"),
                EditToolToken("★", "★"),
                EditToolToken("☆", "☆"),
                EditToolToken("♪", "♪"),
                EditToolToken("♫", "♫")
            )
        ),
        EditToolGroup(
            title = "日文与东方常用",
            tokens = listOf(
                EditToolToken("の", "の"),
                EditToolToken("・", "・"),
                EditToolToken("々", "々"),
                EditToolToken("〆", "〆"),
                EditToolToken("〇", "〇"),
                EditToolToken("〜", "〜"),
                EditToolToken("東方", "東方"),
                EditToolToken("幻想郷", "幻想郷"),
                EditToolToken("博麗", "博麗"),
                EditToolToken("霧雨", "霧雨")
            )
        ),
        EditToolGroup(
            title = "维基语法",
            tokens = listOf(
                EditToolToken("[[ ]]", "[[", "]]"),
                EditToolToken("{{ }}", "{{", "}}"),
                EditToolToken("黑幕", "{{黑幕|", "}}"),
                EditToolToken("Ruby", "{{Ruby|", "|}}"),
                EditToolToken("H:title", "{{H:title|", "|}}"),
                EditToolToken("<nowiki>", "<nowiki>", "</nowiki>"),
                EditToolToken("<ref>", "<ref>", "</ref>"),
                EditToolToken("<references />", "<references />"),
                EditToolToken("#REDIRECT", "#REDIRECT [[", "]]"),
                EditToolToken("~~~~", "~~~~")
            )
        )
    )

    val DEFAULT_EDIT_TOOLS_SNAPSHOT = CachedEditToolsSnapshot(
        groups = DEFAULT_EDIT_TOOLS_GROUPS,
        fetchedAtMs = 0L,
        isFallback = true
    )

    /**
     * Parses `action=query&prop=info&inprop=protection|watched&formatversion=2` and evaluates
     * effective edit permission against [userGroups].
     */
    fun parsePagePermissionState(
        root: JsonObject,
        requestedTitle: String,
        userGroups: Collection<String>,
        isUserBlocked: Boolean = false,
        isNewPage: Boolean = false
    ): EditorPagePermissionState {
        val pages = (root["query"] as? JsonObject)?.get("pages") as? JsonArray
        val pageObj = pages?.firstOrNull() as? JsonObject
            ?: return EditorPagePermissionState(
                title = requestedTitle.trim(),
                isWatched = false,
                canCurrentUserEdit = !isUserBlocked,
                badgeLabel = if (isUserBlocked) "账号已封禁" else null,
                statusHint = if (isUserBlocked) "当前账号处于封禁状态，无法提交编辑" else null
            )

        val resolvedTitle = (pageObj["title"] as? JsonPrimitive)?.contentOrNull?.trim()
            ?.takeIf { it.isNotEmpty() } ?: requestedTitle.trim()
        val isMissing = pageObj.isTruthyFlag("missing")
        val isWatched = pageObj.isTruthyFlag("watched")
        val effectiveNewPage = isNewPage || isMissing

        val protections = (pageObj["protection"] as? JsonArray)?.mapNotNull { elem ->
            val obj = elem as? JsonObject ?: return@mapNotNull null
            val type = (obj["type"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val level = (obj["level"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (type.isBlank() || level.isBlank()) return@mapNotNull null
            EditorProtectionRule(
                type = type,
                level = level,
                expiry = (obj["expiry"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty(),
                isCascading = obj.isTruthyFlag("cascade")
            )
        }.orEmpty()

        val targetAction = if (effectiveNewPage) "create" else "edit"
        val activeRules = protections.filter { it.type.equals(targetAction, ignoreCase = true) }
        val strictestRule = activeRules.maxByOrNull { protectionSeverityRank(it.level) }
        val isCascading = activeRules.any { it.isCascading }

        val normalizedGroups = userGroups.map { it.trim().lowercase() }.toSet()
        val level = strictestRule?.level?.lowercase()
        val canEdit = when {
            isUserBlocked -> false
            level.isNullOrBlank() -> true
            level == "sysop" || level == "editprotected" || level == "interface-admin" ->
                normalizedGroups.any { it in ADMIN_GROUPS || it == level }
            level == "templateeditor" || level == "extendedconfirmed" ->
                normalizedGroups.any { it in TEMPLATE_EDITOR_GROUPS || it == level }
            level == "autoconfirmed" || level == "editsemiprotected" ->
                normalizedGroups.any { it in AUTOCONFIRMED_GROUPS || it == level }
            else -> normalizedGroups.contains(level) || normalizedGroups.any { it in ADMIN_GROUPS }
        }

        val levelLabel = when (level) {
            null -> null
            "sysop", "editprotected" -> if (isCascading) "连锁全保护" else "全保护"
            "interface-admin" -> "界面保护"
            "templateeditor" -> "模板保护"
            "extendedconfirmed" -> "扩展确认保护"
            "autoconfirmed", "editsemiprotected" -> "半保护"
            else -> "受保护（$level）"
        }

        val badgeLabel = when {
            isUserBlocked -> "账号已封禁"
            levelLabel != null -> levelLabel
            else -> null
        }

        val statusHint = when {
            isUserBlocked -> "当前账号处于封禁状态，暂无法提交编辑。"
            levelLabel == null -> null
            canEdit -> "此页面处于$levelLabel，当前账号具备编辑权限。"
            level == "autoconfirmed" || level == "editsemiprotected" ->
                "此页面处于$levelLabel（需自动确认用户），当前账号可能无法直接提交。"
            else ->
                "此页面处于$levelLabel（需更高站务权限），当前账号暂不可直接保存。"
        }

        return EditorPagePermissionState(
            title = resolvedTitle,
            isWatched = isWatched,
            protections = protections,
            effectiveEditLevel = level,
            isCascadingProtection = isCascading,
            canCurrentUserEdit = canEdit,
            badgeLabel = badgeLabel,
            statusHint = statusHint
        )
    }

    private fun protectionSeverityRank(level: String): Int = when (level.trim().lowercase()) {
        "interface-admin" -> 50
        "sysop", "editprotected" -> 40
        "templateeditor" -> 30
        "extendedconfirmed" -> 20
        "autoconfirmed", "editsemiprotected" -> 10
        else -> 5
    }

    /**
     * Parses `action=query&list=usercontribs&ucprop=comment&formatversion=2` and deduplicates
     * recent/frequent manual edit summaries (stripping automatic `/* Section */` markers).
     */
    fun parseUserRecentEditSummaries(
        root: JsonObject,
        maxItems: Int = 8
    ): List<String> {
        val contribs = (root["query"] as? JsonObject)?.get("usercontribs") as? JsonArray
            ?: return emptyList()

        data class SummaryStat(var count: Int, val firstSeenOrder: Int)

        val stats = LinkedHashMap<String, SummaryStat>()
        var order = 0
        for (elem in contribs) {
            val obj = elem as? JsonObject ?: continue
            val raw = (obj["comment"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val cleaned = SECTION_COMMENT_PREFIX_REGEX.replace(raw, "").trim()
            if (cleaned.length < 2 || cleaned.length > 80) continue
            if (cleaned.startsWith("通过 THBWiki Android 客户端编辑")) continue
            if (cleaned.startsWith("回退") && cleaned.contains("的编辑")) continue
            val existing = stats[cleaned]
            if (existing != null) {
                existing.count += 1
            } else {
                stats[cleaned] = SummaryStat(count = 1, firstSeenOrder = order++)
            }
        }
        return stats.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, SummaryStat>> { it.value.count }
                    .thenBy { it.value.firstSeenOrder }
            )
            .take(maxItems.coerceAtLeast(1))
            .map { it.key }
    }

    /**
     * Parses raw Wikitext from `MediaWiki:Edittools` into categorized MD3E [EditToolGroup]s.
     * Supports standard MediaWiki `<charinsert>...</charinsert>` blocks with `+` cursor markers
     * and gracefully falls back to [DEFAULT_EDIT_TOOLS_GROUPS] when empty or unparseable.
     */
    fun parseMediaWikiEditTools(
        rawWikitext: String,
        fetchedAtMs: Long = 0L
    ): CachedEditToolsSnapshot {
        if (rawWikitext.isBlank()) {
            return DEFAULT_EDIT_TOOLS_SNAPSHOT.copy(fetchedAtMs = fetchedAtMs)
        }
        val groups = ArrayList<EditToolGroup>()
        val matches = CHARINSERT_BLOCK_REGEX.findAll(rawWikitext).toList()
        if (matches.isEmpty()) {
            return DEFAULT_EDIT_TOOLS_SNAPSHOT.copy(fetchedAtMs = fetchedAtMs)
        }

        var prevEnd = 0
        matches.forEachIndexed { idx, match ->
            val beforeSnippet = rawWikitext.substring(prevEnd, match.range.first)
            val inferredTitle = inferEditToolGroupTitle(beforeSnippet, fallbackIndex = idx + 1)
            prevEnd = match.range.last + 1

            val body = match.groupValues[1]
                .replace("<nowiki>", "", ignoreCase = true)
                .replace("</nowiki>", "", ignoreCase = true)
            val tokens = parseCharInsertTokens(body)
            if (tokens.isNotEmpty()) {
                groups.add(EditToolGroup(title = inferredTitle, tokens = tokens))
            }
        }

        if (groups.isEmpty()) {
            return DEFAULT_EDIT_TOOLS_SNAPSHOT.copy(fetchedAtMs = fetchedAtMs)
        }
        return CachedEditToolsSnapshot(
            groups = groups,
            fetchedAtMs = fetchedAtMs,
            isFallback = false
        )
    }

    private fun inferEditToolGroupTitle(beforeSnippet: String, fallbackIndex: Int): String {
        val lastLine = beforeSnippet
            .replace("\r\n", "\n")
            .lineSequence()
            .map { line ->
                HTML_TAG_REGEX.replace(line, "")
                    .replace("'''", "")
                    .replace("''", "")
                    .trim()
                    .trimEnd(':', '：', '|', '-')
                    .trim()
            }
            .lastOrNull { it.isNotEmpty() && it.length <= 24 }
        return lastLine ?: "站点符号 #$fallbackIndex"
    }

    private fun parseCharInsertTokens(body: String): List<EditToolToken> {
        val seen = LinkedHashSet<String>()
        val out = ArrayList<EditToolToken>()
        val rawTokens = body.trim().split(Regex("""[\s\u3000]+"""))
        for (raw in rawTokens) {
            val token = raw.trim()
            if (token.isEmpty()) continue
            val plusIdx = token.indexOf('+')
            val parsed = if (plusIdx > 0 && plusIdx < token.length - 1) {
                val prefix = token.substring(0, plusIdx)
                val suffix = token.substring(plusIdx + 1)
                val label = (prefix + suffix).take(16)
                EditToolToken(label = label, prefix = prefix, suffix = suffix)
            } else {
                val clean = token.replace("+", "")
                if (clean.isEmpty()) continue
                EditToolToken(label = clean.take(16), prefix = clean, suffix = "")
            }
            val key = "${parsed.prefix}\u0000${parsed.suffix}"
            if (seen.add(key)) {
                out.add(parsed)
            }
        }
        return out
    }

    /**
     * Parses `POST action=expandtemplates&prop=wikitext&formatversion=2`.
     */
    fun parseExpandTemplatesResponse(root: JsonObject): ExpandTemplatesResult {
        val obj = root["expandtemplates"] as? JsonObject
            ?: return ExpandTemplatesResult(expandedWikitext = "")
        val text = (obj["wikitext"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["*"] as? JsonPrimitive)?.contentOrNull
            ?: ""
        val volatile = obj.isTruthyFlag("volatile")
        return ExpandTemplatesResult(
            expandedWikitext = text,
            isVolatile = volatile
        )
    }

    /**
     * Parses `action=smwbrowse&browse=subject` (and legacy `action=browsebysubject`) semantic data.
     */
    fun parseSmwBrowseSubjectResponse(root: JsonObject): List<SmwDebugPropertyEntry> {
        val dataArr = (root["query"] as? JsonObject)?.get("data") as? JsonArray
            ?: return emptyList()
        val out = ArrayList<SmwDebugPropertyEntry>(dataArr.size)
        for (elem in dataArr) {
            val obj = elem as? JsonObject ?: continue
            val rawProp = (obj["property"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (rawProp.isEmpty()) continue
            val displayProp = when {
                rawProp == "_INST" -> "分类（_INST）"
                rawProp.startsWith("_") -> continue
                else -> rawProp.replace('_', ' ')
            }
            val itemsArr = obj["dataitem"] as? JsonArray ?: continue
            val values = itemsArr.mapNotNull { di ->
                val itemObj = di as? JsonObject ?: return@mapNotNull null
                val type = (itemObj["type"] as? JsonPrimitive)?.intOrNull
                val raw = (itemObj["item"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
                cleanSmwDataItem(raw, type).takeIf { it.isNotEmpty() }
            }.distinct()
            if (values.isNotEmpty()) {
                out.add(SmwDebugPropertyEntry(name = displayProp, values = values))
            }
        }
        return out
    }

    /**
     * Parses `action=smwbrowse&browse=property` or `browse=category` listing responses.
     */
    fun parseSmwBrowseCatalogResponse(root: JsonObject): List<SmwDebugPropertyEntry> {
        val queryElem = root["query"] ?: return emptyList()
        return when (queryElem) {
            is JsonObject -> {
                // Support fallback shape `query.allcategories`
                val allCats = queryElem["allcategories"] as? JsonArray
                if (allCats != null) {
                    allCats.mapNotNull { elem ->
                        val obj = elem as? JsonObject ?: return@mapNotNull null
                        val name = ((obj["category"] as? JsonPrimitive)?.contentOrNull
                            ?: (obj["*"] as? JsonPrimitive)?.contentOrNull)?.trim().orEmpty()
                        if (name.isEmpty()) null
                        else SmwDebugPropertyEntry(
                            name = name,
                            usageCount = (obj["size"] as? JsonPrimitive)?.intOrNull
                        )
                    }
                } else {
                    queryElem.entries.mapNotNull { (k, v) ->
                        val vObj = v as? JsonObject
                        val label = (vObj?.get("label") as? JsonPrimitive)?.contentOrNull
                            ?.trim()?.takeIf { it.isNotEmpty() }
                            ?: k.replace('_', ' ').trim()
                        if (label.isEmpty() || label.startsWith("_")) return@mapNotNull null
                        val count = (vObj?.get("usageCount") as? JsonPrimitive)?.intOrNull
                            ?: (vObj?.get("count") as? JsonPrimitive)?.intOrNull
                        SmwDebugPropertyEntry(name = label, usageCount = count)
                    }
                }
            }
            is JsonArray -> {
                queryElem.mapNotNull { elem ->
                    when (elem) {
                        is JsonPrimitive -> elem.contentOrNull?.trim()
                            ?.takeIf { it.isNotEmpty() && !it.startsWith("_") }
                            ?.let { SmwDebugPropertyEntry(name = it.replace('_', ' ')) }
                        is JsonObject -> {
                            val label = ((elem["label"] as? JsonPrimitive)?.contentOrNull
                                ?: (elem["title"] as? JsonPrimitive)?.contentOrNull)?.trim().orEmpty()
                            if (label.isEmpty() || label.startsWith("_")) null
                            else SmwDebugPropertyEntry(
                                name = label.replace('_', ' '),
                                usageCount = (elem["usageCount"] as? JsonPrimitive)?.intOrNull
                                    ?: (elem["count"] as? JsonPrimitive)?.intOrNull
                            )
                        }
                        else -> null
                    }
                }
            }
            else -> emptyList()
        }
    }

    private fun cleanSmwDataItem(raw: String, type: Int?): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || SMW_SORTKEY_REGEX.containsMatchIn(trimmed)) return ""
        if (type == 9 || (type == null && SMW_WIKIPAGE_REGEX.containsMatchIn(trimmed))) {
            return trimmed.substringBefore('#').replace('_', ' ').trim()
        }
        if (type == 6 || (type == null && (trimmed.startsWith("1/") || trimmed.startsWith("2/")) && trimmed.count { it == '/' } >= 2)) {
            val parts = trimmed.split("/")
            if (parts.size >= 2 && (parts[0] == "1" || parts[0] == "2")) {
                val y = parts[1].takeIf { it.isNotBlank() }
                val m = parts.getOrNull(2)?.takeIf { it.isNotBlank() && it != "0" }?.padStart(2, '0')
                val d = parts.getOrNull(3)?.takeIf { it.isNotBlank() && it != "0" }?.padStart(2, '0')
                if (y != null) return listOfNotNull(y, m, d).joinToString("-")
            }
        }
        val curr = SMW_CURRENCY_REGEX.find(trimmed)
        if (curr != null) {
            val unit = curr.groupValues[1]
            val num = curr.groupValues[2].removeSuffix(".00").removeSuffix(".0")
            return when (unit) {
                "CNY" -> "¥$num"
                "JPY" -> "$num 円"
                "USD" -> "$$num"
                else -> "$num $unit"
            }
        }
        return trimmed
    }

    /**
     * Extracts external `http://` / `https://` URLs newly introduced in [currentWikitext]
     * compared against [originalWikitext], deduplicated and capped at [maxUrls].
     */
    fun extractAddedExternalUrls(
        originalWikitext: String,
        currentWikitext: String,
        maxUrls: Int = 25
    ): List<String> {
        val existing = EXTERNAL_URL_REGEX.findAll(originalWikitext)
            .map { trimTrailingUrlPunctuation(it.value) }
            .filter { it.isNotEmpty() }
            .toSet()
        val added = LinkedHashSet<String>()
        for (match in EXTERNAL_URL_REGEX.findAll(currentWikitext)) {
            val url = trimTrailingUrlPunctuation(match.value)
            if (url.isNotEmpty() && url !in existing) {
                added.add(url)
                if (added.size >= maxUrls) break
            }
        }
        return added.toList()
    }

    private fun trimTrailingUrlPunctuation(raw: String): String =
        raw.trimEnd('.', ',', ';', ':', ')', ']', '>', '!', '?', '\'', '"')

    /**
     * Parses `action=spamblacklist&url=...&formatversion=2`.
     */
    fun parseSpamBlacklistResponse(root: JsonObject): SpamBlacklistCheckResult {
        val obj = root["spamblacklist"] as? JsonObject
            ?: return SpamBlacklistCheckResult(isBlacklisted = false)
        val result = (obj["result"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val matchesElem = obj["matches"]
        val matches = when (matchesElem) {
            is JsonArray -> matchesElem.mapNotNull {
                (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
            }
            is JsonPrimitive -> matchesElem.contentOrNull
                ?.split('|', ',', '\n')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()
            else -> emptyList()
        }
        val blacklisted = result.equals("blacklisted", ignoreCase = true) || matches.isNotEmpty()
        return SpamBlacklistCheckResult(
            isBlacklisted = blacklisted,
            matchedUrls = matches.distinct()
        )
    }

    /**
     * Parses `action=titleblacklist&tbtitle=...&tbaction=create&formatversion=2`.
     */
    fun parseTitleBlacklistResponse(root: JsonObject): TitleBlacklistCheckResult {
        val obj = root["titleblacklist"] as? JsonObject
            ?: return TitleBlacklistCheckResult(isBlacklisted = false)
        val result = (obj["result"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (!result.equals("blacklisted", ignoreCase = true)) {
            return TitleBlacklistCheckResult(isBlacklisted = false)
        }
        val rawReason = (obj["reason"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["message"] as? JsonPrimitive)?.contentOrNull
            ?: ""
        val reason = ArticleEditorRepository.cleanHtmlSnippet(rawReason)
            .ifBlank { "页面标题命中站点标题黑名单（TitleBlacklist），禁止创建。" }
        val line = (obj["line"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        return TitleBlacklistCheckResult(
            isBlacklisted = true,
            reason = reason,
            matchedRule = line
        )
    }

    /**
     * Parses `POST action=upload&formatversion=2` response, propagating `badtoken`/`notloggedin`
     * so [cc.thbwiki.reader.data.auth.AuthRepository.executeWithCsrfRetry] can auto-recover.
     */
    fun parseUploadResponse(
        root: JsonObject,
        fallbackFilename: String
    ): EditorUploadOutcome {
        val errObj = root["error"] as? JsonObject
        if (errObj != null) {
            val code = (errObj["code"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val info = (errObj["info"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (code.equals("badtoken", ignoreCase = true) ||
                code.equals("notloggedin", ignoreCase = true) ||
                code.equals("assertuserfailed", ignoreCase = true)
            ) {
                throw MediaWikiApiException(code = code, info = info.ifBlank { code })
            }
            return EditorUploadOutcome.Failure(
                code = code.ifBlank { "upload_error" },
                message = localizeUploadError(code, info)
            )
        }

        val uploadObj = root["upload"] as? JsonObject
            ?: return EditorUploadOutcome.Failure(
                code = "unexpected_response",
                message = "服务器返回了非预期的上传响应"
            )

        val result = (uploadObj["result"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (result.equals("Success", ignoreCase = true)) {
            val filename = (uploadObj["filename"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackFilename.trim()
            val imageUrl = (uploadObj["imageinfo"] as? JsonObject)
                ?.get("url")?.let { (it as? JsonPrimitive)?.contentOrNull?.trim() }
                ?.takeIf { it.isNotEmpty() }
            return EditorUploadOutcome.Success(
                canonicalFilename = filename,
                imageUrl = imageUrl
            )
        }

        if (result.equals("Warning", ignoreCase = true)) {
            val warningsObj = uploadObj["warnings"] as? JsonObject
            val fileKey = (uploadObj["filekey"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
            val parsedWarnings = parseUploadWarnings(warningsObj)
            return EditorUploadOutcome.Warnings(
                warnings = parsedWarnings.ifEmpty {
                    listOf(EditorUploadWarning("warning", "文件触发上传警告，请确认文件名与内容后再试"))
                },
                fileKey = fileKey
            )
        }

        val fallbackMsg = ArticleEditorRepository.cleanHtmlSnippet(
            (uploadObj["info"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        )
        return EditorUploadOutcome.Failure(
            code = result.lowercase().ifBlank { "upload_failed" },
            message = fallbackMsg.ifBlank { "文件上传未完成（状态：$result）" }
        )
    }

    private fun parseUploadWarnings(warningsObj: JsonObject?): List<EditorUploadWarning> {
        if (warningsObj == null || warningsObj.isEmpty()) return emptyList()
        val list = ArrayList<EditorUploadWarning>(warningsObj.size)
        for ((key, elem) in warningsObj) {
            val details = extractWarningDetails(elem)
            val msg = when (key.lowercase()) {
                "duplicate" -> if (details.isNotEmpty()) {
                    "已存在相同内容的重复文件：${details.joinToString("、")}"
                } else {
                    "站点已存在内容完全相同的重复文件"
                }
                "exists" -> if (details.isNotEmpty()) {
                    "目标文件名「${details.first()}」已存在，请修改文件名"
                } else {
                    "目标文件名已存在，请更换文件名"
                }
                "exists-normalized" -> if (details.isNotEmpty()) {
                    "规范化文件名「${details.first()}」已存在"
                } else {
                    "规范化后的文件名已被占用"
                }
                "was-deleted" -> "该文件名历史上曾被删除，请确认符合站务规范"
                "badfilename" -> if (details.isNotEmpty()) {
                    "文件名格式不规范，建议改为：${details.first()}"
                } else {
                    "文件名包含不规范字符"
                }
                "large-file" -> "文件体积较大，建议压缩后再上传"
                "emptyfile" -> "所选图片文件为空，无法上传"
                "duplicate-archive" -> "文件内容与曾被删除的归档文件重复"
                "page-exists" -> "对应的文件描述页已存在"
                else -> if (details.isNotEmpty()) {
                    "上传警告（$key）：${details.joinToString("、")}"
                } else {
                    "上传触发站点警告（$key）"
                }
            }
            list.add(EditorUploadWarning(code = key, message = msg, details = details))
        }
        return list
    }

    private fun extractWarningDetails(elem: JsonElement): List<String> = when (elem) {
        is JsonArray -> elem.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
        is JsonPrimitive -> {
            val text = elem.contentOrNull?.trim().orEmpty()
            if (text.isEmpty() || text.equals("true", ignoreCase = true)) emptyList() else listOf(text)
        }
        else -> emptyList()
    }

    private fun localizeUploadError(code: String, info: String): String {
        val cleaned = ArticleEditorRepository.cleanHtmlSnippet(info)
        return when (code.lowercase()) {
            "uploaddisabled" -> "站点当前未开启 API 文件上传功能。"
            "permissiondenied", "mustbeloggedin" -> "当前账号无文件上传权限（请确认已登录并满足用户组要求）。"
            "filetype-banned", "filetype-unwanted-type" -> "不支持该图片文件格式，请改用 PNG / JPG / WebP。"
            "verification-error", "file-mime-mismatch" -> "图片内容校验未通过或扩展名与实际格式不符。"
            "fileexists-no-change" -> "服务器上已存在完全相同的文件，无需重复上传。"
            "ratelimited" -> "上传频率过高，请稍候片刻再试。"
            else -> cleaned.ifBlank { "图片上传失败（$code）" }
        }
    }

    /**
     * Pure Kotlin helper extracting the enclosing `{{...}}` template invocation around [cursorOffset],
     * or falling back to the current line if the cursor is outside any template call.
     */
    fun extractTemplateCallAtCursor(wikitext: String, cursorOffset: Int): String {
        if (wikitext.isBlank()) return ""
        val clamped = cursorOffset.coerceIn(0, wikitext.length)

        // Walk backward to find nearest unmatched `{{`
        var depth = 0
        var openIdx = -1
        var i = (clamped - 1).coerceAtLeast(0)
        while (i >= 1) {
            if (wikitext[i - 1] == '}' && wikitext[i] == '}') {
                depth++
                i -= 2
                continue
            }
            if (wikitext[i - 1] == '{' && wikitext[i] == '{') {
                if (depth == 0) {
                    openIdx = i - 1
                    break
                } else {
                    depth--
                    i -= 2
                    continue
                }
            }
            i--
        }

        if (openIdx >= 0) {
            // Walk forward from openIdx + 2 to find matching `}}`
            var fDepth = 1
            var j = openIdx + 2
            while (j + 1 < wikitext.length) {
                if (wikitext[j] == '{' && wikitext[j + 1] == '{') {
                    fDepth++
                    j += 2
                } else if (wikitext[j] == '}' && wikitext[j + 1] == '}') {
                    fDepth--
                    j += 2
                    if (fDepth == 0) {
                        return wikitext.substring(openIdx, j).trim()
                    }
                } else {
                    j++
                }
            }
        }

        // Fallback: extract current line
        val lineStart = wikitext.lastIndexOf('\n', (clamped - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        val lineEnd = wikitext.indexOf('\n', clamped).let { if (it < 0) wikitext.length else it }
        return wikitext.substring(lineStart, lineEnd).trim()
    }

    private fun JsonObject.isTruthyFlag(key: String): Boolean {
        val prim = this[key] as? JsonPrimitive ?: return false
        if (prim.booleanOrNull == true) return true
        return prim.isString && (prim.content.isEmpty() || prim.content.equals("true", ignoreCase = true))
    }
}
