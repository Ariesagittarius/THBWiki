package cc.thbwiki.reader.data.special

import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.RevisionDiffData
import cc.thbwiki.reader.data.model.RevisionDiffLineKind
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.IOException

/**
 * Domain resolver for `特殊:差异` (`Special:Diff`) and `特殊:固定链接` (`Special:PermanentLink`).
 *
 * Reuses the app's existing diff HTML parser ([UserProfileExtraApi.parseCompareDiffBody]) and
 * wikitext fallback engine ([UserProfileExtraApi.fetchRevisionDiff]) while enriching both sides
 * of a comparison with complete author, timestamp, byte size, and edit summary metadata.
 */
class SpecialRevisionResolver(
    private val apiClient: ThbWikiApiClient,
    private val extraApi: UserProfileExtraApi
) {

    /**
     * Resolves any supported `Special:Diff` combination:
     * - Two explicit revisions (`fromRevId` + `toRevId`)
     * - One revision + relative mode (`prev`, `next`, `cur`)
     * - Single revision (defaults to `torelative=prev`, cleanly falling back to full-added diff
     *   when the revision is the initial creation of a page).
     */
    suspend fun resolveDiff(request: SpecialDiffRequest): SpecialDiffResult {
        val fromId = request.fromRevId?.takeIf { it > 0L }
        val toId = request.toRevId?.takeIf { it > 0L }
        require(fromId != null || toId != null) { "请提供有效的修订版本号" }

        val params = buildCompareParams(request)
        val compareAttempt = runCatching {
            val root = apiClient.getJson(params)
            checkApiError(root)
            val parsed = withContext(Dispatchers.Default) {
                parseCompareJson(root)
            }

            // Initial page creation: MediaWiki returns empty/absent fromrevid
            val isInitialRevision = parsed.fromSide == null || parsed.fromSide.revId <= 0L
            if (isInitialRevision && parsed.toSide.revId > 0L) {
                val newPageDiff = runCatching {
                    extraApi.fetchRevisionDiff(
                        revId = parsed.toSide.revId,
                        parentId = 0L,
                        title = parsed.toSide.title,
                        isNewPage = true
                    )
                }.getOrNull()
                if (newPageDiff != null) {
                    return@runCatching parsed.copy(
                        diff = newPageDiff.copy(
                            user = newPageDiff.user.ifBlank { parsed.toSide.user },
                            timestampIso = newPageDiff.timestampIso.ifBlank { parsed.toSide.timestampIso },
                            comment = newPageDiff.comment.ifBlank { parsed.toSide.comment }
                        )
                    )
                }
            }

            // Local Wikitext diff fallback if server omitted diff HTML despite byte change
            val fromRev = parsed.fromSide?.revId ?: 0L
            val toRev = parsed.toSide.revId
            val sizeChanged = parsed.diff.fromSize != null &&
                parsed.diff.toSize != null &&
                parsed.diff.fromSize != parsed.diff.toSize
            if (parsed.diff.isEmptyDiff && fromRev > 0L && toRev > 0L && sizeChanged) {
                val fallback = runCatching {
                    extraApi.fetchRevisionDiff(
                        revId = toRev,
                        parentId = fromRev,
                        title = parsed.toSide.title,
                        isNewPage = false
                    )
                }.getOrNull()
                if (fallback != null && !fallback.isEmptyDiff) {
                    return@runCatching parsed.copy(diff = fallback)
                }
            }

            parsed
        }

        return compareAttempt.getOrElse { err ->
            if (err is CancellationException) throw err
            // When comparing an initial revision against `prev`, some MediaWiki builds return an error
            // (e.g. `missingrev` or empty compare). Check if the single target revId actually exists as a new page.
            val singleRevId = when {
                fromId != null && toId == null && (request.relative == null || request.relative == DiffRelativeMode.PREV) -> fromId
                fromId == null && toId != null -> toId
                else -> null
            }
            if (singleRevId != null) {
                val permalink = runCatching { resolvePermalink(singleRevId) }.getOrNull()
                if (permalink != null && permalink.snapshot.parentId <= 0L) {
                    val newPageDiff = extraApi.fetchRevisionDiff(
                        revId = singleRevId,
                        parentId = 0L,
                        title = permalink.canonicalTitle,
                        isNewPage = true
                    )
                    val toSide = DiffSideMetadata(
                        revId = permalink.snapshot.revId,
                        pageId = permalink.pageId,
                        namespace = permalink.snapshot.namespace,
                        title = permalink.canonicalTitle,
                        user = permalink.snapshot.user,
                        userId = permalink.snapshot.userId,
                        timestampIso = permalink.snapshot.timestampIso,
                        sizeBytes = permalink.snapshot.sizeBytes,
                        comment = permalink.snapshot.comment
                    )
                    return SpecialDiffResult(
                        fromSide = null,
                        toSide = toSide,
                        diff = newPageDiff,
                        isCrossPage = false
                    )
                }
            }
            throw mapFriendlyRevisionError(err)
        }
    }

    /**
     * Resolves a single `revid` via `action=query&revids=<revId>&prop=revisions|info` for
     * `特殊:固定链接/<revId>`, returning canonical title, latest revid status, and a complete
     * [ArticleRevisionSnapshot] ready for native `ArticleScreen` snapshot rendering.
     */
    suspend fun resolvePermalink(revId: Long): ResolvedPermalink {
        require(revId > 0L) { "请输入有效的正整数修订号" }
        val root = try {
            apiClient.getJson(
                mapOf(
                    "action" to "query",
                    "revids" to revId.toString(),
                    "prop" to "revisions|info",
                    "rvprop" to "ids|timestamp|flags|user|userid|size|comment|parsedcomment|tags"
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            throw mapFriendlyRevisionError(e)
        }
        checkApiError(root)
        return parsePermalinkJson(root, requestedRevId = revId)
    }

    private fun checkApiError(root: JsonObject) {
        val err = root["error"]?.jsonObject ?: return
        val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
        throw MediaWikiApiException(
            code = code.ifBlank { "api_error" },
            info = info.ifBlank { "MediaWiki API 返回错误" }
        )
    }

    private fun mapFriendlyRevisionError(err: Throwable): Throwable {
        if (err is MediaWikiApiException) {
            val friendly = when (err.code.lowercase()) {
                "nosuchrevid", "missingrev" -> "未找到指定的修订版本，可能编号不存在或已被删除。"
                "permissiondenied", "readapidenied" -> "没有权限查看该修订版本的内容。"
                "invalidparammix" -> "修订对比参数组合无效，请检查版本号。"
                else -> return err
            }
            return MediaWikiApiException(code = err.code, info = friendly)
        }
        return err
    }

    companion object {

        fun buildCompareParams(request: SpecialDiffRequest): Map<String, String> {
            val fromId = request.fromRevId?.takeIf { it > 0L }
            val toId = request.toRevId?.takeIf { it > 0L }
            val params = linkedMapOf(
                "action" to "compare",
                "prop" to "diff|ids|title|user|comment|size|timestamp"
            )
            when {
                fromId != null && toId != null -> {
                    params["fromrev"] = fromId.toString()
                    params["torev"] = toId.toString()
                }
                fromId != null -> {
                    params["fromrev"] = fromId.toString()
                    params["torelative"] = (request.relative ?: DiffRelativeMode.PREV).apiValue
                }
                toId != null -> {
                    params["fromrev"] = toId.toString()
                    params["torelative"] = (request.relative ?: DiffRelativeMode.PREV).apiValue
                }
            }
            return params
        }

        /**
         * Pure JVM-testable parser for MediaWiki `action=compare` JSON (`formatversion=2`).
         */
        fun parseCompareJson(root: JsonObject): SpecialDiffResult {
            val compareObj = root["compare"]?.jsonObject
                ?: throw IOException("未返回修订对比数据")

            val fromRevId = compareObj["fromrevid"]?.jsonPrimitive?.longOrNull ?: 0L
            val toRevId = compareObj["torevid"]?.jsonPrimitive?.longOrNull ?: 0L
            if (toRevId <= 0L && fromRevId <= 0L) {
                throw IOException("修订对比结果缺少有效的修订号")
            }

            val fromTitle = compareObj["fromtitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val toTitle = compareObj["totitle"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val effectiveTitle = toTitle.ifBlank { fromTitle }

            val fromCommentRaw = compareObj["fromcomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val fromParsedComment = compareObj["fromparsedcomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val toCommentRaw = compareObj["tocomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val toParsedComment = compareObj["toparsedcomment"]?.jsonPrimitive?.contentOrNull.orEmpty()

            val fromSize = compareObj["fromsize"]?.jsonPrimitive?.intOrNull
            val toSize = compareObj["tosize"]?.jsonPrimitive?.intOrNull

            val fromSide = if (fromRevId > 0L) {
                DiffSideMetadata(
                    revId = fromRevId,
                    pageId = compareObj["fromid"]?.jsonPrimitive?.intOrNull ?: 0,
                    namespace = compareObj["fromns"]?.jsonPrimitive?.intOrNull ?: 0,
                    title = fromTitle.ifBlank { effectiveTitle },
                    user = compareObj["fromuser"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    userId = compareObj["fromuserid"]?.jsonPrimitive?.intOrNull ?: 0,
                    timestampIso = compareObj["fromtimestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    sizeBytes = fromSize,
                    comment = fromCommentRaw.ifBlank { WikiRevisionFormatters.extractPlainSummary(fromParsedComment) }
                )
            } else {
                null
            }

            val effectiveToRevId = if (toRevId > 0L) toRevId else fromRevId
            val toSide = DiffSideMetadata(
                revId = effectiveToRevId,
                pageId = compareObj["toid"]?.jsonPrimitive?.intOrNull ?: fromSide?.pageId ?: 0,
                namespace = compareObj["tons"]?.jsonPrimitive?.intOrNull ?: fromSide?.namespace ?: 0,
                title = effectiveTitle,
                user = compareObj["touser"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                userId = compareObj["touserid"]?.jsonPrimitive?.intOrNull ?: 0,
                timestampIso = compareObj["totimestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                sizeBytes = toSize,
                comment = toCommentRaw.ifBlank { WikiRevisionFormatters.extractPlainSummary(toParsedComment) }
            )

            val bodyHtml = compareObj["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val hunks = UserProfileExtraApi.parseCompareDiffBody(bodyHtml)
            var addedLines = 0
            var deletedLines = 0
            for (hunk in hunks) {
                for (line in hunk.lines) {
                    when (line.kind) {
                        RevisionDiffLineKind.ADDED -> addedLines++
                        RevisionDiffLineKind.DELETED -> deletedLines++
                        RevisionDiffLineKind.CONTEXT -> Unit
                    }
                }
            }

            val sizeDiff = when {
                fromSize != null && toSize != null -> toSize - fromSize
                fromSide == null && toSize != null -> toSize
                else -> null
            }

            val diffData = RevisionDiffData(
                title = effectiveTitle,
                revId = toSide.revId,
                parentId = fromSide?.revId ?: 0L,
                user = toSide.user,
                timestampIso = toSide.timestampIso,
                comment = toSide.comment,
                fromSize = fromSize,
                toSize = toSize,
                sizeDiff = sizeDiff,
                isNewPage = fromSide == null,
                isEmptyDiff = hunks.isEmpty(),
                hunks = hunks,
                addedLineCount = addedLines,
                deletedLineCount = deletedLines
            )

            val isCrossPage = fromSide != null &&
                fromSide.title.isNotBlank() &&
                toSide.title.isNotBlank() &&
                !fromSide.title.equals(toSide.title, ignoreCase = true)

            return SpecialDiffResult(
                fromSide = fromSide,
                toSide = toSide,
                diff = diffData,
                isCrossPage = isCrossPage
            )
        }

        /**
         * Pure JVM-testable parser for `action=query&revids=...&prop=revisions|info`.
         */
        fun parsePermalinkJson(root: JsonObject, requestedRevId: Long): ResolvedPermalink {
            val queryObj = root["query"]?.jsonObject
                ?: throw IOException("固定链接查询结果为空")
            val badRevs = queryObj["badrevids"]
            val pages = queryObj["pages"] as? JsonArray
            val pageObj = pages?.firstOrNull() as? JsonObject
            if (pageObj == null) {
                if (badRevs != null) {
                    throw MediaWikiApiException(
                        code = "nosuchrevid",
                        info = "未找到修订版本 #$requestedRevId，可能已被删除或编号不存在。"
                    )
                }
                throw IOException("未找到修订版本 #$requestedRevId 对应的词条")
            }

            val isMissing = pageObj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
                pageObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isMissing) {
                throw MediaWikiApiException(
                    code = "missingtitle",
                    info = "修订版本 #$requestedRevId 所属词条不存在或已被删除。"
                )
            }

            val title = pageObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank()) {
                throw IOException("无法解析修订版本 #$requestedRevId 对应的词条标题")
            }
            val pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0
            val ns = pageObj["ns"]?.jsonPrimitive?.intOrNull ?: 0
            val latestRevId = pageObj["lastrevid"]?.jsonPrimitive?.longOrNull

            val revObj = (pageObj["revisions"] as? JsonArray)?.firstOrNull() as? JsonObject
                ?: throw MediaWikiApiException(
                    code = "nosuchrevid",
                    info = "无法访问修订版本 #$requestedRevId 的元数据。"
                )

            val resolvedRevId = revObj["revid"]?.jsonPrimitive?.longOrNull ?: requestedRevId
            val parentId = revObj["parentid"]?.jsonPrimitive?.longOrNull ?: 0L
            val comment = revObj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val parsedComment = revObj["parsedcomment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val tags = (revObj["tags"] as? JsonArray)
                ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()

            val snapshot = ArticleRevisionSnapshot(
                title = title,
                revId = resolvedRevId,
                parentId = parentId,
                namespace = ns,
                user = revObj["user"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                userId = revObj["userid"]?.jsonPrimitive?.intOrNull ?: 0,
                timestampIso = revObj["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                comment = comment.ifBlank { WikiRevisionFormatters.extractPlainSummary(parsedComment) },
                sizeBytes = revObj["size"]?.jsonPrimitive?.intOrNull,
                sizeDiff = null,
                isMinor = revObj["minor"]?.jsonPrimitive?.booleanOrNull == true ||
                    revObj["minor"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true),
                isNewPage = parentId <= 0L,
                tags = tags
            )

            return ResolvedPermalink(
                snapshot = snapshot,
                canonicalTitle = title,
                pageId = pageId,
                latestRevId = latestRevId,
                isLatest = latestRevId != null && latestRevId == resolvedRevId
            )
        }
    }
}
