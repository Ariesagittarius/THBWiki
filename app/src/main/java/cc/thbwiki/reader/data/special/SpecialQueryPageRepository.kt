package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.NumberFormat
import java.util.Locale

/**
 * Semantic metric formatting strategy for each MediaWiki `list=querypage` board.
 */
enum class QueryPageMetricKind {
    LINK_COUNT,
    BYTE_SIZE,
    REVISION_COUNT,
    WANTED_LINK_COUNT,
    DISAMBIGUATION,
    REDIRECT_TARGET,
    LONELY_PAGE,
    CATEGORY_COUNT,
    FILE_USAGE_COUNT,
    CATEGORY_MEMBERS_COUNT,
    TIMESTAMP_DATE,
    MAINTENANCE_TAG
}

/**
 * Declarative descriptor for a single MediaWiki `list=querypage` ranking or maintenance board.
 * Adding a new board requires registering one descriptor entry with zero UI changes.
 */
@Immutable
data class QueryPageDescriptor(
    val id: String,
    val qppage: String,
    val title: String,
    val shortTitle: String,
    val description: String,
    val aliases: Set<String>,
    val metricKind: QueryPageMetricKind,
    val isRedLinkBoard: Boolean = false,
    val isHeavyLiveQuery: Boolean = false,
    val showInPrimaryBar: Boolean = true
)

/**
 * Single row returned by `list=querypage&qppage=<qppage>`.
 */
@Immutable
data class QueryPageRowItem(
    val rank: Int,
    val namespace: Int,
    val title: String,
    val rawValue: String = "",
    val timestampIso: String = "",
    val redirectTargetTitle: String? = null,
    val doubleRedirectFinalTitle: String? = null,
    val formattedMetric: String = "",
    val isRedLink: Boolean = false
)

@Immutable
data class QueryPageResultPage(
    val descriptor: QueryPageDescriptor,
    val items: List<QueryPageRowItem> = emptyList(),
    val nextOffset: Int? = null,
    val isCached: Boolean = false,
    val cachedTimestampIso: String = ""
)

/**
 * Central extensible registry of verified `thwiki.cc` `list=querypage` boards.
 */
object QueryPageRegistry {

    val MOST_LINKED = QueryPageDescriptor(
        id = "mostlinked",
        qppage = "Mostlinked",
        title = "最多链接页面",
        shortTitle = "最多链入",
        description = "全站被内部链接引用次数最多的核心词条排行",
        aliases = setOf("最多链接页面", "最多連結頁面", "mostlinked", "mostlinkedpages"),
        metricKind = QueryPageMetricKind.LINK_COUNT,
        isHeavyLiveQuery = true
    )

    val LONG_PAGES = QueryPageDescriptor(
        id = "longpages",
        qppage = "Longpages",
        title = "最长页面",
        shortTitle = "最长页面",
        description = "正文源码字节体积最大的深度长文词条排行",
        aliases = setOf("长页面", "長頁面", "最长页面", "最長頁面", "longpages"),
        metricKind = QueryPageMetricKind.BYTE_SIZE
    )

    val MOST_REVISIONS = QueryPageDescriptor(
        id = "mostrevisions",
        qppage = "Mostrevisions",
        title = "最多修订页面",
        shortTitle = "最多修订",
        description = "历史上累计编辑修订次数最频繁的活跃页面排行",
        aliases = setOf("最多修订页面", "最多修訂頁面", "mostrevisions"),
        metricKind = QueryPageMetricKind.REVISION_COUNT
    )

    val WANTED_PAGES = QueryPageDescriptor(
        id = "wantedpages",
        qppage = "Wantedpages",
        title = "需要的页面",
        shortTitle = "待撰页面",
        description = "被站内多处红链提及但尚未创建的待撰词条榜单",
        aliases = setOf("需要的页面", "需要的頁面", "待撰页面", "待撰頁面", "受损链接", "wantedpages", "brokenlinks"),
        metricKind = QueryPageMetricKind.WANTED_LINK_COUNT,
        isRedLinkBoard = true
    )

    val DISAMBIGUATION_PAGES = QueryPageDescriptor(
        id = "disambiguationpages",
        qppage = "DisambiguationPages",
        title = "消歧义页面",
        shortTitle = "消歧义页",
        description = "全站用于区分同名概念、角色或作品的消歧义目录",
        aliases = setOf("消歧义页面", "消歧義頁面", "disambiguationpages"),
        metricKind = QueryPageMetricKind.DISAMBIGUATION
    )

    val LIST_REDIRECTS = QueryPageDescriptor(
        id = "listredirects",
        qppage = "Listredirects",
        title = "重定向页列表",
        shortTitle = "重定向页",
        description = "全站重定向别名及其指向目标词条清单",
        aliases = setOf("重定向页列表", "重定向列表", "重新導向清單", "listredirects"),
        metricKind = QueryPageMetricKind.REDIRECT_TARGET
    )

    val SHORT_PAGES = QueryPageDescriptor(
        id = "shortpages",
        qppage = "Shortpages",
        title = "最短页面",
        shortTitle = "最短页面",
        description = "正文内容最短小、可能需要扩充维护的页面",
        aliases = setOf("短页面", "短頁面", "最短页面", "最短頁面", "shortpages"),
        metricKind = QueryPageMetricKind.BYTE_SIZE
    )

    val LONELY_PAGES = QueryPageDescriptor(
        id = "lonelypages",
        qppage = "Lonelypages",
        title = "孤立页面",
        shortTitle = "孤立页面",
        description = "当前没有任何其他站内页面链入的孤立词条",
        aliases = setOf("孤立页面", "孤立頁面", "lonelypages", "orphanedpages"),
        metricKind = QueryPageMetricKind.LONELY_PAGE
    )

    // Extensible bonus verified fast boards on thwiki.cc
    val MOST_CATEGORIES = QueryPageDescriptor(
        id = "mostcategories",
        qppage = "Mostcategories",
        title = "最多分类页面",
        shortTitle = "最多分类",
        description = "归属分类数量最多的页面排行",
        aliases = setOf("最多分类页面", "最多分類頁面", "mostcategories"),
        metricKind = QueryPageMetricKind.CATEGORY_COUNT
    )

    val MOST_IMAGES = QueryPageDescriptor(
        id = "mostimages",
        qppage = "Mostimages",
        title = "最多链接文件",
        shortTitle = "热门文件",
        description = "全站被词条引用最频繁的媒体文件",
        aliases = setOf("最多链接文件", "最多鏈接文件", "最多連結檔案", "mostimages", "mostlinkedfiles", "mostfiles"),
        metricKind = QueryPageMetricKind.FILE_USAGE_COUNT
    )

    val MOST_LINKED_CATEGORIES = QueryPageDescriptor(
        id = "mostlinkedcategories",
        qppage = "Mostlinkedcategories",
        title = "最多链接分类",
        shortTitle = "热门分类",
        description = "收录词条与文件数量最庞大的热门分类",
        aliases = setOf("最多链接分类", "最多連結分類", "mostlinkedcategories", "mostusedcategories"),
        metricKind = QueryPageMetricKind.CATEGORY_MEMBERS_COUNT
    )

    val ANCIENT_PAGES = QueryPageDescriptor(
        id = "ancientpages",
        qppage = "Ancientpages",
        title = "最早页面",
        shortTitle = "最早页面",
        description = "距今最久未被修订过的历史词条",
        aliases = setOf("最早页面", "最早頁面", "最老页面", "ancientpages"),
        metricKind = QueryPageMetricKind.TIMESTAMP_DATE
    )

    val BROKEN_REDIRECTS = QueryPageDescriptor(
        id = "brokenredirects",
        qppage = "BrokenRedirects",
        title = "受损重定向",
        shortTitle = "受损重定向",
        description = "指向不存在页面的受损重定向维护清单",
        aliases = setOf("受损重定向", "受損重定向", "brokenredirects"),
        metricKind = QueryPageMetricKind.REDIRECT_TARGET,
        showInPrimaryBar = false
    )

    val DOUBLE_REDIRECTS = QueryPageDescriptor(
        id = "doubleredirects",
        qppage = "DoubleRedirects",
        title = "双重重定向",
        shortTitle = "双重重定向",
        description = "连续指向另一个重定向页的维护清单",
        aliases = setOf("双重重定向", "雙重重新導向", "两次重定向", "doubleredirects"),
        metricKind = QueryPageMetricKind.REDIRECT_TARGET,
        showInPrimaryBar = false
    )

    val DEADEND_PAGES = QueryPageDescriptor(
        id = "deadendpages",
        qppage = "Deadendpages",
        title = "断链页面",
        shortTitle = "断链页面",
        description = "正文未链接到任何其他词条的维护页面",
        aliases = setOf("断链页面", "斷鏈頁面", "斷連頁面", "deadendpages"),
        metricKind = QueryPageMetricKind.MAINTENANCE_TAG,
        showInPrimaryBar = false
    )

    val UNCATEGORIZED_PAGES = QueryPageDescriptor(
        id = "uncategorizedpages",
        qppage = "Uncategorizedpages",
        title = "未归类页面",
        shortTitle = "未归类页",
        description = "尚未添加任何分类标签的维护页面",
        aliases = setOf("未归类页面", "未歸類頁面", "未分类页面", "uncategorizedpages"),
        metricKind = QueryPageMetricKind.MAINTENANCE_TAG,
        showInPrimaryBar = false
    )

    val ALL_BOARDS: List<QueryPageDescriptor> = listOf(
        MOST_LINKED,
        LONG_PAGES,
        MOST_REVISIONS,
        WANTED_PAGES,
        DISAMBIGUATION_PAGES,
        LIST_REDIRECTS,
        SHORT_PAGES,
        LONELY_PAGES,
        MOST_CATEGORIES,
        MOST_IMAGES,
        MOST_LINKED_CATEGORIES,
        ANCIENT_PAGES,
        BROKEN_REDIRECTS,
        DOUBLE_REDIRECTS,
        DEADEND_PAGES,
        UNCATEGORIZED_PAGES
    )

    val PRIMARY_BOARDS: List<QueryPageDescriptor> = ALL_BOARDS.filter { it.showInPrimaryBar }

    private val BY_ID: Map<String, QueryPageDescriptor> = ALL_BOARDS.associateBy { it.id.lowercase(Locale.ROOT) }

    private val BY_ALIAS: Map<String, QueryPageDescriptor> = buildMap {
        for (board in ALL_BOARDS) {
            put(board.id.lowercase(Locale.ROOT), board)
            put(board.qppage.lowercase(Locale.ROOT), board)
            for (alias in board.aliases) {
                put(alias.lowercase(Locale.ROOT), board)
            }
        }
    }

    fun findById(id: String): QueryPageDescriptor? = BY_ID[id.trim().lowercase(Locale.ROOT)]

    fun findBySpecialAlias(normalizedBaseName: String): QueryPageDescriptor? =
        BY_ALIAS[normalizedBaseName.trim().lowercase(Locale.ROOT)]
}

/**
 * Pure JVM-testable formatter turning raw `querypage` values into human-readable Chinese capsules.
 */
object QueryPageMetricFormatter {
    fun formatByteMetric(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    fun formatMetric(
        descriptor: QueryPageDescriptor,
        rawValue: String,
        timestampIso: String = "",
        redirectTargetTitle: String? = null,
        doubleRedirectFinalTitle: String? = null
    ): String {
        val intVal = rawValue.trim().toLongOrNull()
        val numFmt = NumberFormat.getIntegerInstance(Locale.US)
        return when (descriptor.metricKind) {
            QueryPageMetricKind.LINK_COUNT ->
                if (intVal != null) "被链入 ${numFmt.format(intVal)} 次" else "热门链入"

            QueryPageMetricKind.BYTE_SIZE ->
                if (intVal != null && intVal >= 0L) formatByteMetric(intVal) else "未知大小"

            QueryPageMetricKind.REVISION_COUNT ->
                if (intVal != null) "${numFmt.format(intVal)} 次修订" else "高频修订"

            QueryPageMetricKind.WANTED_LINK_COUNT ->
                if (intVal != null) "被请求 ${numFmt.format(intVal)} 次" else "待创建"

            QueryPageMetricKind.DISAMBIGUATION ->
                "消歧义页"

            QueryPageMetricKind.REDIRECT_TARGET -> when {
                !doubleRedirectFinalTitle.isNullOrBlank() && !redirectTargetTitle.isNullOrBlank() ->
                    "→ $redirectTargetTitle → $doubleRedirectFinalTitle"
                !redirectTargetTitle.isNullOrBlank() ->
                    "→ $redirectTargetTitle"
                else -> "重定向页"
            }

            QueryPageMetricKind.LONELY_PAGE ->
                "无链入页面"

            QueryPageMetricKind.CATEGORY_COUNT ->
                if (intVal != null) "${numFmt.format(intVal)} 个分类" else "多分类"

            QueryPageMetricKind.FILE_USAGE_COUNT ->
                if (intVal != null) "被使用 ${numFmt.format(intVal)} 次" else "热门文件"

            QueryPageMetricKind.CATEGORY_MEMBERS_COUNT ->
                if (intVal != null) "${numFmt.format(intVal)} 个成员" else "热门分类"

            QueryPageMetricKind.TIMESTAMP_DATE -> {
                val formatted = WikiRevisionFormatters.formatCstTime(timestampIso)
                if (formatted.isNotBlank()) "最后编辑 $formatted" else "早期词条"
            }

            QueryPageMetricKind.MAINTENANCE_TAG ->
                descriptor.shortTitle
        }
    }
}

/**
 * Generic `list=querypage` ranking & maintenance board engine powering [SpecialQueryPageScreen].
 */
class SpecialQueryPageRepository(
    private val apiClient: ThbWikiApiClient
) {

    suspend fun fetchBoard(
        descriptor: QueryPageDescriptor,
        offset: Int = 0,
        limit: Int = 40
    ): QueryPageResultPage {
        val params = buildQueryPageParams(
            qppage = descriptor.qppage,
            offset = offset,
            limit = limit
        )
        // Heavy uncached live SQL boards like `Mostlinked` on thwiki.cc can take 30-45s
        val timeoutSec = if (descriptor.isHeavyLiveQuery) 60L else null
        val root = apiClient.getJson(
            params = params,
            bypassCache = false,
            readTimeoutSeconds = timeoutSec
        )
        checkApiError(root)
        return parseQueryPageJson(root = root, descriptor = descriptor, startOffset = offset)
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
        fun buildQueryPageParams(
            qppage: String,
            offset: Int = 0,
            limit: Int = 40
        ): Map<String, String> = buildMap {
            put("action", "query")
            put("list", "querypage")
            put("qppage", qppage.trim())
            put("qplimit", limit.coerceIn(1, 100).toString())
            if (offset > 0) {
                put("qpoffset", offset.toString())
            }
        }

        /**
         * Formats a MediaWiki `databaseResult` `(namespace, dbTitle, fragment)` tuple into a
         * clean canonical wiki title ready for display & navigation.
         */
        fun formatDatabaseTargetTitle(
            namespaceId: Int,
            rawDbTitle: String,
            fragment: String = ""
        ): String {
            val cleanTitle = rawDbTitle.trim().replace('_', ' ')
            if (cleanTitle.isBlank()) return ""
            val prefixed = if (namespaceId == 0) {
                cleanTitle
            } else {
                val nsPrefix = WikiNamespaceMapper.labelForId(namespaceId)
                if (nsPrefix.isNotBlank() && !cleanTitle.startsWith("$nsPrefix:")) {
                    "$nsPrefix:$cleanTitle"
                } else {
                    cleanTitle
                }
            }
            val cleanFrag = fragment.trim().replace('_', ' ')
            return if (cleanFrag.isNotEmpty()) "$prefixed#$cleanFrag" else prefixed
        }

        fun parseQueryPageJson(
            root: JsonObject,
            descriptor: QueryPageDescriptor,
            startOffset: Int = 0
        ): QueryPageResultPage {
            val qpObj = root["query"]?.jsonObject?.get("querypage")?.jsonObject
                ?: return QueryPageResultPage(descriptor = descriptor)
            val isCached = qpObj["cached"]?.jsonPrimitive?.booleanOrNull == true ||
                qpObj["cached"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val cachedTs = qpObj["cachedtimestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val resultsArr = qpObj["results"] as? JsonArray

            val safeStart = startOffset.coerceAtLeast(0)
            val items = resultsArr?.mapIndexedNotNull { idx, elem ->
                val obj = elem as? JsonObject ?: return@mapIndexedNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (title.isBlank()) return@mapIndexedNotNull null
                val ns = obj["ns"]?.jsonPrimitive?.intOrNull ?: 0
                val rawValue = obj["value"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val timestampIso = obj["timestamp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val dbRes = obj["databaseResult"]?.jsonObject

                val redirectTarget = when {
                    dbRes != null && dbRes.containsKey("rd_title") -> formatDatabaseTargetTitle(
                        namespaceId = dbRes["rd_namespace"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                        rawDbTitle = dbRes["rd_title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        fragment = dbRes["rd_fragment"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    ).takeIf { it.isNotBlank() }

                    dbRes != null && dbRes.containsKey("b_title") -> formatDatabaseTargetTitle(
                        namespaceId = dbRes["b_namespace"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                        rawDbTitle = dbRes["b_title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        fragment = dbRes["b_fragment"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    ).takeIf { it.isNotBlank() }

                    else -> null
                }

                val doubleFinalTarget = if (dbRes != null && dbRes.containsKey("c_title")) {
                    formatDatabaseTargetTitle(
                        namespaceId = dbRes["c_namespace"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                        rawDbTitle = dbRes["c_title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        fragment = dbRes["c_fragment"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    ).takeIf { it.isNotBlank() }
                } else null

                val metric = QueryPageMetricFormatter.formatMetric(
                    descriptor = descriptor,
                    rawValue = rawValue,
                    timestampIso = timestampIso,
                    redirectTargetTitle = redirectTarget,
                    doubleRedirectFinalTitle = doubleFinalTarget
                )

                QueryPageRowItem(
                    rank = safeStart + idx + 1,
                    namespace = ns,
                    title = title,
                    rawValue = rawValue,
                    timestampIso = timestampIso,
                    redirectTargetTitle = redirectTarget,
                    doubleRedirectFinalTitle = doubleFinalTarget,
                    formattedMetric = metric,
                    isRedLink = descriptor.isRedLinkBoard
                )
            }.orEmpty()

            val nextOffset = root["continue"]?.jsonObject
                ?.get("qpoffset")?.jsonPrimitive?.intOrNull
                ?.takeIf { it > safeStart }

            return QueryPageResultPage(
                descriptor = descriptor,
                items = items,
                nextOffset = nextOffset,
                isCached = isCached,
                cachedTimestampIso = cachedTs
            )
        }
    }
}
