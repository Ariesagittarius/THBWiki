package cc.thbwiki.reader.data.settings

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CacheControl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.io.IOException

/**
 * THBWiki MediaContentRating levels verified from `arumi-s/mediawiki-extensions-MediaContentRating`
 * and live `thwiki.cc` `action=parse` responses.
 */
@Immutable
enum class ContentRatingLevel(
    val token: String,
    val badgeLabel: String,
    val displayTitle: String
) {
    NONE("", "", ""),
    R15("r15", "R-15", "擦边球作品（R-15）"),
    R18("r18", "R-18", "限制浏览的作品（R-18）"),
    R18G("r18g", "R-18G", "猎奇作品（R-18G）");

    val isRestricted: Boolean
        get() = this != NONE

    companion object {
        fun fromToken(raw: String?): ContentRatingLevel {
            val normalized = raw?.trim()?.lowercase()
                ?.replace("-", "")
                ?.replace(" ", "")
                .orEmpty()
            return when (normalized) {
                "r15", "15" -> R15
                "r18", "18" -> R18
                "r18g", "18g" -> R18G
                else -> NONE
            }
        }
    }
}

/**
 * Evaluates whether an image or rated block with [level] should be masked under this policy.
 * Restricted levels always default to masked (`true`) unless explicitly opted in.
 */
fun ContentRatingPolicy.shouldMask(level: ContentRatingLevel): Boolean = when (level) {
    ContentRatingLevel.NONE -> false
    ContentRatingLevel.R15 -> !showR15
    ContentRatingLevel.R18 -> !showR18
    ContentRatingLevel.R18G -> !showR18G
}

/**
 * Isolated THBWiki custom extension preference descriptors.
 *
 * Empirically verified against live `thwiki.cc` and `arumi-s` extension implementations:
 * - `MediaContentRating` (`MediaContentRatingHooks::onGetPreferences`):
 *   - `cr-allow-r15`: `"1"` = 显示 (`content-rating-show`), `"0"` = 隐藏 (`content-rating-hide`), default `"0"`
 *   - `cr-allow-r18`: `"1"` = 显示, `"0"` = 隐藏, default `"0"`
 *   - `cr-allow-r18g`: `"1"` = 显示, `"0"` = 隐藏, default `"0"`
 * - `Achievements` (`AchievementsHooks::onGetPreferences` / `onUserSaveOptions`):
 *   - `achievtitle`: selected unlocked achievement stage identifier, or `""` for `不显示` (`achievtitle-none`).
 */
object ThbCustomOptionCatalog {

    private fun contentRatingToggle(remoteKey: String): WikiOptionDescriptor<Boolean> =
        WikiOptionDescriptor(
            remoteKey = remoteKey,
            defaultValue = false,
            encode = { show -> if (show) "1" else "0" },
            decode = { raw ->
                when (raw?.trim()?.lowercase()) {
                    "1", "true", "show", "yes", "on" -> true
                    "0", "false", "hide", "no", "off", "", null -> false
                    else -> false
                }
            }
        )

    val CR_ALLOW_R15: WikiOptionDescriptor<Boolean> = contentRatingToggle("cr-allow-r15")
    val CR_ALLOW_R18: WikiOptionDescriptor<Boolean> = contentRatingToggle("cr-allow-r18")
    val CR_ALLOW_R18G: WikiOptionDescriptor<Boolean> = contentRatingToggle("cr-allow-r18g")

    val ACHIEV_TITLE: WikiOptionDescriptor<String> = WikiOptionDescriptor(
        remoteKey = "achievtitle",
        defaultValue = "",
        encode = { key -> key.trim() },
        decode = { raw -> raw?.trim().orEmpty() },
        coerce = { key -> key.trim() }
    )

    val allDescriptors: List<WikiOptionDescriptor<*>> = listOf(
        CR_ALLOW_R15,
        CR_ALLOW_R18,
        CR_ALLOW_R18G,
        ACHIEV_TITLE
    )
}

/**
 * Pluggable THBWiki custom-extension codec plugged into [UserSettingsCoordinator].
 * Keeps all non-standard THBWiki option keys isolated from MediaWiki core preference logic
 * and guarantees safe fallback defaults whenever keys are absent or malformed.
 */
object ThbCustomPrefsAdapter : RemotePrefsSectionCodec<ThbCustomPrefsSnapshot> {

    override val defaultSnapshot: ThbCustomPrefsSnapshot = ThbCustomPrefsSnapshot(
        contentRating = ContentRatingPolicy(showR15 = false, showR18 = false, showR18G = false),
        selectedAchievementTitleKey = "",
        customValues = emptyMap()
    )

    override fun decode(rawOptions: Map<String, String?>): ThbCustomPrefsSnapshot {
        if (rawOptions.isEmpty()) return defaultSnapshot
        val policy = ContentRatingPolicy(
            showR15 = ThbCustomOptionCatalog.CR_ALLOW_R15.decodeFrom(rawOptions),
            showR18 = ThbCustomOptionCatalog.CR_ALLOW_R18.decodeFrom(rawOptions),
            showR18G = ThbCustomOptionCatalog.CR_ALLOW_R18G.decodeFrom(rawOptions)
        )
        val titleKey = ThbCustomOptionCatalog.ACHIEV_TITLE.decodeFrom(rawOptions)
        val trackedValues = LinkedHashMap<String, String?>()
        for (descriptor in ThbCustomOptionCatalog.allDescriptors) {
            if (rawOptions.containsKey(descriptor.remoteKey)) {
                trackedValues[descriptor.remoteKey] = rawOptions[descriptor.remoteKey]
            }
        }
        return ThbCustomPrefsSnapshot(
            contentRating = policy,
            selectedAchievementTitleKey = titleKey,
            customValues = trackedValues
        )
    }
}

/**
 * Preprocessor and DOM marker inspector for THBWiki `MediaContentRating` HTML output.
 *
 * In `action=parse&prop=text`, MediaContentRating emits:
 * 1. Image wrappers (via `onImageBeforeProduceHTML`):
 *    `<!--cr-r15-<a ...><img ... /></a>-r15-cr-->` (and `r18`, `r18g`)
 * 2. Block range wrappers (via `<rating start="r15" />...<rating end="r15" />`):
 *    `<rating-start-r15></rating-start-r15>...<rating-end-r15></rating-end-r15>`
 *
 * Unwrapping these markers into semantic elements bearing `data-content-rating="r15|r18|r18g"`
 * preserves image URLs and rating tags through Jsoup parsing so native renderers can display
 * frosted safety placeholders and support single-tap temporary reveal without server re-fetches.
 */
object ThbContentRatingHtmlPreprocessor {

    const val ATTR_CONTENT_RATING = "data-content-rating"
    const val CLASS_RATED_INLINE = "thb-content-rated"
    const val CLASS_RATED_BLOCK = "thb-content-rated-block"

    private val COMMENT_WRAPPER_REGEX = Regex(
        pattern = """<!--cr-(r15|r18g|r18)-(.*?)-\1-cr-->""",
        options = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    private val TAG_RANGE_REGEX = Regex(
        pattern = """<rating-start-(r15|r18g|r18)></rating-start-\1>(.*?)<rating-end-\1></rating-end-\1>""",
        options = setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )

    fun preprocess(html: String): String {
        if (html.isBlank()) return html
        val hasCommentMarker = html.contains("<!--cr-", ignoreCase = true)
        val hasTagMarker = html.contains("<rating-start-", ignoreCase = true)
        if (!hasCommentMarker && !hasTagMarker) return html

        var processed = html
        if (hasCommentMarker) {
            processed = COMMENT_WRAPPER_REGEX.replace(processed) { match ->
                val ratingToken = match.groupValues[1].lowercase()
                val innerHtml = match.groupValues[2]
                """<span class="$CLASS_RATED_INLINE" $ATTR_CONTENT_RATING="$ratingToken">$innerHtml</span>"""
            }
        }
        if (hasTagMarker) {
            processed = TAG_RANGE_REGEX.replace(processed) { match ->
                val ratingToken = match.groupValues[1].lowercase()
                val innerHtml = match.groupValues[2]
                """<div class="$CLASS_RATED_BLOCK" $ATTR_CONTENT_RATING="$ratingToken">$innerHtml</div>"""
            }
        }
        return processed
    }

    /**
     * Resolves the highest applicable [ContentRatingLevel] on [element] or any ancestor marker.
     */
    fun extractContentRating(element: Element?): ContentRatingLevel {
        if (element == null) return ContentRatingLevel.NONE
        val direct = ContentRatingLevel.fromToken(element.attr(ATTR_CONTENT_RATING))
        if (direct.isRestricted) return direct

        val ratedAncestor = element.closest("[$ATTR_CONTENT_RATING]")
        if (ratedAncestor != null) {
            val ancestorLevel = ContentRatingLevel.fromToken(ratedAncestor.attr(ATTR_CONTENT_RATING))
            if (ancestorLevel.isRestricted) return ancestorLevel
        }

        // Defensive check for any class-based rating wrappers (e.g. `content-rating-r18`)
        var cur: Element? = element
        while (cur != null) {
            for (cls in cur.classNames()) {
                val lower = cls.lowercase()
                when {
                    lower == "content-rating-r18g" || lower == "cr-r18g" -> return ContentRatingLevel.R18G
                    lower == "content-rating-r18" || lower == "cr-r18" -> return ContentRatingLevel.R18
                    lower == "content-rating-r15" || lower == "cr-r15" -> return ContentRatingLevel.R15
                }
            }
            cur = cur.parent()
        }
        return ContentRatingLevel.NONE
    }

    private val TEXT_R18G_REGEX = Regex("""(?<![a-z0-9])r\s*[-－]?\s*18\s*g(?![a-z0-9])""", RegexOption.IGNORE_CASE)
    private val TEXT_R18_REGEX = Regex("""(?<![a-z0-9])r\s*[-－]?\s*18(?![a-z0-9g])""", RegexOption.IGNORE_CASE)
    private val TEXT_R15_REGEX = Regex("""(?<![a-z0-9])r\s*[-－]?\s*15(?![a-z0-9])""", RegexOption.IGNORE_CASE)

    /**
     * Fallback content-rating detector for card metadata text (e.g. `漫画（R18）`, `画集（R-15）`)
     * when a template emits rating text without wrapping the thumbnail in `<!--cr-...-->`.
     */
    fun extractRatingFromText(text: String?): ContentRatingLevel {
        if (text.isNullOrBlank()) return ContentRatingLevel.NONE
        return when {
            TEXT_R18G_REGEX.containsMatchIn(text) -> ContentRatingLevel.R18G
            TEXT_R18_REGEX.containsMatchIn(text) -> ContentRatingLevel.R18
            TEXT_R15_REGEX.containsMatchIn(text) -> ContentRatingLevel.R15
            else -> ContentRatingLevel.NONE
        }
    }
}

// =================================================================================================
// THBWiki Achievements & Titles Models, Parsers, and Gateway
// =================================================================================================

@Immutable
data class AchievementAccountSummary(
    val level: Int? = null,
    val score: Int? = null,
    val nextLevelScore: Int? = null,
    val progressPercent: Int? = null,
    val achievementCount: Int? = null,
    val currentTitleName: String? = null,
    val currentTitleDescription: String? = null,
    val currentTitleImageUrl: String? = null
) {
    val progressFraction: Float
        get() = when {
            score != null && nextLevelScore != null && nextLevelScore > 0 ->
                (score.toFloat() / nextLevelScore.toFloat()).coerceIn(0f, 1f)
            progressPercent != null -> (progressPercent / 100f).coerceIn(0f, 1f)
            else -> 0f
        }
}

@Immutable
data class AchievementTitleOption(
    val key: String,
    val displayName: String,
    val description: String = "",
    val iconUrl: String? = null,
    val isNone: Boolean = key.isBlank()
)

@Immutable
enum class AchievementStageStatus {
    ACHIEVED,
    ACTIVE,
    LOCKED
}

@Immutable
data class AchievementStageBadge(
    val stageNumber: Int,
    val status: AchievementStageStatus,
    val title: String = "",
    val description: String = "",
    val scoreText: String = "",
    val awardDateText: String = ""
)

@Immutable
data class AchievementProgressItem(
    val id: String,
    val name: String,
    val description: String,
    val iconUrl: String? = null,
    val currentCount: Int? = null,
    val targetCount: Int? = null,
    val progressPercent: Int? = null,
    val progressText: String = "",
    val isCompleted: Boolean = false,
    val stages: List<AchievementStageBadge> = emptyList(),
    val achieversText: String = "",
    val tags: List<String> = emptyList()
) {
    val progressFraction: Float
        get() = when {
            progressPercent != null -> (progressPercent / 100f).coerceIn(0f, 1f)
            currentCount != null && targetCount != null && targetCount > 0 ->
                (currentCount.toFloat() / targetCount.toFloat()).coerceIn(0f, 1f)
            isCompleted -> 1f
            else -> 0f
        }

    val hasAchievedAnyStage: Boolean
        get() = isCompleted || stages.any { it.status == AchievementStageStatus.ACHIEVED }
}

@Immutable
data class ParsedPreferencesAchievements(
    val titleOptions: List<AchievementTitleOption> = emptyList(),
    val selectedTitleKey: String = "",
    val achievements: List<AchievementProgressItem> = emptyList(),
    val foundSection: Boolean = false
)

@Immutable
data class TitlesAndAchievementsPayload(
    val summary: AchievementAccountSummary? = null,
    val titleOptions: List<AchievementTitleOption> = emptyList(),
    val selectedTitleKey: String = "",
    val achievements: List<AchievementProgressItem> = emptyList(),
    val preferencesWallAvailable: Boolean = false,
    val fallbackNotice: String? = null
)

interface ThbAchievementsGateway {
    suspend fun loadTitlesAndAchievements(
        currentSelectedTitleKey: String,
        forceRefresh: Boolean = false
    ): TitlesAndAchievementsPayload
}

/**
 * Pure-JVM testable parser & network gateway for THBWiki `Achievements` extension.
 *
 * Combines:
 * 1. `action=query&meta=achievementinfo&aiprop=achievementcount|avatar|level|score|titledesc|titleimage|titlename`
 *    (JSON API — reliable even when `Special:Preferences` HTML is rate-limited or gated).
 * 2. Authenticated `特殊:参数设置` HTML (`#mw-prefsection-achievements`, matching exact DOM output of
 *    `arumi-s/mediawiki-extensions-Achievements` `AchievementsHooks::onGetPreferences` & `buildAchievBlock`).
 */
class ThbAchievementsApi(
    private val okHttpClient: OkHttpClient,
    private val apiBaseUrlProvider: () -> String = { ThbWikiSiteConfig.API_BASE },
    private val siteBaseUrlProvider: () -> String = { ThbWikiSiteConfig.SITE_BASE },
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true }
) : ThbAchievementsGateway {

    override suspend fun loadTitlesAndAchievements(
        currentSelectedTitleKey: String,
        forceRefresh: Boolean
    ): TitlesAndAchievementsPayload = coroutineScope {
        val summaryDeferred = async {
            runCatching { fetchAchievementInfo(forceRefresh) }.getOrNull()
        }
        val prefsHtmlDeferred = async {
            runCatching { fetchPreferencesHtml(forceRefresh) }
        }

        val summary = summaryDeferred.await()
        val prefsHtmlResult = prefsHtmlDeferred.await()

        val parsedPrefs = prefsHtmlResult.getOrNull()?.let { html ->
            withContext(Dispatchers.Default) {
                parsePreferencesAchievementsHtml(
                    html = html,
                    fallbackSelectedKey = currentSelectedTitleKey
                )
            }
        }

        if (parsedPrefs != null && parsedPrefs.foundSection) {
            val mergedOptions = ensureNoneOptionFirst(
                options = parsedPrefs.titleOptions,
                currentSelectedKey = currentSelectedTitleKey.ifBlank { parsedPrefs.selectedTitleKey },
                summary = summary
            )
            TitlesAndAchievementsPayload(
                summary = summary,
                titleOptions = mergedOptions,
                selectedTitleKey = currentSelectedTitleKey.ifBlank { parsedPrefs.selectedTitleKey },
                achievements = parsedPrefs.achievements,
                preferencesWallAvailable = parsedPrefs.achievements.isNotEmpty() || parsedPrefs.titleOptions.size > 1,
                fallbackNotice = null
            )
        } else {
            val fallbackOptions = buildFallbackTitleOptions(
                currentSelectedKey = currentSelectedTitleKey,
                summary = summary
            )
            val err = prefsHtmlResult.exceptionOrNull()
            val notice = when {
                err != null && err.message?.contains("468") == true ->
                    "站点浏览器校验暂未返回完整成就墙，已展示账号成就概览；可重试或在浏览器中查看完整列表。"
                err != null ->
                    "未能加载完整成就列表，已保留基础概览与头衔重置功能。"
                else ->
                    "当前账号页面未返回成就进度墙，可在浏览器中打开参数设置查看完整记录。"
            }
            TitlesAndAchievementsPayload(
                summary = summary,
                titleOptions = fallbackOptions,
                selectedTitleKey = currentSelectedTitleKey,
                achievements = emptyList(),
                preferencesWallAvailable = false,
                fallbackNotice = notice
            )
        }
    }

    private suspend fun fetchAchievementInfo(forceRefresh: Boolean): AchievementAccountSummary? =
        withContext(Dispatchers.IO) {
            val url = apiBaseUrlProvider().toHttpUrl().newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("meta", "achievementinfo")
                .addQueryParameter(
                    "aiprop",
                    "achievementcount|avatar|level|score|titledesc|titleimage|titlename"
                )
                .addQueryParameter("format", "json")
                .addQueryParameter("formatversion", "2")
                .build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", ThbWikiSiteConfig.USER_AGENT)
                .header("Referer", ThbWikiSiteConfig.REFERER)
                .header("Accept", "application/json")
                .apply { if (forceRefresh) cacheControl(CacheControl.FORCE_NETWORK) }
                .build()
            okHttpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}: ${response.message}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val root = json.parseToJsonElement(body).jsonObject
                parseAchievementInfoJson(root)
            }
        }

    private suspend fun fetchPreferencesHtml(forceRefresh: Boolean): String =
        withContext(Dispatchers.IO) {
            val base = siteBaseUrlProvider().trimEnd('/')
            val url = "$base/%E7%89%B9%E6%AE%8A:%E5%8F%82%E6%95%B0%E8%AE%BE%E7%BD%AE"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_COMPAT_USER_AGENT)
                .header("Referer", ThbWikiSiteConfig.REFERER)
                .header("Accept", "text/html,application/xhtml+xml")
                .apply { if (forceRefresh) cacheControl(CacheControl.FORCE_NETWORK) }
                .build()
            okHttpClient.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("HTTP ${response.code}: ${response.message}")
                }
                response.body?.string().orEmpty()
            }
        }

    companion object {
        private const val BROWSER_COMPAT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

        private val PROG_TEXT_REGEX = Regex("""(\d+)\s*/\s*(\d+)(?:\s*\(\s*(\d+)\s*%\s*\))?""")
        private val WIDTH_PERCENT_REGEX = Regex("""width\s*:\s*(\d+(?:\.\d+)?)\s*%""", RegexOption.IGNORE_CASE)
        private val SCORE_LINE_REGEX = Regex("""分数[：:]\s*([^\n<]+)""")
        private val DATE_LINE_REGEX = Regex("""达成日期[：:]\s*(.+)""", RegexOption.DOT_MATCHES_ALL)

        /**
         * Level threshold formula documented on `帮助:成就扩展`:
         * `requiredScore(level) = level * (level + 2) * 10` (Lv.1=30, Lv.2=80, ..., Lv.8=800).
         */
        fun requiredScoreForLevel(level: Int): Int {
            if (level <= 0) return 0
            return level * (level + 2) * 10
        }

        fun parseAchievementInfoJson(root: JsonObject): AchievementAccountSummary? {
            val info = root["query"]?.jsonObject?.get("achievementinfo")?.jsonObject ?: return null
            val level = info["level"]?.jsonPrimitive?.intOrNull
            val score = info["score"]?.jsonPrimitive?.intOrNull
            val count = info["achievementcount"]?.jsonPrimitive?.intOrNull
            val rawTitleName = info["titlename"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() && it != "false" }
            val rawTitleDesc = info["titledesc"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() && it != "false" }
            val rawTitleImage = info["titleimage"]?.jsonPrimitive?.contentOrNull?.trim()
                ?.takeIf { it.isNotBlank() && it != "false" }
                ?.let { ThbWikiSiteConfig.resolveRelativeOrMediaUrl(it) }

            val nextLevelScore = level?.let { lv ->
                requiredScoreForLevel(lv + 1)
            }
            val currentFloor = level?.let { requiredScoreForLevel(it) } ?: 0
            val progressPct = if (score != null && nextLevelScore != null && nextLevelScore > currentFloor) {
                (((score - currentFloor).coerceAtLeast(0).toFloat() /
                    (nextLevelScore - currentFloor).toFloat()) * 100f).toInt().coerceIn(0, 100)
            } else if (score != null && nextLevelScore != null && nextLevelScore > 0) {
                ((score.toFloat() / nextLevelScore.toFloat()) * 100f).toInt().coerceIn(0, 100)
            } else {
                null
            }

            if (level == null && score == null && count == null && rawTitleName == null) {
                return null
            }

            return AchievementAccountSummary(
                level = level,
                score = score,
                nextLevelScore = nextLevelScore,
                progressPercent = progressPct,
                achievementCount = count,
                currentTitleName = rawTitleName?.let(::stripTitleAngleBrackets),
                currentTitleDescription = rawTitleDesc?.let(::cleanPlainHtml),
                currentTitleImageUrl = rawTitleImage
            )
        }

        /**
         * Parses `#mw-prefsection-achievements` from THBWiki `特殊:参数设置` HTML.
         * Safely returns `foundSection = false` if the HTML is missing, gated, or structurally changed.
         */
        fun parsePreferencesAchievementsHtml(
            html: String,
            fallbackSelectedKey: String = ""
        ): ParsedPreferencesAchievements {
            if (html.isBlank()) return ParsedPreferencesAchievements()
            val doc = Jsoup.parse(html)
            val section = doc.selectFirst("#mw-prefsection-achievements")
                ?: doc.selectFirst("[id*=prefsection-achievements]")
            val titleInputs = (section ?: doc).select("input[name=wpachievtitle], input[name='wpachievtitle']")
            val achievItems = (section ?: doc).select(".achiev-item")

            if (section == null && titleInputs.isEmpty() && achievItems.isEmpty()) {
                return ParsedPreferencesAchievements()
            }

            var selectedKey = fallbackSelectedKey.trim()
            val titleOptions = mutableListOf<AchievementTitleOption>()
            val seenKeys = HashSet<String>()

            for (input in titleInputs) {
                val value = input.attr("value").trim()
                if (!seenKeys.add(value)) continue
                if (input.hasAttr("checked")) {
                    selectedKey = value
                }
                val labelEl = findAssociatedLabel(input, section ?: doc)
                val rawLabelText = labelEl?.text()?.trim().orEmpty()
                val titleAnchor = labelEl?.selectFirst("a.achievtitle")
                val displayName = when {
                    value.isBlank() -> rawLabelText.ifBlank { "不显示" }
                    else -> stripTitleAngleBrackets(
                        titleAnchor?.text()?.trim()?.ifBlank { rawLabelText } ?: rawLabelText
                    ).ifBlank { value }
                }
                val description = titleAnchor?.attr("title")?.let(::cleanPlainHtml).orEmpty()
                val iconUrl = titleAnchor?.attr("src")?.trim()?.takeIf { it.isNotBlank() }
                    ?.let { ThbWikiSiteConfig.resolveRelativeOrMediaUrl(it) }

                titleOptions += AchievementTitleOption(
                    key = value,
                    displayName = displayName,
                    description = description,
                    iconUrl = iconUrl,
                    isNone = value.isBlank()
                )
            }

            val parsedAchievements = achievItems.mapIndexedNotNull { index, itemEl ->
                parseAchievementItemElement(itemEl, index)
            }

            return ParsedPreferencesAchievements(
                titleOptions = titleOptions,
                selectedTitleKey = selectedKey,
                achievements = parsedAchievements,
                foundSection = section != null || titleOptions.isNotEmpty() || parsedAchievements.isNotEmpty()
            )
        }

        private fun findAssociatedLabel(input: Element, root: Element): Element? {
            val id = input.id()
            if (id.isNotBlank()) {
                root.selectFirst("label[for=$id]")?.let { return it }
            }
            val parent = input.parent()
            if (parent != null && parent.tagName().equals("label", ignoreCase = true)) {
                return parent
            }
            val next = input.nextElementSibling()
            if (next != null && next.tagName().equals("label", ignoreCase = true)) {
                return next
            }
            return parent?.selectFirst("label")
        }

        private fun parseAchievementItemElement(itemEl: Element, index: Int): AchievementProgressItem? {
            val name = itemEl.selectFirst(".achiev-name")?.text()?.trim().orEmpty()
            if (name.isBlank()) return null

            val desc = itemEl.selectFirst(".achiev-desc")?.text()?.trim().orEmpty()
            val iconUrl = itemEl.selectFirst(".achiev-image img")?.attr("src")?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { ThbWikiSiteConfig.resolveRelativeOrMediaUrl(it) }

            val barFill = itemEl.selectFirst(".achiev-barfill")
            val barText = itemEl.selectFirst(".achiev-bartext")?.text()?.trim().orEmpty()
                .ifBlank { itemEl.selectFirst(".achiev-bar")?.attr("title")?.trim().orEmpty() }
            val barComplete = barFill?.hasClass("achiev-barfill-c") == true

            val progMatch = PROG_TEXT_REGEX.find(barText)
            val currentCount = progMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
            val targetCount = progMatch?.groupValues?.getOrNull(2)?.toIntOrNull()
            val parsedPercent = progMatch?.groupValues?.getOrNull(3)?.toIntOrNull()
                ?: barFill?.attr("style")?.let { style ->
                    WIDTH_PERCENT_REGEX.find(style)?.groupValues?.getOrNull(1)?.toDoubleOrNull()?.toInt()
                }
                ?: if (currentCount != null && targetCount != null && targetCount > 0) {
                    ((currentCount.toFloat() / targetCount.toFloat()) * 100f).toInt().coerceIn(0, 100)
                } else null

            val stages = itemEl.select(".achiev-stage .achiev-block").mapIndexed { stageIdx, blockEl ->
                val stageNum = blockEl.text().trim().toIntOrNull() ?: (stageIdx + 1)
                val status = when {
                    blockEl.hasClass("achiev-block-c") -> AchievementStageStatus.ACHIEVED
                    blockEl.hasClass("achiev-block-a") -> AchievementStageStatus.ACTIVE
                    else -> AchievementStageStatus.LOCKED
                }
                parseStageBadge(stageNum, status, blockEl.attr("title"))
            }

            // Extract footnote tags & achievers count from `.achiev-note`
            val noteText = itemEl.selectFirst(".achiev-body > .achiev-note, .achiev-note")?.text()?.trim().orEmpty()
            var achieversText = ""
            val tags = mutableListOf<String>()
            if (noteText.isNotBlank()) {
                noteText.split("｜", "|").map { it.trim() }.filter { it.isNotBlank() }.forEach { part ->
                    if (part.startsWith("达成人数")) {
                        achieversText = part
                    } else {
                        tags += part
                    }
                }
            }

            val allStagesAchieved = stages.isNotEmpty() && stages.all { it.status == AchievementStageStatus.ACHIEVED }
            val isCompleted = barComplete || allStagesAchieved || (parsedPercent != null && parsedPercent >= 100)

            return AchievementProgressItem(
                id = "achiev_${index}_${name.hashCode()}",
                name = name,
                description = desc,
                iconUrl = iconUrl,
                currentCount = currentCount,
                targetCount = targetCount,
                progressPercent = parsedPercent?.coerceIn(0, 100),
                progressText = barText,
                isCompleted = isCompleted,
                stages = stages,
                achieversText = achieversText,
                tags = tags.distinct()
            )
        }

        private fun parseStageBadge(
            stageNumber: Int,
            status: AchievementStageStatus,
            rawTooltipHtml: String
        ): AchievementStageBadge {
            if (rawTooltipHtml.isBlank()) {
                return AchievementStageBadge(stageNumber = stageNumber, status = status)
            }
            val normalized = rawTooltipHtml
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<div[^>]*>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("</div>", RegexOption.IGNORE_CASE), "\n")
            val plain = Jsoup.parse(normalized).wholeText()
            val lines = plain.lines().map { it.trim() }.filter { it.isNotBlank() }

            val title = lines.getOrNull(0).orEmpty()
            val desc = lines.getOrNull(1)?.takeUnless {
                it.startsWith("分数") || it.startsWith("达成日期") || it == "未达成"
            }.orEmpty()
            val scoreText = SCORE_LINE_REGEX.find(plain)?.groupValues?.getOrNull(1)?.trim().orEmpty()
            val awardDate = when {
                plain.contains("未达成") -> "未达成"
                else -> DATE_LINE_REGEX.find(plain)?.groupValues?.getOrNull(1)
                    ?.lines()?.map { it.trim() }?.filter { it.isNotBlank() }?.joinToString(" / ")
                    .orEmpty()
            }

            return AchievementStageBadge(
                stageNumber = stageNumber,
                status = status,
                title = title,
                description = desc,
                scoreText = scoreText,
                awardDateText = awardDate
            )
        }

        private fun ensureNoneOptionFirst(
            options: List<AchievementTitleOption>,
            currentSelectedKey: String,
            summary: AchievementAccountSummary?
        ): List<AchievementTitleOption> {
            val out = mutableListOf<AchievementTitleOption>()
            val existingNone = options.firstOrNull { it.isNone || it.key.isBlank() }
            out += existingNone ?: AchievementTitleOption(key = "", displayName = "不显示", isNone = true)
            options.filterNot { it.isNone || it.key.isBlank() }.forEach { out += it }
            if (currentSelectedKey.isNotBlank() && out.none { it.key == currentSelectedKey }) {
                out += AchievementTitleOption(
                    key = currentSelectedKey,
                    displayName = summary?.currentTitleName?.takeIf { it.isNotBlank() } ?: currentSelectedKey,
                    description = summary?.currentTitleDescription.orEmpty(),
                    iconUrl = summary?.currentTitleImageUrl,
                    isNone = false
                )
            }
            return out
        }

        private fun buildFallbackTitleOptions(
            currentSelectedKey: String,
            summary: AchievementAccountSummary?
        ): List<AchievementTitleOption> {
            val list = mutableListOf(
                AchievementTitleOption(key = "", displayName = "不显示", isNone = true)
            )
            if (currentSelectedKey.isNotBlank()) {
                list += AchievementTitleOption(
                    key = currentSelectedKey,
                    displayName = summary?.currentTitleName?.takeIf { it.isNotBlank() } ?: currentSelectedKey,
                    description = summary?.currentTitleDescription.orEmpty(),
                    iconUrl = summary?.currentTitleImageUrl,
                    isNone = false
                )
            }
            return list
        }

        fun stripTitleAngleBrackets(raw: String): String =
            raw.trim().removePrefix("〈").removeSuffix("〉").removePrefix("<").removeSuffix(">").trim()

        private fun cleanPlainHtml(raw: String): String =
            Jsoup.parse(raw).text().trim()
    }
}
