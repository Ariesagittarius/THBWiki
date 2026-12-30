package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.RecentChangeEntry
import cc.thbwiki.reader.data.model.WikiNamespaceMapper
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.network.MediaWikiApiException
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.net.URLDecoder

@Immutable
data class RecentChangesLinkedFilter(
    val targetTitle: String = "",
    val showLinkedTo: Boolean = false,
    val namespaceId: Int? = null,
    val days: Int = 7,
    val hideMinor: Boolean = false,
    val hideBots: Boolean = true,
    val limit: Int = 50
) {
    val effectiveDays: Int
        get() = days.coerceIn(1, 30)

    val effectiveLimit: Int
        get() = limit.coerceIn(10, 100)

    companion object {
        val DAY_OPTIONS: List<Int> = listOf(1, 3, 7, 14, 30)
    }
}

@Immutable
data class RecentChangesLinkedResult(
    val targetTitle: String,
    val showLinkedTo: Boolean,
    val entries: List<RecentChangeEntry> = emptyList(),
    val targetMissing: Boolean = false
)

/**
 * Pure-native repository for `特殊:链出更改` (`Special:RecentChangesLinked`).
 *
 * Uses THBWiki's verified `POST api.php` `action=parse` transclusion of MediaWiki's
 * `IncludableSpecialPage` (`{{Special:RecentChangesLinked/<target>|days=...|enhanced=0|...}}`),
 * returning full-fidelity edit metadata (revision IDs, parent IDs, byte deltas, flags, timestamps,
 * edit summaries, and tags) with zero WebView and zero HTML WAF exposure.
 */
class SpecialRecentChangesLinkedRepository(
    private val apiClient: ThbWikiApiClient
) {

    suspend fun fetchLinkedChanges(
        filter: RecentChangesLinkedFilter
    ): RecentChangesLinkedResult {
        val cleanTarget = sanitizeTargetTitle(filter.targetTitle)
        if (cleanTarget.isBlank()) {
            return RecentChangesLinkedResult(
                targetTitle = "",
                showLinkedTo = filter.showLinkedTo
            )
        }
        val wikitext = buildTransclusionWikitext(filter.copy(targetTitle = cleanTarget))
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
            parseRecentChangesLinkedHtml(
                html = html,
                targetTitle = cleanTarget,
                showLinkedTo = filter.showLinkedTo
            )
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
        private val NS_CLASS_REGEX = Regex("""\bmw-changeslist-ns-(\d+)\b""")
        private val TAG_CLASS_REGEX = Regex("""\bmw-tag-([a-zA-Z0-9_-]+)\b""")
        private val AVATAR_UID_REGEX = Regex("""thwikicc_wiki_(\d+)_""")
        private val SIGNED_INT_REGEX = Regex("""([+\-\u2212]?\d[\d,]*)""")
        private val UNSIGNED_INT_REGEX = Regex("""(\d[\d,]*)""")
        private val QUERY_PARAM_REGEX = Regex("""(?:[?&])(curid|diff|oldid)=([0-9]+)""", RegexOption.IGNORE_CASE)

        fun sanitizeTargetTitle(raw: String): String = raw
            .replace('_', ' ')
            .replace("{{", "")
            .replace("}}", "")
            .replace("|", "")
            .replace("\r", "")
            .replace("\n", "")
            .trim()

        /**
         * Builds the pipe-separated MediaWiki `IncludableSpecialPage` transclusion snippet verified
         * against live `thwiki.cc` (`enhanced=0` yields clean flat `li.mw-changeslist-line` records).
         */
        fun buildTransclusionWikitext(filter: RecentChangesLinkedFilter): String {
            val target = sanitizeTargetTitle(filter.targetTitle)
            val params = buildList {
                add("days=${filter.effectiveDays}")
                add("limit=${filter.effectiveLimit}")
                add("enhanced=0")
                if (filter.showLinkedTo) add("showlinkedto=1")
                val ns = filter.namespaceId
                if (ns != null && ns >= 0) add("namespace=$ns")
                if (filter.hideMinor) add("hideminor=1")
                if (filter.hideBots) add("hidebots=1")
            }
            return "{{Special:RecentChangesLinked/$target|${params.joinToString("|")}}}"
        }

        /**
         * Converts MediaWiki 14-digit UTC `data-mw-ts` (`20261226123701`) into ISO-8601 UTC
         * (`2026-12-26T12:37:01Z`) compatible with `WikiRevisionFormatters.formatCstTime`.
         */
        fun mwTimestampToIso(rawTs: String): String {
            val digits = rawTs.filter { it.isDigit() }
            if (digits.length != 14) return ""
            return "${digits.substring(0, 4)}-${digits.substring(4, 6)}-${digits.substring(6, 8)}" +
                "T${digits.substring(8, 10)}:${digits.substring(10, 12)}:${digits.substring(12, 14)}Z"
        }

        /**
         * Pure JVM-testable parser supporting both flat `enhanced=0` (`li.mw-changeslist-line`)
         * and grouped `enhanced=1` (`table.mw-changeslist-line`) MediaWiki changeslist markup.
         */
        fun parseRecentChangesLinkedHtml(
            html: String,
            targetTitle: String,
            showLinkedTo: Boolean
        ): RecentChangesLinkedResult {
            if (html.isBlank()) {
                return RecentChangesLinkedResult(
                    targetTitle = targetTitle,
                    showLinkedTo = showLinkedTo
                )
            }
            val doc = Jsoup.parseBodyFragment(html)
            val plainText = doc.text()
            val isMissingTarget = doc.selectFirst(".error, .mw-message-box-error") != null ||
                plainText.contains("没有名为") ||
                plainText.contains("该页面不存在") ||
                plainText.contains("指定的页面不存在")

            // Prefer flat <li> rows (`enhanced=0`); fall back to <table> rows (`enhanced=1`)
            val lineNodes = doc.select("li.mw-changeslist-line").ifEmpty {
                doc.select("table.mw-changeslist-line")
            }
            if (lineNodes.isEmpty()) {
                return RecentChangesLinkedResult(
                    targetTitle = targetTitle,
                    showLinkedTo = showLinkedTo,
                    entries = emptyList(),
                    targetMissing = isMissingTarget
                )
            }

            val entries = ArrayList<RecentChangeEntry>(lineNodes.size)
            val seenKeys = HashSet<String>(lineNodes.size)
            for ((idx, lineEl) in lineNodes.withIndex()) {
                val parsed = parseSingleChangeLine(lineEl, fallbackOrder = idx) ?: continue
                val dedupKey = "${parsed.revId}_${parsed.title}_${parsed.timestampIso}_${parsed.user}"
                if (seenKeys.add(dedupKey)) {
                    entries.add(parsed)
                }
            }

            return RecentChangesLinkedResult(
                targetTitle = targetTitle,
                showLinkedTo = showLinkedTo,
                entries = entries,
                targetMissing = false
            )
        }

        private fun parseSingleChangeLine(
            lineEl: Element,
            fallbackOrder: Int
        ): RecentChangeEntry? {
            val classAttr = lineEl.className()
            val innerEl = lineEl.selectFirst(".mw-changeslist-line-inner") ?: lineEl

            val title = innerEl.attr("data-target-page").trim()
                .ifBlank { lineEl.selectFirst("a.mw-changeslist-title")?.attr("title")?.trim().orEmpty() }
                .ifBlank { lineEl.selectFirst("a.mw-changeslist-title")?.text()?.trim().orEmpty() }
                .replace('_', ' ')
                .trim()
            if (title.isBlank()) return null

            var revId = lineEl.attr("data-mw-revid").trim().toLongOrNull() ?: 0L
            var oldRevId = 0L
            var pageId = 0

            val linkHrefs = lineEl.select("a.mw-changeslist-diff, a.mw-changeslist-history, a[href*='diff='], a[href*='curid=']")
                .map { it.attr("href") }
            for (href in linkHrefs) {
                for (match in QUERY_PARAM_REGEX.findAll(href)) {
                    val key = match.groupValues[1].lowercase()
                    val num = match.groupValues[2].toLongOrNull() ?: continue
                    when (key) {
                        "curid" -> if (pageId <= 0) pageId = num.toInt()
                        "diff" -> if (revId <= 0L) revId = num
                        "oldid" -> if (oldRevId <= 0L) oldRevId = num
                    }
                }
            }

            val timestampIso = mwTimestampToIso(lineEl.attr("data-mw-ts").trim())

            val namespace = NS_CLASS_REGEX.find(classAttr)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: WikiNamespaceMapper.resolveNamespaceId(title)

            val isNew = classAttr.contains("mw-changeslist-src-mw-new") ||
                lineEl.selectFirst("abbr.newpage") != null
            val isMinor = classAttr.contains("mw-changeslist-minor") ||
                lineEl.selectFirst("abbr.minoredit") != null
            val isBot = classAttr.contains("mw-changeslist-bot") ||
                lineEl.selectFirst("abbr.botedit") != null
            val isLog = classAttr.contains("mw-changeslist-log") ||
                classAttr.contains("mw-changeslist-src-mw-log")
            val type = when {
                isLog -> "log"
                isNew -> "new"
                else -> "edit"
            }

            val diffEl = lineEl.selectFirst(".mw-diff-bytes, .mw-plusminus-pos, .mw-plusminus-neg, .mw-plusminus-null")
            val diffBytes = parseSignedInt(diffEl?.text().orEmpty()) ?: 0
            val newLenFromTitle = parseUnsignedInt(diffEl?.attr("title").orEmpty())
            val newLen = newLenFromTitle ?: if (diffBytes >= 0) diffBytes else 0
            val oldLen = newLen - diffBytes

            val userAnchor = lineEl.selectFirst("a.mw-userlink")
            val rawUserFromTitle = userAnchor?.attr("title")?.trim().orEmpty()
                .removeSuffix("（页面不存在）")
                .removeSuffix(" (page does not exist)")
                .trim()
                .let(::stripUserNamespacePrefix)
            val rawUserFromHref = userAnchor?.attr("href")?.trim().orEmpty().let(::extractUsernameFromHref).orEmpty()
            val userText = userAnchor?.selectFirst("bdi")?.text()?.trim()
                ?: userAnchor?.text()?.trim().orEmpty()
            val canonicalUser = WikiUserIdentity.normalizeUsername(
                rawUserFromTitle.ifBlank { rawUserFromHref.ifBlank { stripUserNamespacePrefix(userText) } }
            )
            val avatarSrc = userAnchor?.selectFirst("img")?.attr("src").orEmpty()
            val userId = AVATAR_UID_REGEX.find(avatarSrc)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val isAnon = classAttr.contains("mw-changeslist-user-anon") ||
                (userId <= 0 && WikiUserIdentity.isIpAddress(canonicalUser))

            val commentEl = lineEl.selectFirst("span.comment")
            val rawCommentText = commentEl?.text()
                ?.replace('\u200E', ' ')
                ?.replace('\u200F', ' ')
                ?.trim()
                .orEmpty()
            val comment = stripOuterCommentParens(rawCommentText)

            val tags = buildList {
                lineEl.select(".mw-tag-marker").forEach { marker ->
                    val t = marker.text().trim()
                    if (t.isNotEmpty() && t !in this) add(t)
                }
                if (isEmpty()) {
                    for (m in TAG_CLASS_REGEX.findAll(classAttr)) {
                        val t = m.groupValues[1].trim()
                        if (t.isNotEmpty() && t !in this) add(t)
                    }
                }
            }

            val effectiveRcId = if (revId > 0L) revId else (fallbackOrder.toLong() + 1L)
            return RecentChangeEntry(
                rcId = effectiveRcId,
                type = type,
                namespace = namespace,
                title = title,
                pageId = pageId,
                revId = revId,
                oldRevId = oldRevId,
                user = canonicalUser,
                userId = userId,
                timestampIso = timestampIso,
                oldLen = oldLen,
                newLen = newLen,
                comment = comment,
                parsedCommentHtml = commentEl?.html().orEmpty(),
                isMinor = isMinor,
                isNew = isNew,
                isBot = isBot,
                isAnon = isAnon,
                tags = tags
            )
        }

        private fun parseSignedInt(raw: String): Int? {
            val cleaned = raw.replace('\u2212', '-').replace(",", "").trim()
            val m = SIGNED_INT_REGEX.find(cleaned) ?: return null
            return m.groupValues[1].replace(",", "").toIntOrNull()
        }

        private fun parseUnsignedInt(raw: String): Int? {
            val m = UNSIGNED_INT_REGEX.find(raw) ?: return null
            return m.groupValues[1].replace(",", "").toIntOrNull()
        }

        private fun stripOuterCommentParens(raw: String): String {
            var s = raw.trim()
            if ((s.startsWith("（") && s.endsWith("）")) || (s.startsWith("(") && s.endsWith(")"))) {
                s = s.substring(1, s.length - 1).trim()
            }
            return s
        }

        private fun stripUserNamespacePrefix(raw: String): String {
            var s = raw.replace('_', ' ').trim()
            val prefixes = listOf("用户:", "用戶:", "使用者:", "User:", "特殊:用户贡献/", "Special:Contributions/")
            for (prefix in prefixes) {
                if (s.startsWith(prefix, ignoreCase = true)) {
                    s = s.substring(prefix.length).trim()
                    break
                }
            }
            return s
        }

        private fun extractUsernameFromHref(href: String): String? {
            if (href.isBlank()) return null
            val decoded = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
            val pathPart = decoded.substringBefore('?').substringBefore('#').trimStart('/')
            val prefixes = listOf("用户:", "用戶:", "User:", "特殊:用户贡献/", "Special:Contributions/")
            for (prefix in prefixes) {
                val idx = pathPart.indexOf(prefix, ignoreCase = true)
                if (idx >= 0) {
                    val candidate = pathPart.substring(idx + prefix.length).replace('_', ' ').trim()
                    if (candidate.isNotBlank()) return candidate
                }
            }
            return null
        }
    }
}
