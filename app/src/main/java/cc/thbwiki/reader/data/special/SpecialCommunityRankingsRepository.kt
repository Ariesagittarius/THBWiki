package cc.thbwiki.reader.data.special

import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CacheControl
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

/**
 * Pure-native repository for THBWiki community ranking special pages:
 * 1. `特殊:用户排行榜` (`TopUsers`) & `特殊:新近用户排行榜` (`TopUsersRecent` weekly/monthly)
 * 2. `特殊:贡献得分` (`ContributionScores`) via verified `POST api.php action=parse` transclusion
 *
 * All HTML parsers live in [Companion] as pure JVM-testable functions with multi-selector fault tolerance.
 */
class SpecialCommunityRankingsRepository(
    private val apiClient: ThbWikiApiClient,
    private val siteBaseUrlProvider: () -> String = { ThbWikiSiteConfig.SITE_BASE }
) {

    /**
     * Fetches SocialProfile `Special:TopUsers` / `Special:TopUsersRecent` HTML and parses it into
     * typed [TopUserRankItem] records. Detects SafeLine WAF challenges explicitly via
     * [SpecialWafChallengeException] so the UI can show an honest, actionable native fallback state.
     */
    suspend fun fetchTopUsers(
        period: TopUsersPeriod,
        bypassCache: Boolean = false
    ): TopUsersBoardResult = withContext(Dispatchers.IO) {
        val url = buildTopUsersUrl(period = period, siteBase = siteBaseUrlProvider())
        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
            .header("Referer", ThbWikiSiteConfig.REFERER)
            .header("Accept", "text/html,application/xhtml+xml")
        if (bypassCache) {
            reqBuilder.cacheControl(CacheControl.FORCE_NETWORK)
        }

        val (httpCode, html) = apiClient.okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            resp.code to body
        }

        if (isWafChallengeResponse(httpCode, html)) {
            throw SpecialWafChallengeException(
                webUrl = url,
                pageTitle = period.canonicalSpecialPath,
                httpStatus = httpCode
            )
        }
        if (httpCode !in 200..299) {
            throw IOException("HTTP $httpCode")
        }

        withContext(Dispatchers.Default) {
            parseTopUsersHtml(html = html, period = period, webUrl = url)
        }
    }

    /**
     * Fetches `特殊:贡献得分` (`Special:ContributionScores`) for [period] via official
     * `POST api.php action=parse` (`{{Special:ContributionScores/<limit>/<days>}}`), empirically
     * verified HTTP 200 OK on `thwiki.cc` with avatars, nicknames, and achievement titles included.
     */
    suspend fun fetchContributionScores(
        period: ContributionScoresPeriod,
        limit: Int = 50
    ): ContributionScoresResult {
        val cappedLimit = limit.coerceIn(10, 50)
        val wikitext = buildContributionScoresWikitext(period = period, limit = cappedLimit)
        val root = apiClient.postFormJson(
            params = linkedMapOf(
                "action" to "parse",
                "contentmodel" to "wikitext",
                "prop" to "text",
                "uselang" to ThbWikiApiClient.DEFAULT_API_USELANG,
                "disablelimitreport" to "1",
                "disableeditsection" to "1",
                "disabletoc" to "1",
                "text" to wikitext
            )
        )
        checkApiError(root)
        val html = root["parse"]?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
        return withContext(Dispatchers.Default) {
            parseContributionScoresHtml(html = html, period = period)
        }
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
        private val AVATAR_UID_REGEX = Regex("""thwikicc_wiki_(\d+)_""")
        private val INTEGER_REGEX = Regex("""(\d[\d,]*)""")

        fun buildTopUsersUrl(
            period: TopUsersPeriod,
            siteBase: String = ThbWikiSiteConfig.SITE_BASE
        ): String {
            val base = siteBase.trimEnd('/')
            val encodedPath = URLEncoder.encode(period.canonicalSpecialPath, "UTF-8").replace("+", "%20")
            val query = period.periodQueryParam?.let { "?period=$it" }.orEmpty()
            return "$base/$encodedPath$query"
        }

        fun buildContributionScoresWikitext(
            period: ContributionScoresPeriod,
            limit: Int = 50
        ): String = "{{Special:ContributionScores/${limit.coerceIn(10, 50)}/${period.days}}}"

        fun isWafChallengeResponse(httpCode: Int, body: String): Boolean {
            if (httpCode == 468) return true
            if (body.contains("/.safeline/", ignoreCase = true) ||
                body.contains("slg-title", ignoreCase = true)
            ) {
                return true
            }
            return httpCode == 403 && body.contains("challenge", ignoreCase = true)
        }

        /**
         * High-tolerance parser for MediaWiki `Extension:SocialProfile` (`Special:TopUsers` &
         * `Special:TopUsersRecent`) matching upstream commit `0439d071` on `thwiki.cc` as well as
         * THBWiki's `Achievements` link enrichment (`img.useravatar`, `<bdi>`, `a.achievtitle`).
         */
        fun parseTopUsersHtml(
            html: String,
            period: TopUsersPeriod,
            webUrl: String = buildTopUsersUrl(period)
        ): TopUsersBoardResult {
            if (html.isBlank()) {
                return TopUsersBoardResult(period = period, items = emptyList(), webUrl = webUrl)
            }
            if (isWafChallengeResponse(200, html)) {
                throw SpecialWafChallengeException(webUrl = webUrl, pageTitle = period.canonicalSpecialPath)
            }

            val doc = Jsoup.parse(html)
            val rows = doc.select(".top-users .top-fan-row").ifEmpty {
                doc.select(".top-fan-row")
            }

            val numFmt = NumberFormat.getIntegerInstance(Locale.US)
            val items = mutableListOf<TopUserRankItem>()
            var activeLevel = ""
            var autoRank = 1

            for (row in rows) {
                val levelEl = row.selectFirst(".top-fan-level")
                if (levelEl != null && row.selectFirst(".top-fan") == null) {
                    val lvl = levelEl.text().trim()
                    if (lvl.isNotEmpty()) activeLevel = lvl
                    continue
                }

                val fanContainer = row.selectFirst(".top-fan") ?: row
                val userAnchor = findPrimaryUserAnchor(fanContainer) ?: continue
                val (username, displayName) = extractCanonicalAndDisplayName(userAnchor)
                if (username.isBlank()) continue

                val rankNum = parseFirstLong(row.selectFirst(".top-fan-num")?.text().orEmpty())
                    ?.toInt()
                    ?.takeIf { it > 0 }
                    ?: autoRank

                val pointsEl = row.selectFirst(".top-fan-points")
                val pointsRaw = pointsEl?.text()?.trim().orEmpty()
                val points = parseFirstLong(pointsRaw) ?: 0L
                val formattedPoints = if (points > 0L || pointsRaw.isBlank()) {
                    "${numFmt.format(points)} 点"
                } else {
                    pointsRaw
                }

                val avatarImg = fanContainer.selectFirst("img.useravatar")
                    ?: fanContainer.selectFirst("img[src]")
                val rawAvatar = avatarImg?.attr("src")?.trim().orEmpty()
                val resolvedAvatar = ThbWikiSiteConfig.resolveSiteUrl(rawAvatar).orEmpty()
                val userId = AVATAR_UID_REGEX.find(resolvedAvatar)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val finalAvatar = resolvedAvatar.ifBlank { ThbWikiSiteConfig.avatarUrl(userId) }

                val achievAnchor = fanContainer.selectFirst("a.achievtitle")
                val achievTitle = achievAnchor?.text()?.trim()?.takeIf { it.isNotBlank() }
                val achievDesc = achievAnchor?.attr("title")?.trim()?.takeIf { it.isNotBlank() }

                val rowLevel = row.selectFirst(".top-fan-level")?.text()?.trim()?.takeIf { it.isNotBlank() }
                    ?: activeLevel

                items.add(
                    TopUserRankItem(
                        rank = rankNum,
                        username = username,
                        displayName = displayName.ifBlank { username },
                        userId = userId,
                        avatarUrl = finalAvatar,
                        points = points,
                        formattedPoints = formattedPoints,
                        levelName = rowLevel,
                        achievementTitle = achievTitle,
                        achievementDescription = achievDesc
                    )
                )
                autoRank = rankNum + 1
            }

            // Fallback: table-based custom skin layout if `.top-fan-row` wasn't matched
            if (items.isEmpty()) {
                val tableRows = doc.select("#mw-content-text table.wikitable tr, table.top-users tr")
                var fallbackRank = 1
                for (tr in tableRows) {
                    val cells = tr.select("td")
                    if (cells.size < 2) continue
                    val userAnchor = findPrimaryUserAnchor(tr) ?: continue
                    val (username, displayName) = extractCanonicalAndDisplayName(userAnchor)
                    if (username.isBlank()) continue

                    val points = cells.mapNotNull { parseFirstLong(it.text()) }.lastOrNull() ?: 0L
                    val avatarSrc = tr.selectFirst("img[src]")?.attr("src")?.trim().orEmpty()
                    val resolvedAvatar = ThbWikiSiteConfig.resolveSiteUrl(avatarSrc).orEmpty()
                    val userId = AVATAR_UID_REGEX.find(resolvedAvatar)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                    val achievAnchor = tr.selectFirst("a.achievtitle")
                    items.add(
                        TopUserRankItem(
                            rank = fallbackRank++,
                            username = username,
                            displayName = displayName.ifBlank { username },
                            userId = userId,
                            avatarUrl = resolvedAvatar.ifBlank { ThbWikiSiteConfig.avatarUrl(userId) },
                            points = points,
                            formattedPoints = "${numFmt.format(points)} 点",
                            achievementTitle = achievAnchor?.text()?.trim()?.takeIf { it.isNotBlank() },
                            achievementDescription = achievAnchor?.attr("title")?.trim()?.takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            return TopUsersBoardResult(
                period = period,
                items = items.distinctBy { "${it.rank}_${it.username.lowercase(Locale.ROOT)}" },
                webUrl = webUrl
            )
        }

        /**
         * High-tolerance parser for live `thwiki.cc` `Special:ContributionScores` HTML output.
         * Supports both 5-column (`排名 | 分数 | 页面 | 更改 | 用户名`) and 4-column
         * (`分数 | 页面 | 更改 | 用户名`) table variants, separating canonical MediaWiki username
         * (`title="用户:..."`) from THBWiki nickname (`<bdi>`) and achievement title (`a.achievtitle`).
         */
        fun parseContributionScoresHtml(
            html: String,
            period: ContributionScoresPeriod
        ): ContributionScoresResult {
            if (html.isBlank()) {
                return ContributionScoresResult(period = period)
            }
            val doc = Jsoup.parseBodyFragment(html)
            val heading = doc.selectFirst("h4.contributionscores-title")?.text()?.trim().orEmpty()
            val table = doc.selectFirst("table.contributionscores")
                ?: doc.selectFirst("table.wikitable")
                ?: return ContributionScoresResult(period = period, headingTitle = heading)

            val headers = table.select("tr.header th, tr th").map { it.text().trim().lowercase(Locale.ROOT) }
            val hasExplicitRankColumn = headers.size >= 5 ||
                headers.firstOrNull()?.let { it.contains("排名") || it.contains("rank") } == true

            val items = mutableListOf<ContributionScoreItem>()
            var autoRank = 1

            for (tr in table.select("tr")) {
                if (tr.hasClass("header")) continue
                val cells = tr.select("td")
                if (cells.size < 4) continue

                val hasRankCell = hasExplicitRankColumn || cells.size >= 5
                val offset = if (hasRankCell) 1 else 0
                if (cells.size < offset + 4) continue

                val rank = if (hasRankCell) {
                    parseFirstLong(cells[0].text())?.toInt()?.takeIf { it > 0 } ?: autoRank
                } else {
                    autoRank
                }
                val score = parseFirstLong(cells[offset].text()) ?: 0L
                val pagesEdited = parseFirstLong(cells[offset + 1].text())?.toInt() ?: 0
                val totalEdits = parseFirstLong(cells[offset + 2].text())?.toInt() ?: 0
                val userCell = cells[offset + 3]

                val userAnchor = userCell.selectFirst("a.mw-userlink") ?: findPrimaryUserAnchor(userCell)
                val (username, displayName) = if (userAnchor != null) {
                    extractCanonicalAndDisplayName(userAnchor)
                } else {
                    val plain = userCell.text().trim()
                    WikiUserIdentity.normalizeUsername(plain) to plain
                }
                if (username.isBlank()) continue

                val avatarImg = userCell.selectFirst("img.useravatar") ?: userCell.selectFirst("img[src]")
                val rawAvatar = avatarImg?.attr("src")?.trim().orEmpty()
                val resolvedAvatar = ThbWikiSiteConfig.resolveSiteUrl(rawAvatar).orEmpty()
                val userId = AVATAR_UID_REGEX.find(resolvedAvatar)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val finalAvatar = resolvedAvatar.ifBlank { ThbWikiSiteConfig.avatarUrl(userId) }

                val achievAnchor = userCell.selectFirst("a.achievtitle")
                val achievTitle = achievAnchor?.text()?.trim()?.takeIf { it.isNotBlank() }
                val achievDesc = achievAnchor?.attr("title")?.trim()?.takeIf { it.isNotBlank() }

                items.add(
                    ContributionScoreItem(
                        rank = rank,
                        username = username,
                        displayName = displayName.ifBlank { username },
                        userId = userId,
                        avatarUrl = finalAvatar,
                        score = score,
                        pagesEdited = pagesEdited,
                        totalEdits = totalEdits,
                        achievementTitle = achievTitle,
                        achievementDescription = achievDesc
                    )
                )
                autoRank = rank + 1
            }

            return ContributionScoresResult(
                period = period,
                headingTitle = heading,
                items = items
            )
        }

        private fun findPrimaryUserAnchor(container: Element): Element? {
            container.selectFirst("a.mw-userlink")?.let { return it }
            return container.select("a[href]").firstOrNull { a ->
                !a.hasClass("achievtitle") &&
                    !a.hasClass("mw-usertoollinks-talk") &&
                    !a.hasClass("mw-usertoollinks-contribs") &&
                    (a.attr("title").startsWith("用户:") ||
                        a.attr("title").startsWith("User:", ignoreCase = true) ||
                        decodeHref(a.attr("href")).let { h ->
                            h.contains("用户:") || h.contains("User:", ignoreCase = true)
                        })
            } ?: container.select("a[href]").firstOrNull { !it.hasClass("achievtitle") }
        }

        private fun extractCanonicalAndDisplayName(anchor: Element): Pair<String, String> {
            val rawTitle = anchor.attr("title").trim()
                .removeSuffix("（页面不存在）")
                .removeSuffix(" (page does not exist)")
                .trim()
            val hrefUser = extractUserFromHref(anchor.attr("href")).orEmpty()
            val bdiText = anchor.selectFirst("bdi")?.text()?.trim().orEmpty()
            val plainText = anchor.text().trim()
            val display = stripUserNamespacePrefix(bdiText.ifBlank { plainText })
            val strippedTitle = stripUserNamespacePrefix(rawTitle)
            val canonicalSource = when {
                rawTitle.startsWith("用户:") || rawTitle.startsWith("用戶:") ||
                    rawTitle.startsWith("使用者:") || rawTitle.startsWith("User:", ignoreCase = true) -> strippedTitle
                hrefUser.isNotBlank() -> hrefUser
                strippedTitle.isNotBlank() -> strippedTitle
                else -> display
            }
            val canonical = WikiUserIdentity.normalizeUsername(canonicalSource)
            return canonical to display.ifBlank { canonical }
        }

        private fun stripUserNamespacePrefix(raw: String): String {
            var s = raw.replace('_', ' ').trim()
            for (prefix in listOf("用户:", "用戶:", "使用者:", "User:")) {
                if (s.startsWith(prefix, ignoreCase = true)) {
                    s = s.substring(prefix.length).trim()
                    break
                }
            }
            return s
        }

        private fun extractUserFromHref(href: String): String? {
            if (href.isBlank()) return null
            val decoded = decodeHref(href).substringBefore('?').substringBefore('#').trimStart('/')
            for (prefix in listOf("用户:", "用戶:", "User:")) {
                val idx = decoded.indexOf(prefix, ignoreCase = true)
                if (idx >= 0) {
                    val name = decoded.substring(idx + prefix.length).replace('_', ' ').trim()
                    if (name.isNotBlank()) return name
                }
            }
            return null
        }

        private fun decodeHref(href: String): String =
            runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)

        private fun parseFirstLong(raw: String): Long? {
            val m = INTEGER_REGEX.find(raw) ?: return null
            return m.groupValues[1].replace(",", "").toLongOrNull()
        }
    }
}
