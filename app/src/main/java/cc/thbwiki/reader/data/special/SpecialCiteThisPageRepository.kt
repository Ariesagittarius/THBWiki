package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.jsoup.parser.Parser
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class CitationStyleId(
    val shortLabel: String,
    val fullTitle: String,
    val subtitle: String,
    val isMonospace: Boolean = false
) {
    GB7714("GB/T 7714", "GB/T 7714 格式", "中国国家标准文后参考文献著录规则"),
    APA("APA", "APA 格式", "美国心理学会学术引用规范"),
    MLA("MLA", "MLA 格式", "现代语言协会人文学科规范"),
    WIKITEXT("维基文本", "维基文本参考（Wikitext）", "可直接粘贴至 MediaWiki 词条正文作为脚注", isMonospace = true),
    BIBTEX("BibTeX", "BibTeX 记录", "适用于 LaTeX / Zotero / 文献管理工具", isMonospace = true),
    BIBTEX_LATEX("BibTeX (LaTeX)", "BibTeX（LaTeX \\url 包装）", "搭配 \\usepackage{url} 获得更佳排版折行", isMonospace = true),
    CHICAGO("芝加哥", "芝加哥格式（Chicago）", "Chicago Manual of Style"),
    MHRA("MHRA", "MHRA 格式", "Modern Humanities Research Association"),
    CSE("CBE/CSE", "CBE/CSE 格式", "Council of Science Editors 科学编辑规范"),
    BLUEBOOK("Bluebook", "Bluebook 格式", "简明在线来源与法律文献引注"),
    SUMMARY("参考详情", "通用参考详情", "THBWiki 页面版本、日期与固定链接清单")
}

@Immutable
data class CitationEntry(
    val style: CitationStyleId,
    val content: String
)

@Immutable
data class CitePageMeta(
    val title: String,
    val displayTitle: String,
    val pageId: Int,
    val namespace: Int,
    val revId: Long,
    val lastModifiedIso: String,
    val lastEditor: String = "",
    val canonicalUrl: String = ""
)

@Immutable
data class CitePageData(
    val meta: CitePageMeta,
    val retrievedAtUtcIso: String,
    val permalinkUrl: String,
    val specialPermalinkTarget: String,
    val specialPermalinkUrl: String,
    val citations: List<CitationEntry>
)

/**
 * Pure JVM-testable citation generator strictly matching live `thwiki.cc`
 * `MediaWiki:citethispage-content` (`sitename = THBWiki`, `sitesubtitle = 专业性的东方Project维基百科`).
 */
object SpecialCitationGenerator {

    const val SITE_NAME = "THBWiki"
    const val SITE_SUBTITLE = "专业性的东方Project维基百科"

    private val UTC_DATE_CN_FMT = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)
    private val UTC_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val ISO_DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)

    fun buildPermalinkUrl(
        title: String,
        revId: Long,
        siteBase: String = ThbWikiSiteConfig.SITE_BASE
    ): String {
        val base = siteBase.trimEnd('/')
        val encodedTitle = URLEncoder.encode(title.trim().replace(' ', '_'), "UTF-8").replace("+", "%20")
        return if (revId > 0L) {
            "$base/index.php?title=$encodedTitle&oldid=$revId"
        } else {
            ThbWikiSiteConfig.articleUrl(title)
        }
    }

    fun buildSpecialPermalinkTarget(revId: Long): String =
        if (revId > 0L) "特殊:固定链接/$revId" else ""

    fun buildSpecialPermalinkUrl(
        revId: Long,
        siteBase: String = ThbWikiSiteConfig.SITE_BASE
    ): String {
        val base = siteBase.trimEnd('/')
        return if (revId > 0L) {
            val encoded = URLEncoder.encode("特殊:固定链接", "UTF-8").replace("+", "%20")
            "$base/$encoded/$revId"
        } else {
            ""
        }
    }

    fun generate(
        meta: CitePageMeta,
        retrievedAtMillis: Long = System.currentTimeMillis(),
        siteBase: String = ThbWikiSiteConfig.SITE_BASE
    ): CitePageData {
        val retrievedInstant = Instant.ofEpochMilli(retrievedAtMillis)
        val retrievedUtc = retrievedInstant.atZone(ZoneOffset.UTC)
        val modInstant = runCatching { Instant.parse(meta.lastModifiedIso.trim()) }.getOrNull() ?: retrievedInstant
        val modUtc = modInstant.atZone(ZoneOffset.UTC)

        val modDateCn = UTC_DATE_CN_FMT.format(modUtc)
        val modTime = UTC_TIME_FMT.format(modUtc)
        val modYear = modUtc.year.toString()
        val modDateIso = ISO_DATE_FMT.format(modUtc)

        val retDateCn = UTC_DATE_CN_FMT.format(retrievedUtc)
        val retTime = UTC_TIME_FMT.format(retrievedUtc)
        val retDateIso = ISO_DATE_FMT.format(retrievedUtc)

        val permalinkUrl = buildPermalinkUrl(meta.title, meta.revId, siteBase)
        val specialPermalinkTarget = buildSpecialPermalinkTarget(meta.revId)
        val specialPermalinkUrl = buildSpecialPermalinkUrl(meta.revId, siteBase)
        val pageName = meta.title
        val bibKey = if (meta.revId > 0L) "thbwiki:${meta.revId}" else "thbwiki:page"

        val citations = listOf(
            CitationEntry(
                style = CitationStyleId.GB7714,
                content = "${SITE_NAME}编者．$pageName[G/OL]．$SITE_NAME，$SITE_SUBTITLE，${modDateCn}${modTime}［${retDateCn}${retTime}］．$permalinkUrl．"
            ),
            CitationEntry(
                style = CitationStyleId.APA,
                content = "$pageName．（$modDateCn）．$SITE_NAME，$SITE_SUBTITLE．于${retDateCn}${retTime}查阅自$permalinkUrl．"
            ),
            CitationEntry(
                style = CitationStyleId.MLA,
                content = "“$pageName．”$SITE_NAME，$SITE_SUBTITLE．$modDateCn$modTime（协调世界时）．$retDateCn$retTime <$permalinkUrl>．"
            ),
            CitationEntry(
                style = CitationStyleId.WIKITEXT,
                content = "<ref>{{cite web |title=$pageName |website=$SITE_NAME，$SITE_SUBTITLE |url=$permalinkUrl |date=$modDateIso |access-date=$retDateIso |author=${SITE_NAME}编者}}</ref>"
            ),
            CitationEntry(
                style = CitationStyleId.BIBTEX,
                content = buildString {
                    appendLine("@misc{ $bibKey,")
                    appendLine("  author = \"$SITE_NAME\",")
                    appendLine("  title = \"$pageName --- $SITE_NAME{,} $SITE_SUBTITLE\",")
                    appendLine("  year = \"$modYear\",")
                    appendLine("  url = \"$permalinkUrl\",")
                    appendLine("  note = \"[在线资源；访问于$retDateCn]\"")
                    append("}")
                }
            ),
            CitationEntry(
                style = CitationStyleId.BIBTEX_LATEX,
                content = buildString {
                    appendLine("@misc{ $bibKey,")
                    appendLine("  author = \"$SITE_NAME\",")
                    appendLine("  title = \"$pageName --- $SITE_NAME{,} $SITE_SUBTITLE\",")
                    appendLine("  year = \"$modYear\",")
                    appendLine("  url = \"\\url{$permalinkUrl}\",")
                    appendLine("  note = \"[在线资源；访问于$retDateCn]\"")
                    append("}")
                }
            ),
            CitationEntry(
                style = CitationStyleId.CHICAGO,
                content = "${SITE_NAME}编者，“$pageName，”$SITE_NAME，$SITE_SUBTITLE，$permalinkUrl（于${retDateCn}查阅）．"
            ),
            CitationEntry(
                style = CitationStyleId.MHRA,
                content = "${SITE_NAME}编者，‘$pageName’，$SITE_NAME，$SITE_SUBTITLE，${modDateCn}${modTime}（协调世界时），<$permalinkUrl>［于${retDateCn}查阅］"
            ),
            CitationEntry(
                style = CitationStyleId.CSE,
                content = "${SITE_NAME}编者．$pageName［互联网］．$SITE_NAME，$SITE_SUBTITLE；${modDateCn}${modTime}（协调世界时）［引用于${retDateCn}］．可访问自：\n$permalinkUrl．"
            ),
            CitationEntry(
                style = CitationStyleId.BLUEBOOK,
                content = "$pageName，$permalinkUrl（最新访问于${retDateCn}）．"
            ),
            CitationEntry(
                style = CitationStyleId.SUMMARY,
                content = buildString {
                    appendLine("页面名称：$pageName")
                    appendLine("作者：${SITE_NAME}贡献者")
                    appendLine("出版者：$SITE_NAME，$SITE_SUBTITLE。")
                    appendLine("最后版本日期：$modDateCn $modTime UTC")
                    appendLine("检索日期：$retDateCn $retTime UTC")
                    appendLine("永久URL：$permalinkUrl")
                    if (specialPermalinkUrl.isNotBlank()) {
                        appendLine("固定链接：$specialPermalinkUrl")
                    }
                    append("页面版本ID：${meta.revId}")
                }
            )
        )

        return CitePageData(
            meta = meta,
            retrievedAtUtcIso = retrievedInstant.toString(),
            permalinkUrl = permalinkUrl,
            specialPermalinkTarget = specialPermalinkTarget,
            specialPermalinkUrl = specialPermalinkUrl,
            citations = citations
        )
    }
}

/**
 * Live MediaWiki API repository for `特殊:引用此页面` (`Special:CiteThisPage`).
 */
class SpecialCiteThisPageRepository(
    private val apiClient: ThbWikiApiClient
) {

    suspend fun fetchCitation(
        targetTitle: String = "",
        revId: Long? = null
    ): CitePageData {
        val cleanTitle = targetTitle.trim().replace('_', ' ')
        val validRevId = revId?.takeIf { it > 0L }
        require(cleanTitle.isNotEmpty() || validRevId != null) { "请输入词条标题或修订号" }

        val params = buildQueryParams(targetTitle = cleanTitle, revId = validRevId)
        val root = apiClient.getJson(params = params, bypassCache = true)
        checkApiError(root)
        val meta = parseCiteMetaJson(root = root, fallbackTitle = cleanTitle, requestedRevId = validRevId)
        return SpecialCitationGenerator.generate(meta)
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
        private val HTML_TAG_REGEX = Regex("<[^>]+>")

        fun buildQueryParams(targetTitle: String, revId: Long?): Map<String, String> = buildMap {
            put("action", "query")
            put("prop", "info|revisions")
            put("inprop", "displaytitle|url")
            put("rvprop", "ids|timestamp|user")
            if (revId != null && revId > 0L) {
                put("revids", revId.toString())
            } else {
                put("titles", targetTitle.trim())
                put("rvlimit", "1")
                put("redirects", "1")
            }
        }

        fun parseCiteMetaJson(
            root: JsonObject,
            fallbackTitle: String,
            requestedRevId: Long? = null
        ): CitePageMeta {
            val pages = root["query"]?.jsonObject?.get("pages") as? JsonArray
            val pageObj = pages?.firstOrNull() as? JsonObject
                ?: throw MediaWikiApiException("missingtitle", "未找到对应词条或修订版本")
            val isMissing = pageObj["missing"]?.jsonPrimitive?.booleanOrNull == true ||
                pageObj["missing"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            val isInvalid = pageObj["invalid"]?.jsonPrimitive?.booleanOrNull == true ||
                pageObj["invalid"]?.jsonPrimitive?.contentOrNull.equals("true", ignoreCase = true)
            if (isMissing || isInvalid) {
                throw MediaWikiApiException(
                    code = if (isInvalid) "invalidtitle" else "missingtitle",
                    info = "词条「$fallbackTitle」不存在，无法生成引用"
                )
            }

            val title = pageObj["title"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() } ?: fallbackTitle
            val rawDisplay = pageObj["displaytitle"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val stripped = HTML_TAG_REGEX.replace(rawDisplay, "")
            val displayTitle = (if (stripped.contains('&')) Parser.unescapeEntities(stripped, false) else stripped)
                .trim().ifBlank { title }

            val revObj = (pageObj["revisions"] as? JsonArray)?.firstOrNull() as? JsonObject
            val resolvedRevId = revObj?.get("revid")?.jsonPrimitive?.longOrNull
                ?: requestedRevId
                ?: pageObj["lastrevid"]?.jsonPrimitive?.longOrNull
                ?: 0L
            val lastModIso = revObj?.get("timestamp")?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: pageObj["touched"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val lastEditor = revObj?.get("user")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val canonicalUrl = pageObj["canonicalurl"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: ThbWikiSiteConfig.articleUrl(title)

            return CitePageMeta(
                title = title,
                displayTitle = displayTitle,
                pageId = pageObj["pageid"]?.jsonPrimitive?.intOrNull ?: 0,
                namespace = pageObj["ns"]?.jsonPrimitive?.intOrNull ?: 0,
                revId = resolvedRevId,
                lastModifiedIso = lastModIso,
                lastEditor = lastEditor,
                canonicalUrl = canonicalUrl
            )
        }
    }
}
