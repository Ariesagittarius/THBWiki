package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.settings.ContentRatingLevel
import cc.thbwiki.reader.data.settings.ThbContentRatingHtmlPreprocessor
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.util.Locale

/**
 * Target entity kinds supported by MediaWiki `特殊:重定向` (`Special:Redirect`).
 */
enum class SpecialRedirectType(
    val apiToken: String,
    val label: String,
    val placeholder: String
) {
    PAGE("page", "页面 ID", "输入正整数页面 ID（如 1）"),
    REVISION("revision", "修订号", "输入正整数修订号（如 991279）"),
    USER("user", "用户 ID", "输入正整数用户 ID（如 1）"),
    FILE("file", "文件名", "输入文件名（如 Th095ex-4攻略1.jpg）");

    companion object {
        fun fromToken(raw: String?): SpecialRedirectType? {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "page", "pageid", "curid", "页面", "頁面", "词条", "詞條" -> PAGE
                "revision", "rev", "revid", "oldid", "修订", "修訂", "版本" -> REVISION
                "user", "userid", "用户", "用戶", "使用者" -> USER
                "file", "image", "filepath", "文件", "檔案", "档案", "图片", "圖像" -> FILE
                else -> null
            }
        }
    }
}

/**
 * Resolved file metadata shared by `特殊:文件路径` (`Special:FilePath`) and
 * `特殊:重定向/file/<name>`.
 */
@Immutable
data class ResolvedFilePathInfo(
    val canonicalTitle: String,
    val fileName: String,
    val pageId: Int = 0,
    val url: String = "",
    val thumbUrl: String? = null,
    val descriptionUrl: String = "",
    val mime: String = "",
    val mediaType: String = "",
    val sizeBytes: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
    val user: String = "",
    val timestampIso: String = "",
    val comment: String = "",
    val contentRating: ContentRatingLevel = ContentRatingLevel.NONE
) {
    val isImage: Boolean
        get() = mime.startsWith("image/", ignoreCase = true) ||
            mediaType.equals("BITMAP", ignoreCase = true) ||
            mediaType.equals("DRAWING", ignoreCase = true)

    val previewUrl: String
        get() = thumbUrl?.takeIf { it.isNotBlank() } ?: url
}

/**
 * Resolved native destination produced by [SpecialRedirectResolver.resolveRedirect].
 */
sealed interface ResolvedSpecialRedirect {
    data class Article(
        val title: String,
        val pageId: Int,
        val namespace: Int
    ) : ResolvedSpecialRedirect

    data class Revision(
        val snapshot: ArticleRevisionSnapshot,
        val canonicalTitle: String,
        val isLatest: Boolean
    ) : ResolvedSpecialRedirect

    data class User(
        val username: String,
        val userId: Int,
        val editCount: Int? = null
    ) : ResolvedSpecialRedirect

    data class File(
        val info: ResolvedFilePathInfo
    ) : ResolvedSpecialRedirect
}

/**
 * Background entity resolver for `特殊:重定向` (`Special:Redirect`) and `特殊:文件路径` (`Special:FilePath`).
 *
 * Verified against live `thwiki.cc/api.php` (`formatversion=2`):
 * - `pageids=<id>` -> `query.pages[0].title` (or `missing: true`)
 * - `revids=<id>&prop=revisions|info` -> reused via [SpecialRevisionResolver.resolvePermalink]
 * - `list=users&ususerids=<id>&usprop=editcount|registration|groups` -> `query.users[0].name` (or `missing: true`)
 * - `titles=File:<name>&prop=imageinfo|pageprops&ppprop=content-rating&iiprop=url|size|mime|user|timestamp|mediatype|comment&iiurlwidth=...`
 *
 * All JSON parsers and normalizers live in [Companion] as pure JVM-testable functions.
 */
class SpecialRedirectResolver(
    private val apiClient: ThbWikiApiClient,
    private val revisionResolver: SpecialRevisionResolver
) {

    suspend fun resolveRedirect(
        type: SpecialRedirectType,
        rawValue: String
    ): ResolvedSpecialRedirect {
        val clean = rawValue.trim()
        require(clean.isNotEmpty()) { "请输入需要解析的${type.label}" }

        return when (type) {
            SpecialRedirectType.PAGE -> {
                val pageId = clean.toIntOrNull()?.takeIf { it > 0 }
                    ?: throw IllegalArgumentException("页面 ID 必须为正整数")
                val root = executeQuery(buildPageIdParams(pageId))
                parsePageIdJson(root, requestedPageId = pageId)
            }

            SpecialRedirectType.REVISION -> {
                val revId = clean.toLongOrNull()?.takeIf { it > 0L }
                    ?: throw IllegalArgumentException("修订号必须为正整数")
                val resolved = revisionResolver.resolvePermalink(revId)
                ResolvedSpecialRedirect.Revision(
                    snapshot = resolved.snapshot,
                    canonicalTitle = resolved.canonicalTitle,
                    isLatest = resolved.isLatest
                )
            }

            SpecialRedirectType.USER -> {
                val userId = clean.toIntOrNull()?.takeIf { it > 0 }
                    ?: throw IllegalArgumentException("用户 ID 必须为正整数")
                val root = executeQuery(buildUserIdParams(userId))
                parseUserIdJson(root, requestedUserId = userId)
            }

            SpecialRedirectType.FILE -> {
                val info = resolveFilePath(rawFileName = clean)
                ResolvedSpecialRedirect.File(info)
            }
        }
    }

    suspend fun resolveFilePath(
        rawFileName: String,
        thumbWidthPx: Int? = 960
    ): ResolvedFilePathInfo {
        val cleanName = normalizeFileName(rawFileName)
        require(cleanName.isNotEmpty()) { "请提供有效的文件名" }
        val root = executeQuery(buildFileInfoParams(cleanName, thumbWidthPx))
        return parseFileInfoJson(root, requestedFileName = cleanName)
    }

    private suspend fun executeQuery(params: Map<String, String>): JsonObject {
        val root = try {
            apiClient.getJson(params)
        } catch (e: CancellationException) {
            throw e
        }
        checkApiError(root)
        return root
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

    companion object {
        private val FILE_NAMESPACE_PREFIXES = listOf(
            "文件:",
            "檔案:",
            "档案:",
            "媒体文件:",
            "媒體文件:",
            "File:",
            "Image:",
            "Media:"
        )

        /**
         * Strips redundant localized/canonical file namespace prefixes (e.g. `文件:`, `File:`, `Image:`)
         * and restores underscores to spaces so `titles=File:<name>` resolves cleanly.
         */
        fun normalizeFileName(raw: String): String {
            var cleaned = raw.trim().trimStart('/').replace('_', ' ').trim()
            if (cleaned.isEmpty()) return ""
            var stripped = true
            while (stripped) {
                stripped = false
                for (prefix in FILE_NAMESPACE_PREFIXES) {
                    if (cleaned.startsWith(prefix, ignoreCase = true)) {
                        cleaned = cleaned.substring(prefix.length).trim()
                        stripped = true
                        break
                    }
                }
            }
            return cleaned
        }

        fun buildPageIdParams(pageId: Int): Map<String, String> = linkedMapOf(
            "action" to "query",
            "pageids" to pageId.toString(),
            "redirects" to "1"
        )

        fun buildUserIdParams(userId: Int): Map<String, String> = linkedMapOf(
            "action" to "query",
            "list" to "users",
            "ususerids" to userId.toString(),
            "usprop" to "editcount|registration|groups"
        )

        fun buildFileInfoParams(
            normalizedFileName: String,
            thumbWidthPx: Int? = 960
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("titles", "File:${normalizeFileName(normalizedFileName)}")
            put("prop", "imageinfo|pageprops")
            put("ppprop", "content-rating")
            put("iiprop", "url|size|mime|user|timestamp|mediatype|comment")
            put("redirects", "1")
            val effectiveWidth = thumbWidthPx?.takeIf { it in 64..4096 }
            if (effectiveWidth != null) {
                put("iiurlwidth", effectiveWidth.toString())
            }
        }

        fun parsePageIdJson(
            root: JsonObject,
            requestedPageId: Int
        ): ResolvedSpecialRedirect.Article {
            val pages = root["query"]?.jsonObject?.get("pages") as? JsonArray
            val pageObj = pages?.firstOrNull() as? JsonObject
                ?: throw MediaWikiApiException(
                    code = "missingpageid",
                    info = "未找到页面 ID #$requestedPageId，该页面可能不存在或已被删除。"
                )
            val isMissing = pageObj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
                pageObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val isInvalid = pageObj["invalid"]?.jsonPrimitive?.booleanOrNull == true ||
                pageObj["invalid"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isMissing || isInvalid) {
                throw MediaWikiApiException(
                    code = "missingpageid",
                    info = "未找到页面 ID #$requestedPageId，该页面可能不存在或已被删除。"
                )
            }
            val title = pageObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (title.isBlank()) {
                throw IOException("页面 ID #$requestedPageId 返回的标题为空")
            }
            return ResolvedSpecialRedirect.Article(
                title = title,
                pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: requestedPageId,
                namespace = pageObj["ns"]?.jsonPrimitive?.intOrNull ?: 0
            )
        }

        fun parseUserIdJson(
            root: JsonObject,
            requestedUserId: Int
        ): ResolvedSpecialRedirect.User {
            val users = root["query"]?.jsonObject?.get("users") as? JsonArray
            val userObj = users?.firstOrNull() as? JsonObject
                ?: throw MediaWikiApiException(
                    code = "missinguserid",
                    info = "未找到用户 ID #$requestedUserId 对应的注册账号。"
                )
            val isMissing = userObj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
                userObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val isInvalid = userObj["invalid"]?.jsonPrimitive?.booleanOrNull == true ||
                userObj["invalid"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val name = userObj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (isMissing || isInvalid || name.isBlank()) {
                throw MediaWikiApiException(
                    code = "missinguserid",
                    info = "未找到用户 ID #$requestedUserId 对应的注册账号。"
                )
            }
            return ResolvedSpecialRedirect.User(
                username = name,
                userId = userObj["userid"]?.jsonPrimitive?.intOrNull ?: requestedUserId,
                editCount = userObj["editcount"]?.jsonPrimitive?.intOrNull
            )
        }

        fun parseFileInfoJson(
            root: JsonObject,
            requestedFileName: String
        ): ResolvedFilePathInfo {
            val pages = root["query"]?.jsonObject?.get("pages") as? JsonArray
            val pageObj = pages?.firstOrNull() as? JsonObject
                ?: throw MediaWikiApiException(
                    code = "missingfile",
                    info = "未找到文件「$requestedFileName」，该文件可能尚未上传或已被删除。"
                )
            val isMissing = pageObj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
                pageObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val isInvalid = pageObj["invalid"]?.jsonPrimitive?.booleanOrNull == true ||
                pageObj["invalid"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val imageInfoObj = (pageObj["imageinfo"] as? JsonArray)?.firstOrNull() as? JsonObject
            if ((isMissing && imageInfoObj == null) || isInvalid || imageInfoObj == null) {
                throw MediaWikiApiException(
                    code = "missingfile",
                    info = "未找到文件「$requestedFileName」，该文件可能尚未上传或已被删除。"
                )
            }

            val canonicalTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "文件:${normalizeFileName(requestedFileName)}" }
            val cleanName = normalizeFileName(canonicalTitle).ifBlank { normalizeFileName(requestedFileName) }
            val comment = imageInfoObj["comment"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val ratingProp = pageObj["pageprops"]?.jsonObject
                ?.get("content-rating")?.jsonPrimitive?.contentOrNull
            val rating = ContentRatingLevel.fromToken(ratingProp).takeIf { it.isRestricted }
                ?: ThbContentRatingHtmlPreprocessor.extractRatingFromText(comment)

            return ResolvedFilePathInfo(
                canonicalTitle = canonicalTitle,
                fileName = cleanName,
                pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                url = imageInfoObj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                thumbUrl = imageInfoObj["thumburl"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() },
                descriptionUrl = imageInfoObj["descriptionurl"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                mime = imageInfoObj["mime"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                mediaType = imageInfoObj["mediatype"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                sizeBytes = imageInfoObj["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull(),
                width = imageInfoObj["width"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                height = imageInfoObj["height"]?.jsonPrimitive?.intOrNull?.takeIf { it > 0 },
                user = imageInfoObj["user"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                timestampIso = imageInfoObj["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                comment = comment,
                contentRating = rating
            )
        }
    }
}
