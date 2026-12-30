package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.parser.WikiHtmlParser
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.IOException

/**
 * Pure-native MediaWiki editing repository supporting both full-page (`section = null`)
 * and section-scoped (`section = "0" | "1" | ...`) Wikitext workflows:
 * - Source loading via `action=query&prop=revisions&rvprop=content|timestamp&rvslots=main` + `curtimestamp=1`
 * - Zero-WebView live preview via `POST action=parse` -> [WikiHtmlParser]
 * - Safe submission via `POST action=edit` carrying `basetimestamp`, `starttimestamp`, `token`
 *   with automatic single silent `badtoken` refresh via [AuthRepository.executeWithCsrfRetry]
 * - Full THBWiki extension response handling: `ConfirmEdit`/`QuestyCaptcha`, `AbuseFilter`,
 *   `SpamBlacklist`, and `editconflict`
 * - Local draft persistence via [EditorDraftStore] keyed by `(title, section)`
 */
class ArticleEditorRepository(
    private val apiClient: ThbWikiApiClient,
    private val authRepository: AuthRepository,
    val draftStore: EditorDraftStore,
    val previewCache: EditorPreviewCache = EditorPreviewCache()
) {
    companion object {
        fun buildFetchWikitextParams(
            title: String,
            section: String? = null
        ): Map<String, String> {
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "词条标题不能为空" }
            return buildMap {
                put("action", "query")
                put("titles", cleanTitle)
                put("prop", "revisions|info")
                put("rvprop", "content|timestamp|ids")
                put("rvslots", "main")
                put("curtimestamp", "1")
                put("redirects", "1")
                put("converttitles", "1")
                section?.trim()?.takeIf { it.isNotEmpty() }?.let { sec ->
                    put("rvsection", sec)
                }
            }
        }

        fun buildPreviewParseParams(
            title: String,
            wikitext: String
        ): Map<String, String> {
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "词条标题不能为空" }
            return mapOf(
                "action" to "parse",
                "title" to cleanTitle,
                "text" to wikitext,
                "uselang" to ThbWikiApiClient.DEFAULT_API_USELANG,
                "pst" to "1",
                "preview" to "1",
                "prop" to "text|sections|categories|links|limitreportdata",
                "disableeditsection" to "1",
                "disabletoc" to "1",
                "contentmodel" to "wikitext"
            )
        }

        fun buildEditParams(
            title: String,
            text: String,
            token: String,
            summary: String = "",
            minor: Boolean = false,
            watchlist: String = "preferences",
            section: String? = null,
            baseTimestamp: String? = null,
            startTimestamp: String? = null,
            captchaAnswer: EditorCaptchaAnswer? = null,
            assertUser: Boolean = true,
            createOnly: Boolean = false
        ): Map<String, String> {
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "词条标题不能为空" }
            require(token.isNotBlank()) { "缺少安全令牌（csrf）" }
            return buildMap {
                put("action", "edit")
                put("title", cleanTitle)
                put("text", text)
                put("summary", summary.trim())
                if (minor && !createOnly) {
                    put("minor", "1")
                } else {
                    put("notminor", "1")
                }
                watchlist.trim().takeIf { it.isNotEmpty() }?.let { wl ->
                    put("watchlist", wl)
                }
                if (!createOnly) {
                    section?.trim()?.takeIf { it.isNotEmpty() }?.let { sec ->
                        put("section", sec)
                    }
                    baseTimestamp?.trim()?.takeIf { it.isNotEmpty() }?.let { ts ->
                        put("basetimestamp", ts)
                    }
                } else {
                    put("createonly", "1")
                }
                startTimestamp?.trim()?.takeIf { it.isNotEmpty() }?.let { ts ->
                    put("starttimestamp", ts)
                }
                if (assertUser) {
                    put("assert", "user")
                }
                if (captchaAnswer != null && captchaAnswer.id.isNotBlank()) {
                    put("captchaid", captchaAnswer.id.trim())
                    put("captchaword", captchaAnswer.word.trim())
                }
                put("errorsuselocal", "1")
                put("errorlang", "zh-hans")
                put("token", token)
            }
        }

        fun parseEditableContent(
            root: JsonObject,
            requestedTitle: String,
            section: String?,
            sectionTitle: String? = null
        ): LoadedEditableWikitext {
            checkApiError(root)
            val startTimestamp = root["curtimestamp"]?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotEmpty() }
            val pages = root["query"]?.jsonObject?.get("pages")?.jsonArray
                ?: throw IOException("未返回页面源码数据")
            val pageObj = pages.firstOrNull()?.jsonObject
                ?: throw IOException("页面数据为空")

            val resolvedTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotEmpty() } ?: requestedTitle.trim()
            val contentModel = pageObj["contentmodel"]?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotEmpty() }
            val isMissing = pageObj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
                pageObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isMissing) {
                return LoadedEditableWikitext(
                    title = resolvedTitle,
                    pageId = 0,
                    revId = 0L,
                    section = section?.trim()?.takeIf { it.isNotEmpty() },
                    sectionTitle = sectionTitle,
                    wikitext = "",
                    baseTimestamp = null,
                    startTimestamp = startTimestamp,
                    isNewPage = true,
                    contentModel = contentModel
                )
            }

            val pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
            val revObj = pageObj["revisions"]?.jsonArray?.firstOrNull()?.jsonObject
            val revId = revObj?.get("revid")?.jsonPrimitive?.longOrNull ?: 0L
            val baseTimestamp = revObj?.get("timestamp")?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotEmpty() }
            val mainSlot = revObj?.get("slots")?.jsonObject?.get("main")?.jsonObject
            val slotContentModel = mainSlot?.get("contentmodel")?.jsonPrimitive?.contentOrNull
                ?.trim()?.takeIf { it.isNotEmpty() }
            val content = mainSlot?.get("content")?.jsonPrimitive?.contentOrNull
                ?: revObj?.get("content")?.jsonPrimitive?.contentOrNull
                ?: ""

            return LoadedEditableWikitext(
                title = resolvedTitle,
                pageId = pageId,
                revId = revId,
                section = section?.trim()?.takeIf { it.isNotEmpty() },
                sectionTitle = sectionTitle,
                wikitext = content,
                baseTimestamp = baseTimestamp,
                startTimestamp = startTimestamp,
                isNewPage = false,
                contentModel = slotContentModel ?: contentModel
            )
        }

        fun parseEditResponse(
            root: JsonObject,
            requestedTitle: String
        ): EditSubmitOutcome {
            val errObj = root["error"]?.jsonObject
            if (errObj != null) {
                val code = errObj["code"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val info = errObj["info"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                // Let badtoken / session expiry propagate so AuthRepository.executeWithCsrfRetry can handle it
                if (code.equals("badtoken", ignoreCase = true) ||
                    code.equals("notloggedin", ignoreCase = true) ||
                    code.equals("assertuserfailed", ignoreCase = true)
                ) {
                    throw MediaWikiApiException(code = code, info = info.ifBlank { code })
                }
                return mapEditErrorCode(
                    code = code,
                    info = info,
                    requestedTitle = requestedTitle,
                    extraObj = errObj
                )
            }

            val editObj = root["edit"]?.jsonObject
                ?: return EditSubmitOutcome.Failure(
                    code = "unexpected_response",
                    message = "服务器返回了非预期的编辑响应格式"
                )

            val resultStatus = editObj["result"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (resultStatus.equals("Success", ignoreCase = true)) {
                val noChange = editObj["nochange"]?.jsonPrimitive?.booleanOrNull == true ||
                    (editObj.containsKey("nochange") &&
                        !editObj["nochange"]?.jsonPrimitive?.contentOrNull.equals("false", ignoreCase = true))
                return EditSubmitOutcome.Success(
                    title = editObj["title"]?.jsonPrimitive?.contentOrNull?.ifBlank { requestedTitle } ?: requestedTitle,
                    pageId = editObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                    oldRevId = editObj["oldrevid"]?.jsonPrimitive?.longOrNull ?: 0L,
                    newRevId = editObj["newrevid"]?.jsonPrimitive?.longOrNull ?: 0L,
                    newTimestamp = editObj["newtimestamp"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                    noChange = noChange
                )
            }

            // 1. ConfirmEdit / QuestyCaptcha
            val captchaObj = editObj["captcha"]?.jsonObject
            if (captchaObj != null) {
                val captchaId = captchaObj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val captchaType = captchaObj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { "question" }
                val mime = captchaObj["mime"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { "text/plain" }
                val rawQuestion = captchaObj["question"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val cleanQuestion = cleanHtmlSnippet(rawQuestion)
                    .ifBlank { "请输入页面要求的安全验证答案" }
                val rawUrl = captchaObj["url"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val resolvedUrl = rawUrl?.let { ThbWikiSiteConfig.resolveSiteUrl(it) ?: it }
                return EditSubmitOutcome.CaptchaRequired(
                    challenge = EditorCaptchaChallenge(
                        id = captchaId,
                        type = captchaType,
                        mime = mime,
                        question = cleanQuestion,
                        imageUrl = resolvedUrl
                    )
                )
            }

            // 2. SpamBlacklist
            val spamElem = editObj["spamblacklist"]
            if (spamElem != null) {
                val matches = when (spamElem) {
                    is JsonArray -> spamElem.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { s -> s.isNotEmpty() } }
                    else -> spamElem.jsonPrimitive.contentOrNull
                        ?.split('|', ',', '\n')
                        ?.map { it.trim() }
                        ?.filter { it.isNotEmpty() }
                        .orEmpty()
                }
                val localizedInfo = cleanHtmlSnippet(
                    editObj["warning"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                        ?: editObj["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
                val detail = when {
                    localizedInfo.isNotBlank() -> localizedInfo
                    matches.isNotEmpty() -> "内容命中站点反垃圾外链黑名单：${matches.joinToString("、")}\n请移除或替换上述外部链接后重试。"
                    else -> "内容命中站点反垃圾外链黑名单（SpamBlacklist），请移除可疑外部链接后重试。"
                }
                return EditSubmitOutcome.BlockedBySpamBlacklist(
                    matchedEntries = matches,
                    message = detail
                )
            }

            // 3. AbuseFilter (warning or disallow)
            val editCode = editObj["code"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val abuseFilterObj = editObj["abusefilter"]?.jsonObject
            if (abuseFilterObj != null || editCode.startsWith("abusefilter", ignoreCase = true)) {
                val filterId = abuseFilterObj?.get("id")?.jsonPrimitive?.contentOrNull?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val desc = abuseFilterObj?.get("description")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val actions = (abuseFilterObj?.get("actions") as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { a -> a.isNotEmpty() } }
                    .orEmpty()
                val cleanedWarning = cleanHtmlSnippet(editObj["warning"]?.jsonPrimitive?.contentOrNull.orEmpty())
                val cleanedInfo = cleanHtmlSnippet(editObj["info"]?.jsonPrimitive?.contentOrNull.orEmpty())
                val cleanWarn = cleanedWarning.ifBlank { cleanedInfo }.ifBlank {
                    if (desc.isNotBlank()) "触发防滥用过滤器「$desc」" else "本次编辑触发了 THBWiki 防滥用过滤器"
                }
                val isWarningOnly = (editCode.contains("warning", ignoreCase = true) ||
                    actions.any { it.equals("warn", ignoreCase = true) }) &&
                    !editCode.contains("disallowed", ignoreCase = true) &&
                    actions.none { it.equals("disallow", ignoreCase = true) }
                return EditSubmitOutcome.BlockedByAbuseFilter(
                    filterId = filterId,
                    description = desc,
                    warningMessage = cleanWarn,
                    actions = actions,
                    isWarningOnly = isWarningOnly
                )
            }

            val fallbackInfo = cleanHtmlSnippet(
                editObj["info"]?.jsonPrimitive?.contentOrNull
                    ?: editObj["warning"]?.jsonPrimitive?.contentOrNull
                    ?: ""
            )
            if (editCode.isNotBlank()) {
                return mapEditErrorCode(
                    code = editCode,
                    info = fallbackInfo,
                    requestedTitle = requestedTitle,
                    extraObj = editObj
                )
            }
            return EditSubmitOutcome.Failure(
                code = resultStatus.lowercase().ifBlank { "edit_failed" },
                message = fallbackInfo.ifBlank { "编辑未能保存（状态：$resultStatus），草稿已为你保留。" }
            )
        }

        private fun mapEditErrorCode(
            code: String,
            info: String,
            requestedTitle: String = "",
            extraObj: JsonObject? = null
        ): EditSubmitOutcome {
            val lower = code.lowercase()
            return when {
                lower == "articleexists" -> EditSubmitOutcome.ArticleAlreadyExists(
                    title = requestedTitle.trim(),
                    message = "在你起草期间，页面「${requestedTitle.trim()}」已被其他编者抢先创建。为避免覆盖他人内容，本次新建提交已安全中止且本地草稿已完整保留；你可以先查看已创建的页面，或复制草稿后载入最新源码进行合并。"
                )

                lower == "editconflict" -> EditSubmitOutcome.EditConflict(
                    message = "在你编辑期间该页面已被其他编者修改，发生了编辑冲突。本地草稿已完整保留，建议复制改动后重新载入最新源码再合并提交。"
                )

                lower.startsWith("abusefilter") -> {
                    val af = extraObj?.get("abusefilter")?.jsonObject
                        ?: extraObj?.get("data")?.jsonObject?.get("abusefilter")?.jsonObject
                    val filterId = af?.get("id")?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                    val desc = af?.get("description")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val actions = (af?.get("actions") as? JsonArray)
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf { a -> a.isNotEmpty() } }
                        .orEmpty()
                    val cleanedWarning = cleanHtmlSnippet(
                        extraObj?.get("warning")?.jsonPrimitive?.contentOrNull.orEmpty()
                    )
                    val cleanedInfo = cleanHtmlSnippet(info)
                    val isWarn = (lower.contains("warning") || actions.any { it.equals("warn", ignoreCase = true) }) &&
                        !lower.contains("disallowed") &&
                        actions.none { it.equals("disallow", ignoreCase = true) }
                    EditSubmitOutcome.BlockedByAbuseFilter(
                        filterId = filterId,
                        description = desc,
                        warningMessage = cleanedWarning.ifBlank { cleanedInfo }.ifBlank {
                            if (desc.isNotBlank()) "触发防滥用过滤器「$desc」" else "触发防滥用过滤器规则，提交被拦截。"
                        },
                        actions = actions,
                        isWarningOnly = isWarn
                    )
                }

                lower == "spamdetected" || lower == "spamblacklist" -> EditSubmitOutcome.BlockedBySpamBlacklist(
                    matchedEntries = emptyList(),
                    message = cleanHtmlSnippet(info).ifBlank { "内容触发反垃圾外链黑名单（SpamBlacklist），请检查外部链接后重试。" }
                )

                lower == "protectedpage" || lower == "cascadeprotected" -> EditSubmitOutcome.Failure(
                    code = code,
                    message = "该页面处于保护状态，当前账号暂无编辑权限（本地草稿已保留）。"
                )

                lower == "protectedtitle" -> EditSubmitOutcome.Failure(
                    code = code,
                    message = "该标题处于创建保护状态，当前账号暂无权限创建此页面（本地草稿已保留）。"
                )

                lower == "cantcreate" || lower == "cantcreate-anon" -> EditSubmitOutcome.Failure(
                    code = code,
                    message = "当前账号缺少创建此页面所需的 MediaWiki 权限（本地草稿已保留）。"
                )

                lower == "titleblacklist-forbidden" -> EditSubmitOutcome.Failure(
                    code = code,
                    message = cleanHtmlSnippet(info).ifBlank { "该页面标题命中站点标题黑名单，无法创建（本地草稿已保留）。" }
                )

                lower == "readonly" -> EditSubmitOutcome.Failure(
                    code = code,
                    message = "THBWiki 当前处于只读维护状态，暂不可保存编辑（本地草稿已保留）。"
                )

                lower == "blocked" || lower == "autoblocked" -> EditSubmitOutcome.Failure(
                    code = code,
                    message = "当前账号处于封禁状态，无法提交词条编辑。"
                )

                lower == "ratelimited" -> EditSubmitOutcome.Failure(
                    code = code,
                    message = "编辑频率过快，触发了站点限流保护，请稍候片刻后再提交。"
                )

                lower == "nosuchsection" -> EditSubmitOutcome.Failure(
                    code = code,
                    message = "目标章节已不存在或章节编号已变更，建议切换为整页编辑或重新加载页面。"
                )

                else -> EditSubmitOutcome.Failure(
                    code = code.ifBlank { "edit_error" },
                    message = cleanHtmlSnippet(info).ifBlank { "编辑提交失败（$code），本地草稿已完整保留。" }
                )
            }
        }

        private fun checkApiError(root: JsonObject) {
            val err = root["error"]?.jsonObject ?: return
            val code = err["code"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            throw MediaWikiApiException(
                code = code.ifBlank { "api_error" },
                info = info.ifBlank { "服务器返回未知错误" }
            )
        }

        private val BLOCK_LEVEL_TAGS = setOf(
            "p", "div", "section", "article", "blockquote", "tr", "table",
            "ul", "ol", "dl", "dt", "dd", "h1", "h2", "h3", "h4", "h5", "h6", "hr"
        )

        /**
         * Extracts human-readable multiline guidance text from MediaWiki localized `MediaWiki:` HTML
         * messages (e.g. AbuseFilter warnings/disallow instructions returned under `errorsuselocal=1`),
         * preserving paragraph/list line breaks, `<pre>` code blocks, and inline `<code>` snippets.
         */
        internal fun cleanHtmlSnippet(raw: String): String {
            if (raw.isBlank()) return ""
            val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
            val plain = if (normalized.contains('<') && normalized.contains('>')) {
                val doc = Jsoup.parseBodyFragment(normalized)
                doc.select("style, script").remove()
                val sb = StringBuilder()

                fun ensureLineBreak() {
                    if (sb.isNotEmpty() && sb.last() != '\n') {
                        sb.append('\n')
                    }
                }

                fun walk(node: Node, insidePre: Boolean) {
                    when (node) {
                        is TextNode -> {
                            val text = if (insidePre) {
                                node.wholeText
                            } else {
                                node.wholeText.replace(Regex("[ \\t\\u000C]+"), " ")
                            }
                            if (insidePre) {
                                sb.append(text)
                            } else if (text.isNotEmpty()) {
                                // Collapse raw HTML indentation newlines outside <pre> into single space
                                val compact = text.replace(Regex("[ \\t]*\\n+[ \\t]*"), " ")
                                if (compact == " " && (sb.isEmpty() || sb.last() == '\n' || sb.last() == ' ')) {
                                    // Avoid leading or duplicate spaces
                                } else {
                                    sb.append(compact)
                                }
                            }
                        }
                        is Element -> {
                            val tag = node.tagName().lowercase()
                            when {
                                tag == "br" -> sb.append('\n')
                                tag == "pre" -> {
                                    ensureLineBreak()
                                    val preText = node.wholeText()
                                        .replace("\r\n", "\n")
                                        .replace('\r', '\n')
                                        .trim('\n')
                                    if (preText.isNotBlank()) {
                                        sb.append(preText)
                                        sb.append('\n')
                                    }
                                }
                                tag == "code" && !insidePre -> {
                                    val codeText = node.text().trim()
                                    if (codeText.isNotEmpty()) {
                                        if (codeText.contains('\n')) {
                                            ensureLineBreak()
                                            sb.append(codeText)
                                            sb.append('\n')
                                        } else {
                                            sb.append('`').append(codeText).append('`')
                                        }
                                    }
                                }
                                tag == "li" -> {
                                    ensureLineBreak()
                                    sb.append("• ")
                                    for (child in node.childNodes()) walk(child, insidePre)
                                    ensureLineBreak()
                                }
                                tag == "td" || tag == "th" -> {
                                    if (sb.isNotEmpty() && sb.last() != '\n' && sb.last() != ' ') {
                                        sb.append("  ")
                                    }
                                    for (child in node.childNodes()) walk(child, insidePre)
                                }
                                tag in BLOCK_LEVEL_TAGS -> {
                                    ensureLineBreak()
                                    for (child in node.childNodes()) walk(child, insidePre)
                                    ensureLineBreak()
                                }
                                else -> {
                                    for (child in node.childNodes()) walk(child, insidePre)
                                }
                            }
                        }
                    }
                }

                for (child in doc.body().childNodes()) {
                    walk(child, insidePre = false)
                }
                sb.toString()
            } else {
                normalized
            }

            return plain
                .replace(Regex("""\[\[(?:[^|\]]*\|)?([^\]]+)\]\]"""), "$1")
                .replace(Regex("""'''?"""), "")
                .lines()
                .map { line ->
                    // Preserve intentional indentation inside code/example lines while trimming trailing space
                    val leading = line.takeWhile { it == ' ' || it == '\t' }
                    val rest = line.substring(leading.length).trimEnd()
                    if (rest.isEmpty()) "" else if (leading.length >= 2) "$leading$rest" else rest
                }
                .joinToString("\n")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
        }
    }

    suspend fun loadEditableWikitext(
        title: String,
        section: String? = null,
        sectionTitle: String? = null
    ): LoadedEditableWikitext {
        val params = buildFetchWikitextParams(title = title, section = section)
        val root = apiClient.getJson(params = params, bypassCache = true)
        return parseEditableContent(
            root = root,
            requestedTitle = title,
            section = section,
            sectionTitle = sectionTitle
        )
    }

    suspend fun previewWikitext(
        title: String,
        wikitext: String,
        section: String? = null,
        singleSectionOnly: Boolean = false,
        forceRefresh: Boolean = false
    ): EditorPreviewResult {
        val cacheKey = previewCache.buildKey(
            title = title,
            section = section,
            wikitext = wikitext,
            singleSectionOnly = singleSectionOnly
        )
        if (!forceRefresh) {
            previewCache.get(cacheKey)?.let { return it }
        }
        val params = buildPreviewParseParams(title = title, wikitext = wikitext)
        val netStartNs = System.nanoTime()
        val root = apiClient.postFormJson(params)
        val networkDurationMs = ((System.nanoTime() - netStartNs) / 1_000_000L).coerceAtLeast(0L)
        checkApiError(root)
        val parseObj = root["parse"]?.jsonObject
        val html = parseObj?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
        val serverDiagnostics = if (parseObj != null) {
            parsePreviewDiagnostics(parseObj)
        } else {
            EditorPreviewDiagnostics()
        }
        val result = if (html.isBlank()) {
            EditorPreviewResult(
                html = "",
                blocks = emptyList(),
                footnotes = emptyMap(),
                diagnostics = serverDiagnostics
            )
        } else {
            val parseStartNs = System.nanoTime()
            val parsed = WikiHtmlParser.parse(html)
            val parseDurationMs = ((System.nanoTime() - parseStartNs) / 1_000_000L).coerceAtLeast(1L)
            val (appMetrics, appBadge) = computeAppParseDiagnostics(
                html = html,
                blocks = parsed.blocks,
                parseDurationMs = parseDurationMs,
                networkDurationMs = networkDurationMs,
                footnoteCount = parsed.footnotes.size
            )
            EditorPreviewResult(
                html = html,
                blocks = parsed.blocks,
                footnotes = parsed.footnotes,
                diagnostics = serverDiagnostics.copy(
                    appParseMetrics = appMetrics,
                    appParseSummaryBadge = appBadge
                )
            )
        }
        previewCache.put(cacheKey, result)
        return result
    }

    /**
     * Submits a Wikitext edit via `POST action=edit`, automatically handling CSRF acquisition
     * and silent single retry on `badtoken` via [AuthRepository.executeWithCsrfRetry].
     *
     * On [EditSubmitOutcome.Success], automatically removes the saved local draft for this
     * `(title, section)`. On any failure, conflict, CAPTCHA, or filter block, the caller's
     * draft remains safely preserved.
     */
    suspend fun submitEdit(
        title: String,
        text: String,
        summary: String,
        minor: Boolean,
        watchlist: String = "preferences",
        section: String? = null,
        baseTimestamp: String? = null,
        startTimestamp: String? = null,
        captchaAnswer: EditorCaptchaAnswer? = null,
        createOnly: Boolean = false
    ): EditSubmitOutcome {
        val currentUser = authRepository.currentUser
        val decision = EditSubmissionPolicy.evaluate(
            title = title,
            user = currentUser,
            section = if (createOnly) null else section
        )
        if (decision is EditSubmissionDecision.WebOnlyRestricted) {
            return EditSubmitOutcome.RestrictedToWebEditor(
                title = decision.title,
                webEditUrl = decision.webEditUrl,
                message = "为守护编辑规范并享有网页端更完备的编辑设施，客户端暂仅支持在沙盒页面直接提交，请前往网页版完成提交。"
            )
        }
        return try {
            val outcome = authRepository.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
                val params = buildEditParams(
                    title = title,
                    text = text,
                    token = csrfToken,
                    summary = summary,
                    minor = if (createOnly) false else minor,
                    watchlist = watchlist,
                    section = if (createOnly) null else section,
                    baseTimestamp = if (createOnly) null else baseTimestamp,
                    startTimestamp = startTimestamp,
                    captchaAnswer = captchaAnswer,
                    assertUser = true,
                    createOnly = createOnly
                )
                val root = apiClient.postFormJson(params)
                parseEditResponse(root = root, requestedTitle = title)
            }
            if (outcome is EditSubmitOutcome.Success) {
                runCatching { draftStore.deleteDraft(title, section) }
                if (!outcome.title.equals(title, ignoreCase = true)) {
                    runCatching { draftStore.deleteDraft(outcome.title, section) }
                }
            }
            outcome
        } catch (e: CancellationException) {
            throw e
        } catch (e: MediaWikiApiException) {
            when {
                e.code.equals("notloggedin", ignoreCase = true) ||
                    e.code.equals("assertuserfailed", ignoreCase = true) -> {
                    EditSubmitOutcome.SessionExpired(
                        message = "当前登录态已过期，请重新登录 THBWiki 账号后继续发布（草稿已完整保留）。"
                    )
                }

                e.code.equals("articleexists", ignoreCase = true) -> {
                    EditSubmitOutcome.ArticleAlreadyExists(
                        title = title.trim(),
                        message = "在你起草期间，页面「${title.trim()}」已被其他编者抢先创建。本地草稿已完整保留，可查看已创建页面或复制草稿合并。"
                    )
                }

                e.code.equals("editconflict", ignoreCase = true) -> {
                    EditSubmitOutcome.EditConflict(
                        message = "在你编辑期间该页面已被其他编者修改，发生了编辑冲突。本地草稿已保留。"
                    )
                }

                else -> {
                    val friendly = NetworkErrorFormatter.format(e, "提交编辑")
                    EditSubmitOutcome.Failure(code = e.code, message = friendly.toCompactMessage())
                }
            }
        } catch (e: Throwable) {
            val friendly = NetworkErrorFormatter.format(e, "提交编辑")
            EditSubmitOutcome.Failure(code = null, message = friendly.toCompactMessage())
        }
    }

    suspend fun loadDraft(title: String, section: String?): EditorDraftRecord? =
        draftStore.loadDraft(title, section)

    suspend fun saveDraft(record: EditorDraftRecord) =
        draftStore.saveDraft(record)

    suspend fun deleteDraft(title: String, section: String?) =
        draftStore.deleteDraft(title, section)
}
