package cc.thbwiki.reader.data.special

import cc.thbwiki.reader.data.model.UserGroupTier
import cc.thbwiki.reader.data.model.WikiUserGroupCatalog
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.util.Locale

/**
 * Domain repository for `特殊:统计` (`Special:Statistics`) and `特殊:版本` (`Special:Version`).
 *
 * Uses short-lived in-memory TTL caching so revisiting the screen feels instantaneous while
 * supporting manual pull/button refresh (`forceRefresh = true`).
 */
class SpecialSiteInfoRepository(
    private val apiClient: ThbWikiApiClient
) {
    @Volatile
    private var cachedStatistics: SiteStatisticsData? = null

    @Volatile
    private var cachedVersion: SiteVersionData? = null

    suspend fun fetchStatistics(forceRefresh: Boolean = false): SiteStatisticsData {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cachedStatistics?.takeIf { now - it.fetchedAtMs <= CACHE_TTL_MS }?.let { return it }
        }
        val root = apiClient.getJson(
            params = mapOf(
                "action" to "query",
                "meta" to "siteinfo",
                "siprop" to "statistics|usergroups",
                "sinumberingroup" to "1"
            ),
            bypassCache = forceRefresh
        )
        checkApiError(root)
        val parsed = parseStatisticsJson(root, fetchedAtMs = now)
        cachedStatistics = parsed
        return parsed
    }

    suspend fun fetchVersion(forceRefresh: Boolean = false): SiteVersionData = coroutineScope {
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cachedVersion?.takeIf { now - it.fetchedAtMs <= CACHE_TTL_MS }?.let { return@coroutineScope it }
        }
        val root = apiClient.getJson(
            params = mapOf(
                "action" to "query",
                "meta" to "siteinfo",
                "siprop" to "general|extensions|skins|libraries"
            ),
            bypassCache = forceRefresh
        )
        checkApiError(root)
        val base = parseVersionJson(root, fetchedAtMs = now)

        // Best-effort enrichment: THBWiki exposes `descriptionmsg` for ~85 of 91 extensions
        // without inline `description`. Resolve Chinese descriptions in <= 2 batched `allmessages` calls.
        val missingMsgKeys = base.extensions
            .filter { it.description.isBlank() && it.descriptionMsg.isNotBlank() }
            .map { it.descriptionMsg }
            .distinct()

        val resolvedMessages = if (missingMsgKeys.isNotEmpty()) {
            try {
                missingMsgKeys.chunked(45).map { batch ->
                    async {
                        runCatching {
                            val msgRoot = apiClient.getJson(
                                params = mapOf(
                                    "action" to "query",
                                    "meta" to "allmessages",
                                    "amlang" to ThbWikiApiClient.DEFAULT_API_USELANG,
                                    "ammessages" to batch.joinToString("|")
                                ),
                                bypassCache = false
                            )
                            parseAllMessagesMap(msgRoot)
                        }.getOrDefault(emptyMap())
                    }
                }.awaitAll().fold(HashMap<String, String>()) { acc, map ->
                    acc.putAll(map)
                    acc
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                emptyMap()
            }
        } else {
            emptyMap()
        }

        val enriched = if (resolvedMessages.isEmpty()) {
            base
        } else {
            base.copy(
                extensions = base.extensions.map { ext ->
                    if (ext.description.isNotBlank() || ext.descriptionMsg.isBlank()) {
                        ext
                    } else {
                        val localized = resolvedMessages[ext.descriptionMsg]
                            ?.let(::cleanWikitextSummary)
                            .orEmpty()
                        if (localized.isNotBlank()) ext.copy(description = localized) else ext
                    }
                }
            )
        }
        cachedVersion = enriched
        enriched
    }

    private fun checkApiError(root: JsonObject) {
        val err = root["error"]?.jsonObject ?: return
        val code = err["code"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val info = err["info"]?.jsonPrimitive?.contentOrNull.orEmpty()
        throw MediaWikiApiException(
            code = code.ifBlank { "api_error" },
            info = info.ifBlank { "获取站点信息失败" }
        )
    }

    companion object {
        private const val CACHE_TTL_MS = 5L * 60L * 1000L

        private val IMPLICIT_GROUP_KEYS = setOf("*", "user", "autoconfirmed")
        private val EXTERNAL_LINK_REGEX = Regex("""\[https?://[^\s\]]+\s+([^\]]+)\]""")
        private val BARE_EXT_LINK_REGEX = Regex("""\[https?://[^\s\]]+\]""")
        private val WIKILINK_PIPED_REGEX = Regex("""\[\[(?:[^|\]]*\|)?([^\]]+)\]\]""")
        private val QUOTE_MARKUP_REGEX = Regex("""'{2,5}""")
        private val HTML_TAG_REGEX = Regex("""<[^>]+>""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")

        val EXTENSION_TYPE_ORDER: List<String> = listOf(
            "semantic",
            "parserhook",
            "specialpage",
            "editor",
            "media",
            "antispam",
            "skin",
            "api",
            "betafeatures",
            "mediawiki",
            "other"
        )

        fun localizeExtensionType(rawType: String): String = when (rawType.trim().lowercase(Locale.ROOT)) {
            "semantic" -> "语义维基扩展"
            "parserhook" -> "解析器钩子"
            "specialpage" -> "特殊页面"
            "skin" -> "皮肤"
            "antispam" -> "反垃圾与安全"
            "media" -> "媒体处理"
            "editor" -> "编辑器"
            "betafeatures" -> "测试功能"
            "api" -> "API 扩展"
            "mediawiki" -> "核心集成"
            else -> "其他扩展"
        }

        /**
         * Strips lightweight MediaWiki markup (`[https://... Label]`, `[[Page|Label]]`, `''italic''`)
         * from `Special:Version` author strings and `allmessages` descriptions.
         */
        fun cleanWikitextSummary(raw: String?): String {
            val input = raw?.trim().orEmpty()
            if (input.isEmpty()) return ""
            var text = EXTERNAL_LINK_REGEX.replace(input, "$1")
            text = BARE_EXT_LINK_REGEX.replace(text, "")
            text = WIKILINK_PIPED_REGEX.replace(text, "$1")
            text = QUOTE_MARKUP_REGEX.replace(text, "")
            text = HTML_TAG_REGEX.replace(text, "")
            text = text
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
            return MULTI_SPACE_REGEX.replace(text, " ").trim()
        }

        fun parseStatisticsJson(
            root: JsonObject,
            fetchedAtMs: Long = 0L
        ): SiteStatisticsData {
            val queryObj = root["query"]?.jsonObject ?: return SiteStatisticsData(fetchedAtMs = fetchedAtMs)
            val statsObj = queryObj["statistics"] as? JsonObject
            val groupsArr = queryObj["usergroups"] as? JsonArray

            val groups = groupsArr?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val key = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (key.isEmpty()) return@mapNotNull null
                val (label, tier) = WikiUserGroupCatalog.resolveGroupMeta(key)
                val rights = (obj["rights"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                    .orEmpty()
                val memberCount = obj["number"]?.jsonPrimitive?.intOrNull
                val isImplicit = key.lowercase(Locale.ROOT) in IMPLICIT_GROUP_KEYS
                SiteUserGroupStat(
                    key = key,
                    localizedName = label,
                    memberCount = memberCount,
                    rightsCount = rights.size,
                    tier = tier,
                    sampleRights = rights.take(8),
                    isImplicit = isImplicit
                )
            }?.sortedWith(
                compareBy<SiteUserGroupStat> { it.isImplicit }
                    .thenBy { it.tier.sortOrder }
                    .thenByDescending { it.memberCount ?: -1 }
                    .thenByDescending { it.rightsCount }
            ).orEmpty()

            return SiteStatisticsData(
                pages = statsObj?.get("pages")?.jsonPrimitive?.intOrNull ?: 0,
                articles = statsObj?.get("articles")?.jsonPrimitive?.intOrNull ?: 0,
                edits = statsObj?.get("edits")?.jsonPrimitive?.intOrNull ?: 0,
                images = statsObj?.get("images")?.jsonPrimitive?.intOrNull ?: 0,
                users = statsObj?.get("users")?.jsonPrimitive?.intOrNull ?: 0,
                activeUsers = statsObj?.get("activeusers")?.jsonPrimitive?.intOrNull ?: 0,
                admins = statsObj?.get("admins")?.jsonPrimitive?.intOrNull ?: 0,
                jobs = statsObj?.get("jobs")?.jsonPrimitive?.intOrNull ?: 0,
                articleWords = statsObj?.get("cirrussearch-article-words")?.jsonPrimitive?.longOrNull,
                userGroups = groups,
                fetchedAtMs = fetchedAtMs
            )
        }

        fun parseVersionJson(
            root: JsonObject,
            fetchedAtMs: Long = 0L
        ): SiteVersionData {
            val queryObj = root["query"]?.jsonObject ?: return SiteVersionData(fetchedAtMs = fetchedAtMs)
            val general = queryObj["general"] as? JsonObject

            val skins = (queryObj["skins"] as? JsonArray)?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val code = obj["code"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { code }
                if (code.isBlank()) return@mapNotNull null
                SiteSkinInfo(
                    code = code,
                    name = name,
                    isDefault = obj["default"]?.jsonPrimitive?.booleanOrNull == true,
                    isUnusable = obj["unusable"]?.jsonPrimitive?.booleanOrNull == true
                )
            }?.sortedWith(
                compareByDescending<SiteSkinInfo> { it.isDefault }
                    .thenBy { it.isUnusable }
                    .thenBy { it.name.lowercase(Locale.ROOT) }
            ).orEmpty()

            val extensions = (queryObj["extensions"] as? JsonArray)?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isBlank()) return@mapNotNull null
                val rawType = obj["type"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "other" }
                val normalizedType = rawType.lowercase(Locale.ROOT)
                val author = cleanWikitextSummary(obj["author"]?.jsonPrimitive?.contentOrNull)
                val desc = cleanWikitextSummary(obj["description"]?.jsonPrimitive?.contentOrNull)
                val descMsg = obj["descriptionmsg"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val version = obj["version"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val license = obj["license-name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val vcsVersion = obj["vcs-version"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val vcsDate = obj["vcs-date"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

                SiteExtensionInfo(
                    name = name,
                    typeKey = normalizedType,
                    typeLabel = localizeExtensionType(normalizedType),
                    version = version,
                    author = author,
                    description = desc,
                    descriptionMsg = descMsg,
                    url = url,
                    licenseName = license,
                    vcsVersion = vcsVersion,
                    vcsDateIso = vcsDate
                )
            }?.sortedWith(
                compareBy<SiteExtensionInfo> {
                    val idx = EXTENSION_TYPE_ORDER.indexOf(it.typeKey)
                    if (idx >= 0) idx else EXTENSION_TYPE_ORDER.size
                }.thenBy { it.name.lowercase(Locale.ROOT) }
            ).orEmpty()

            val libraries = (queryObj["libraries"] as? JsonArray)?.mapNotNull { elem ->
                val obj = elem as? JsonObject ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.isBlank()) return@mapNotNull null
                SiteLibraryInfo(
                    name = name,
                    version = obj["version"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                )
            }?.sortedBy { it.name.lowercase(Locale.ROOT) }.orEmpty()

            return SiteVersionData(
                siteName = general?.get("sitename")?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "THBWiki" },
                mainPage = general?.get("mainpage")?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "首页" },
                serverUrl = general?.get("server")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                wikiId = general?.get("wikiid")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                generator = general?.get("generator")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                gitBranch = general?.get("git-branch")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                gitHash = general?.get("git-hash")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                phpVersion = general?.get("phpversion")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                phpSapi = general?.get("phpsapi")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                dbType = general?.get("dbtype")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                dbVersion = general?.get("dbversion")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                language = general?.get("lang")?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "zh" },
                timezone = general?.get("timezone")?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "Asia/Shanghai" },
                maxUploadBytes = general?.get("maxuploadsize")?.jsonPrimitive?.longOrNull ?: 0L,
                maxArticleBytes = general?.get("maxarticlesize")?.jsonPrimitive?.longOrNull ?: 0L,
                categoryCollation = general?.get("categorycollation")?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                skins = skins,
                extensions = extensions,
                libraries = libraries,
                fetchedAtMs = fetchedAtMs
            )
        }

        fun parseAllMessagesMap(root: JsonObject): Map<String, String> {
            val arr = root["query"]?.jsonObject?.get("allmessages") as? JsonArray ?: return emptyMap()
            val map = HashMap<String, String>(arr.size)
            for (elem in arr) {
                val obj = elem as? JsonObject ?: continue
                val missing = obj["missing"]?.jsonPrimitive?.booleanOrNull == true
                if (missing) continue
                val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val content = obj["content"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .ifBlank { obj["*"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty() }
                if (name.isNotEmpty() && content.isNotEmpty()) {
                    map[name] = content
                }
            }
            return map
        }
    }
}
