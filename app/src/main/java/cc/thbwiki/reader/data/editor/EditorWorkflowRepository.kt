package cc.thbwiki.reader.data.editor

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.model.RevisionDiffLineKind
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Persistence contract for cached `MediaWiki:Edittools` symbol groups so JVM unit tests run
 * without Android Context while production persists per-host symbols to a compact JSON cache.
 */
interface EditToolsCacheStore {
    suspend fun read(siteKey: String): CachedEditToolsSnapshot?
    suspend fun write(siteKey: String, snapshot: CachedEditToolsSnapshot)
}

class InMemoryEditToolsCacheStore : EditToolsCacheStore {
    private val map = ConcurrentHashMap<String, CachedEditToolsSnapshot>()
    override suspend fun read(siteKey: String): CachedEditToolsSnapshot? = map[siteKey]
    override suspend fun write(siteKey: String, snapshot: CachedEditToolsSnapshot) {
        map[siteKey] = snapshot
    }
}

class FileEditToolsCacheStore(
    private val cacheFile: File,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : EditToolsCacheStore {

    @Serializable
    private data class CachedMap(
        val entries: Map<String, CachedEditToolsSnapshot> = emptyMap()
    )

    private val mutex = Mutex()

    override suspend fun read(siteKey: String): CachedEditToolsSnapshot? = withContext(Dispatchers.IO) {
        mutex.withLock { readUnsafe().entries[siteKey] }
    }

    override suspend fun write(siteKey: String, snapshot: CachedEditToolsSnapshot) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val next = readUnsafe().entries.toMutableMap()
            next[siteKey] = snapshot
            runCatching {
                cacheFile.parentFile?.mkdirs()
                cacheFile.writeText(json.encodeToString(CachedMap(next)), Charsets.UTF_8)
            }
        }
        Unit
    }

    private fun readUnsafe(): CachedMap {
        if (!cacheFile.exists()) return CachedMap()
        return runCatching {
            json.decodeFromString<CachedMap>(cacheFile.readText(Charsets.UTF_8))
        }.getOrDefault(CachedMap())
    }
}

/**
 * Cohesive repository for extended MediaWiki editor workflows (Wave 2 & Wave 3), decoupled from
 * [ArticleEditorRepository] to prevent God-File sprawl.
 *
 * Wave 2:
 * - Server-side PST diff via `POST action=compare` (`topst=1`, `toslots=main`, `totext-main`)
 * - Pre-publish remote revision conflict check (`action=query&prop=revisions&rvlimit=1`)
 * - Silent deduplicated `POST action=stashedit` parser-cache prewarm
 *
 * Wave 3:
 * - Page protection & watched state sync (`action=query&prop=info&inprop=protection|watched`)
 * - Recent user edit summaries (`action=query&list=usercontribs&ucprop=comment`)
 * - Cached `MediaWiki:Edittools` symbol palette with curated Touhou/CN fallback
 * - Template expansion (`POST action=expandtemplates`) & SMW debugger (`action=smwbrowse`)
 * - Pre-submit blacklist checks (`action=spamblacklist`, `action=titleblacklist`) with graceful fallback
 * - In-place multipart image upload (`POST action=upload`) with CSRF retry & warning feedback
 */
class EditorWorkflowRepository(
    private val apiClient: ThbWikiApiClient,
    private val authRepository: AuthRepository,
    private val editToolsCacheStore: EditToolsCacheStore = InMemoryEditToolsCacheStore(),
    private val siteKeyProvider: () -> String = { ThbWikiSiteConfig.PRIMARY_HOST },
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val lastStashedHashByTarget = ConcurrentHashMap<String, String>()
    private val memoryEditTools = ConcurrentHashMap<String, CachedEditToolsSnapshot>()
    private val recentSummariesCache = ConcurrentHashMap<String, List<String>>()

    // --- Wave 2: Server PST Compare, Conflict Precheck & Silent StashEdit ---

    suspend fun compareWithServerPst(
        title: String,
        originalText: String,
        currentText: String,
        fromRevId: Long = 0L,
        section: String? = null,
        isNewPage: Boolean = false
    ): ServerCompareDiffResult {
        val params = buildServerCompareParams(
            title = title,
            originalText = originalText,
            currentText = currentText,
            fromRevId = fromRevId,
            section = section,
            isNewPage = isNewPage
        )
        val root = apiClient.postFormJson(params)
        checkApiError(root)
        return parseServerCompareResponse(root)
    }

    suspend fun checkRemoteRevisionConflict(
        title: String,
        baseRevId: Long
    ): EditConflictPrecheckResult? {
        if (baseRevId <= 0L || title.isBlank()) return null
        return try {
            val root = apiClient.getJson(
                params = buildConflictCheckParams(title),
                bypassCache = true
            )
            checkApiError(root)
            parseConflictCheckResponse(root, baseRevId = baseRevId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun prewarmStashEditSilent(
        title: String,
        text: String,
        summary: String,
        baseRevId: Long,
        section: String? = null
    ): StashEditPrewarmResult? {
        if (title.isBlank() || !authRepository.isLoggedIn) return null
        val targetKey = "${title.trim()}|${section?.trim().orEmpty()}|$baseRevId"
        val dedupHash = computePreviewContentHash("$targetKey|$summary|$text")
        if (lastStashedHashByTarget[targetKey] == dedupHash) {
            return null
        }

        return try {
            val result = authRepository.executeWithCsrfRetry(requireAuthenticated = true) { token ->
                val params = buildStashEditParams(
                    title = title,
                    text = text,
                    summary = summary,
                    baseRevId = baseRevId,
                    section = section,
                    token = token
                )
                val root = apiClient.postFormJson(params)
                checkApiError(root)
                parseStashEditResponse(root)
            }
            if (result != null) {
                lastStashedHashByTarget[targetKey] = dedupHash
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Runs a full MediaWiki page-creation preflight (`action=query&prop=info&inprop=protection`
     * + `meta=userinfo&uiprop=groups|rights|blockinfo`, followed by an optional fail-open
     * `action=titleblacklist` check when the page is missing and user permissions pass).
     */
    suspend fun checkCreatePagePreflight(title: String): CreatePagePreflightResult {
        val localValidation = CreatePagePolicy.validateAndNormalizeTitle(title)
        if (!localValidation.isValid) {
            return CreatePagePreflightResult(
                canonicalTitle = title.trim(),
                namespaceId = localValidation.namespaceId,
                namespaceLabel = localValidation.namespaceLabel,
                status = CreatePageEligibilityStatus.INVALID_TITLE,
                headline = "页面标题不合法",
                detail = localValidation.errorMessage ?: "请检查页面标题格式后重试。",
                isLoggedIn = authRepository.isLoggedIn,
                username = authRepository.currentUser?.username
            )
        }

        val root = apiClient.getJson(
            params = CreatePagePolicy.buildPreflightParams(localValidation.canonicalTitle),
            bypassCache = true
        )
        checkApiError(root)

        val initial = CreatePagePolicy.parseAndEvaluatePreflight(
            root = root,
            requestedTitle = localValidation.canonicalTitle,
            fallbackUser = authRepository.currentUser
        )
        if (initial.status != CreatePageEligibilityStatus.CAN_CREATE) {
            return initial
        }

        val blacklistResult = try {
            val blRoot = apiClient.getJson(
                params = buildTitleBlacklistParams(initial.canonicalTitle),
                bypassCache = true,
                readTimeoutSeconds = 8L
            )
            if (blRoot["error"] == null) {
                EditorWorkflowParsers.parseTitleBlacklistResponse(blRoot)
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }

        return if (blacklistResult?.isBlacklisted == true) {
            CreatePagePolicy.parseAndEvaluatePreflight(
                root = root,
                requestedTitle = initial.canonicalTitle,
                fallbackUser = authRepository.currentUser,
                titleBlacklist = blacklistResult
            )
        } else {
            initial
        }
    }

    // --- Wave 3 B1: Page Protection & Watched Status Sync ---

    suspend fun fetchPagePermissionState(
        title: String,
        isNewPage: Boolean = false
    ): EditorPagePermissionState? {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return null
        val currentUser = authRepository.currentUser
        return try {
            val root = apiClient.getJson(
                params = buildPagePermissionParams(cleanTitle),
                bypassCache = true
            )
            checkApiError(root)
            EditorWorkflowParsers.parsePagePermissionState(
                root = root,
                requestedTitle = cleanTitle,
                userGroups = currentUser?.groups.orEmpty(),
                isUserBlocked = currentUser?.isBlocked == true,
                isNewPage = isNewPage
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    // --- Wave 3 B2: Recent User Edit Summaries & MediaWiki:Edittools ---

    suspend fun fetchRecentUserSummaries(
        username: String,
        limit: Int = 20,
        forceRefresh: Boolean = false
    ): List<String> {
        val cleanUser = username.trim()
        if (cleanUser.isEmpty()) return emptyList()
        if (!forceRefresh) {
            recentSummariesCache[cleanUser]?.let { return it }
        }
        return try {
            val root = apiClient.getJson(
                params = buildUserRecentSummariesParams(cleanUser, limit),
                bypassCache = forceRefresh
            )
            checkApiError(root)
            val parsed = EditorWorkflowParsers.parseUserRecentEditSummaries(root)
            recentSummariesCache[cleanUser] = parsed
            parsed
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            recentSummariesCache[cleanUser].orEmpty()
        }
    }

    suspend fun fetchEditTools(forceRefresh: Boolean = false): CachedEditToolsSnapshot {
        val siteKey = siteKeyProvider()
        val now = nowMsProvider()
        if (!forceRefresh) {
            memoryEditTools[siteKey]?.takeIf { now - it.fetchedAtMs <= EDIT_TOOLS_TTL_MS }?.let { return it }
            val disk = try {
                editToolsCacheStore.read(siteKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (disk != null && now - disk.fetchedAtMs <= EDIT_TOOLS_TTL_MS && disk.groups.isNotEmpty()) {
                memoryEditTools[siteKey] = disk
                return disk
            }
        }

        return try {
            val root = apiClient.getJson(
                params = buildEditToolsFetchParams(),
                bypassCache = forceRefresh
            )
            checkApiError(root)
            val pages = (root["query"] as? JsonObject)?.get("pages") as? JsonArray
            val pageObj = pages?.firstOrNull() as? JsonObject
            val revObj = (pageObj?.get("revisions") as? JsonArray)?.firstOrNull() as? JsonObject
            val rawWikitext = (revObj?.get("slots") as? JsonObject)
                ?.get("main")?.let { it as? JsonObject }
                ?.get("content")?.let { (it as? JsonPrimitive)?.contentOrNull }
                ?: (revObj?.get("content") as? JsonPrimitive)?.contentOrNull
                ?: ""
            val snapshot = EditorWorkflowParsers.parseMediaWikiEditTools(rawWikitext, fetchedAtMs = now)
            memoryEditTools[siteKey] = snapshot
            runCatching { editToolsCacheStore.write(siteKey, snapshot) }
            snapshot
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            memoryEditTools[siteKey]
                ?: runCatching { editToolsCacheStore.read(siteKey) }.getOrNull()
                ?: EditorWorkflowParsers.DEFAULT_EDIT_TOOLS_SNAPSHOT
        }
    }

    // --- Wave 3 B3: ExpandTemplates & SMW Debug (`action=smwbrowse`) ---

    suspend fun expandTemplates(
        title: String,
        wikitext: String
    ): ExpandTemplatesResult {
        val params = buildExpandTemplatesParams(title = title, wikitext = wikitext)
        val root = apiClient.postFormJson(params)
        checkApiError(root)
        return EditorWorkflowParsers.parseExpandTemplatesResponse(root)
    }

    suspend fun querySmwSubjectProperties(title: String): List<SmwDebugPropertyEntry> {
        val clean = title.trim().substringBefore('#')
        if (clean.isEmpty()) return emptyList()
        val (subjectName, nsId) = splitSubjectNamespace(clean)
        val browseRoot = try {
            apiClient.getJson(
                params = buildSmwBrowseSubjectParams(subjectName, nsId),
                bypassCache = true
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        val parsed = browseRoot?.let { EditorWorkflowParsers.parseSmwBrowseSubjectResponse(it) }.orEmpty()
        if (parsed.isNotEmpty()) return parsed

        // Graceful fallback to legacy `action=browsebysubject`
        return try {
            val legacyRoot = apiClient.getJson(
                params = mapOf("action" to "browsebysubject", "subject" to clean),
                bypassCache = true
            )
            EditorWorkflowParsers.parseSmwBrowseSubjectResponse(legacyRoot)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun searchSmwCatalog(
        browseType: String,
        keyword: String,
        limit: Int = 30
    ): List<SmwDebugPropertyEntry> {
        val root = try {
            apiClient.getJson(
                params = buildSmwBrowseCatalogParams(browseType, keyword, limit),
                bypassCache = false
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
        val parsed = root?.let { EditorWorkflowParsers.parseSmwBrowseCatalogResponse(it) }.orEmpty()
        if (parsed.isNotEmpty() || browseType != "category") {
            return parsed
        }
        // Fallback for sites whose SMW version omits `browse=category`: use standard `list=allcategories`
        return try {
            val fallbackRoot = apiClient.getJson(
                params = buildMap {
                    put("action", "query")
                    put("list", "allcategories")
                    if (keyword.isNotBlank()) put("acprefix", keyword.trim())
                    put("acprop", "size")
                    put("aclimit", limit.coerceIn(1, 50).toString())
                }
            )
            EditorWorkflowParsers.parseSmwBrowseCatalogResponse(fallbackRoot)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    // --- Wave 3 B4: Pre-submit Blacklist Risk Check & In-place Image Upload ---

    /**
     * Lightweight pre-submit check against `action=spamblacklist` (for newly added external URLs)
     * and `action=titleblacklist` (when creating a new page).
     *
     * Any network error or unsupported site module degrades gracefully and allows normal editing.
     */
    suspend fun runPreSubmitRiskCheck(
        title: String,
        originalWikitext: String,
        currentWikitext: String,
        isNewPage: Boolean
    ): PreSubmitRiskCheckResult {
        val addedUrls = EditorWorkflowParsers.extractAddedExternalUrls(originalWikitext, currentWikitext)
        val spamMatches = if (addedUrls.isNotEmpty()) {
            try {
                val root = apiClient.getJson(
                    params = buildSpamBlacklistParams(addedUrls),
                    bypassCache = true,
                    readTimeoutSeconds = 8L
                )
                if (root["error"] == null) {
                    val res = EditorWorkflowParsers.parseSpamBlacklistResponse(root)
                    if (res.isBlacklisted) res.matchedUrls else emptyList()
                } else {
                    emptyList()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                emptyList()
            }
        } else {
            emptyList()
        }

        val titleRes = if (isNewPage && title.isNotBlank()) {
            try {
                val root = apiClient.getJson(
                    params = buildTitleBlacklistParams(title),
                    bypassCache = true,
                    readTimeoutSeconds = 8L
                )
                if (root["error"] == null) {
                    EditorWorkflowParsers.parseTitleBlacklistResponse(root)
                } else {
                    TitleBlacklistCheckResult(isBlacklisted = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                TitleBlacklistCheckResult(isBlacklisted = false)
            }
        } else {
            TitleBlacklistCheckResult(isBlacklisted = false)
        }

        return PreSubmitRiskCheckResult(
            spamBlockedUrls = spamMatches,
            titleBlockedReason = if (titleRes.isBlacklisted) titleRes.reason else null,
            titleBlockedRule = if (titleRes.isBlacklisted) titleRes.matchedRule.ifBlank { null } else null
        )
    }

    /**
     * Uploads a local image via multipart `POST action=upload&ignorewarnings=0&formatversion=2`
     * with automatic CSRF token acquisition & single silent `badtoken` refresh.
     */
    suspend fun uploadImage(
        filename: String,
        comment: String,
        descriptionText: String,
        mimeType: String,
        fileBytes: ByteArray,
        ignoreWarnings: Boolean = false
    ): EditorUploadOutcome {
        val cleanFilename = filename.trim()
        if (cleanFilename.isEmpty()) {
            return EditorUploadOutcome.Failure("empty_filename", "请填写目标文件名")
        }
        if (fileBytes.isEmpty()) {
            return EditorUploadOutcome.Failure("empty_file", "所选图片文件为空")
        }
        return try {
            authRepository.executeWithCsrfRetry(requireAuthenticated = true) { csrfToken ->
                val fields = buildUploadFields(
                    filename = cleanFilename,
                    comment = comment,
                    descriptionText = descriptionText,
                    ignoreWarnings = ignoreWarnings,
                    token = csrfToken
                )
                val root = apiClient.postMultipartJson(
                    fields = fields,
                    fileFieldName = "file",
                    fileName = cleanFilename,
                    mimeType = mimeType.ifBlank { "image/jpeg" },
                    fileBytes = fileBytes
                )
                EditorWorkflowParsers.parseUploadResponse(root, fallbackFilename = cleanFilename)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: MediaWikiApiException) {
            when {
                e.code.equals("notloggedin", ignoreCase = true) ||
                    e.code.equals("assertuserfailed", ignoreCase = true) ->
                    EditorUploadOutcome.Failure(
                        code = e.code,
                        message = "当前登录态已过期，请先重新登录 THBWiki 账号后再上传图片。"
                    )
                else -> {
                    val friendly = NetworkErrorFormatter.format(e, "上传图片")
                    EditorUploadOutcome.Failure(code = e.code, message = friendly.toCompactMessage())
                }
            }
        } catch (e: Throwable) {
            val friendly = NetworkErrorFormatter.format(e, "上传图片")
            EditorUploadOutcome.Failure(code = null, message = friendly.toCompactMessage())
        }
    }

    companion object {
        private const val EDIT_TOOLS_TTL_MS = 24L * 60L * 60L * 1000L

        fun buildServerCompareParams(
            title: String,
            originalText: String,
            currentText: String,
            fromRevId: Long = 0L,
            section: String? = null,
            isNewPage: Boolean = false
        ): Map<String, String> {
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "词条标题不能为空" }
            val hasSection = !section.isNullOrBlank()
            return buildMap {
                put("action", "compare")
                if (hasSection || isNewPage) {
                    put("fromtitle", cleanTitle)
                    put("fromslots", "main")
                    put("fromtext-main", originalText)
                    put("frompst", "1")
                } else if (fromRevId > 0L) {
                    put("fromrev", fromRevId.toString())
                } else {
                    put("fromtitle", cleanTitle)
                }
                put("totitle", cleanTitle)
                put("toslots", "main")
                put("totext-main", currentText)
                put("topst", "1")
                put("prop", "diff|ids")
            }
        }

        fun parseServerCompareResponse(root: JsonObject): ServerCompareDiffResult {
            val compareObj = root["compare"] as? JsonObject
                ?: return ServerCompareDiffResult(
                    hunks = emptyList(),
                    addedCount = 0,
                    removedCount = 0,
                    isEmpty = true
                )
            val bodyHtml = (compareObj["body"] as? JsonPrimitive)?.contentOrNull
                ?: (compareObj["*"] as? JsonPrimitive)?.contentOrNull
                ?: ""
            val fromRevId = (compareObj["fromrevid"] as? JsonPrimitive)?.longOrNull ?: 0L
            val hunks = UserProfileExtraApi.parseCompareDiffBody(bodyHtml)
            var added = 0
            var removed = 0
            for (hunk in hunks) {
                for (line in hunk.lines) {
                    when (line.kind) {
                        RevisionDiffLineKind.ADDED -> added++
                        RevisionDiffLineKind.DELETED -> removed++
                        RevisionDiffLineKind.CONTEXT -> Unit
                    }
                }
            }
            return ServerCompareDiffResult(
                hunks = hunks,
                addedCount = added,
                removedCount = removed,
                fromRevId = fromRevId,
                isEmpty = hunks.isEmpty()
            )
        }

        fun buildConflictCheckParams(title: String): Map<String, String> {
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "词条标题不能为空" }
            return mapOf(
                "action" to "query",
                "titles" to cleanTitle,
                "prop" to "revisions",
                "rvprop" to "ids|timestamp|user|comment",
                "rvlimit" to "1",
                "redirects" to "1"
            )
        }

        fun parseConflictCheckResponse(
            root: JsonObject,
            baseRevId: Long
        ): EditConflictPrecheckResult {
            val pages = (root["query"] as? JsonObject)?.get("pages") as? JsonArray
            val pageObj = pages?.firstOrNull() as? JsonObject
                ?: return EditConflictPrecheckResult(
                    hasConflict = false,
                    baseRevId = baseRevId,
                    latestRevId = baseRevId
                )
            val isMissing = (pageObj["missing"] as? JsonPrimitive)?.booleanOrNull == true
            if (isMissing) {
                return EditConflictPrecheckResult(
                    hasConflict = false,
                    baseRevId = baseRevId,
                    latestRevId = 0L
                )
            }
            val revObj = (pageObj["revisions"] as? JsonArray)?.firstOrNull() as? JsonObject
                ?: return EditConflictPrecheckResult(
                    hasConflict = false,
                    baseRevId = baseRevId,
                    latestRevId = baseRevId
                )
            val latestRevId = (revObj["revid"] as? JsonPrimitive)?.longOrNull ?: baseRevId
            val editor = (revObj["user"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val timestamp = (revObj["timestamp"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val comment = (revObj["comment"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val hasConflict = baseRevId > 0L && latestRevId > 0L && latestRevId != baseRevId
            return EditConflictPrecheckResult(
                hasConflict = hasConflict,
                baseRevId = baseRevId,
                latestRevId = latestRevId,
                latestEditor = editor,
                latestTimestampIso = timestamp,
                latestComment = comment
            )
        }

        fun buildStashEditParams(
            title: String,
            text: String,
            summary: String,
            baseRevId: Long,
            section: String? = null,
            token: String
        ): Map<String, String> {
            val cleanTitle = title.trim()
            require(cleanTitle.isNotEmpty()) { "词条标题不能为空" }
            require(token.isNotBlank()) { "缺少安全令牌（csrf）" }
            return buildMap {
                put("action", "stashedit")
                put("title", cleanTitle)
                put("text", text)
                put("summary", summary.trim())
                put("contentmodel", "wikitext")
                put("contentformat", "text/x-wiki")
                if (baseRevId > 0L) {
                    put("baserevid", baseRevId.toString())
                }
                section?.trim()?.takeIf { it.isNotEmpty() }?.let { sec ->
                    put("section", sec)
                }
                put("token", token)
            }
        }

        fun parseStashEditResponse(root: JsonObject): StashEditPrewarmResult? {
            val stashObj = root["stashedit"] as? JsonObject ?: return null
            val status = (stashObj["status"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            val hash = (stashObj["texthash"] as? JsonPrimitive)?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
            return StashEditPrewarmResult(
                status = status.ifBlank { "unknown" },
                stashedTextHash = hash
            )
        }

        fun buildPagePermissionParams(title: String): Map<String, String> = mapOf(
            "action" to "query",
            "prop" to "info",
            "inprop" to "protection|watched",
            "titles" to title.trim(),
            "redirects" to "1"
        )

        fun buildUserRecentSummariesParams(username: String, limit: Int = 20): Map<String, String> = mapOf(
            "action" to "query",
            "list" to "usercontribs",
            "ucuser" to username.trim(),
            "uclimit" to limit.coerceIn(1, 50).toString(),
            "ucprop" to "comment"
        )

        fun buildEditToolsFetchParams(): Map<String, String> = mapOf(
            "action" to "query",
            "prop" to "revisions",
            "titles" to "MediaWiki:Edittools",
            "rvprop" to "content",
            "rvslots" to "main"
        )

        fun buildExpandTemplatesParams(title: String, wikitext: String): Map<String, String> = mapOf(
            "action" to "expandtemplates",
            "title" to title.trim().ifBlank { "沙盒" },
            "text" to wikitext,
            "prop" to "wikitext"
        )

        fun buildSmwBrowseSubjectParams(subjectName: String, namespaceId: Int): Map<String, String> {
            val paramsJson = buildJsonObject {
                put("subject", JsonPrimitive(subjectName))
                put("ns", JsonPrimitive(namespaceId))
            }.toString()
            return mapOf(
                "action" to "smwbrowse",
                "browse" to "subject",
                "params" to paramsJson
            )
        }

        fun buildSmwBrowseCatalogParams(
            browseType: String,
            keyword: String,
            limit: Int = 30
        ): Map<String, String> {
            val paramsJson = buildJsonObject {
                put("search", JsonPrimitive(keyword.trim()))
                put("limit", JsonPrimitive(limit.coerceIn(1, 60)))
            }.toString()
            return mapOf(
                "action" to "smwbrowse",
                "browse" to browseType,
                "params" to paramsJson
            )
        }

        fun buildSpamBlacklistParams(urls: List<String>): Map<String, String> = mapOf(
            "action" to "spamblacklist",
            "url" to urls.joinToString("|")
        )

        fun buildTitleBlacklistParams(title: String): Map<String, String> = mapOf(
            "action" to "titleblacklist",
            "tbtitle" to title.trim(),
            "tbaction" to "create",
            "tbnooverride" to "1"
        )

        fun buildUploadFields(
            filename: String,
            comment: String,
            descriptionText: String,
            ignoreWarnings: Boolean,
            token: String
        ): Map<String, String> = buildMap {
            put("action", "upload")
            put("filename", filename.trim())
            put("comment", comment.trim())
            if (descriptionText.isNotBlank()) {
                put("text", descriptionText.trim())
            }
            put("ignorewarnings", if (ignoreWarnings) "1" else "0")
            put("assert", "user")
            put("token", token)
        }

        internal fun splitSubjectNamespace(title: String): Pair<String, Int> {
            val prefixMap = listOf(
                "文件:" to 6,
                "File:" to 6,
                "模板:" to 10,
                "Template:" to 10,
                "分类:" to 14,
                "Category:" to 14,
                "属性:" to 102,
                "Property:" to 102,
                "附带文档:" to 506,
                "游戏对话:" to 508,
                "歌词:" to 512
            )
            for ((prefix, ns) in prefixMap) {
                if (title.startsWith(prefix, ignoreCase = true)) {
                    return title.substring(prefix.length).trim() to ns
                }
            }
            return title to 0
        }

        internal fun checkApiError(root: JsonObject) {
            val err = root["error"]?.jsonObject ?: return
            val code = err["code"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val info = err["info"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            throw MediaWikiApiException(
                code = code.ifBlank { "api_error" },
                info = info.ifBlank { "服务器返回未知错误" }
            )
        }
    }
}
