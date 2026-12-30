package cc.thbwiki.reader.data.model

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.Period
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Immutable
enum class WikiUserAccountKind {
    REGISTERED,
    IP_ADDRESS,
    ANONYMOUS_GUEST,
    MISSING
}

@Immutable
enum class UserGroupTier(val sortOrder: Int) {
    ADMIN(0),
    EDITOR(1),
    SPECIAL(2),
    BOT(3),
    MEMBER(4)
}

@Immutable
data class WikiUserGroupBadge(
    val key: String,
    val label: String,
    val tier: UserGroupTier
)

@Immutable
data class WikiUserInfo(
    val userId: Int = 0,
    val username: String,
    val editCount: Int? = null,
    val registrationIso: String? = null,
    val groups: List<String> = emptyList(),
    val gender: String = "unknown",
    val accountKind: WikiUserAccountKind = WikiUserAccountKind.REGISTERED
) {
    val avatarUrl: String
        get() = ThbWikiSiteConfig.avatarUrl(if (accountKind == WikiUserAccountKind.REGISTERED) userId else 0)

    val badges: List<WikiUserGroupBadge>
        get() = WikiUserGroupCatalog.resolveBadges(groups, accountKind)

    val isPrivilegedStaff: Boolean
        get() = badges.any { it.tier == UserGroupTier.ADMIN || it.tier == UserGroupTier.EDITOR }

    val isBot: Boolean
        get() = badges.any { it.tier == UserGroupTier.BOT }
}

@Immutable
data class UserContributionItem(
    val revId: Long = 0L,
    val title: String,
    val namespace: Int = 0,
    val timestampIso: String = "",
    val comment: String = "",
    val sizeDiff: Int? = null,
    val isNewPage: Boolean = false,
    val isMinor: Boolean = false,
    val parentId: Long = 0L
)

@Immutable
data class UserContributionsPage(
    val items: List<UserContributionItem> = emptyList(),
    val nextContinue: String? = null
)

@Immutable
sealed interface UserPageContentState {
    @Immutable
    data object Loading : UserPageContentState

    @Immutable
    data object NotCreated : UserPageContentState

    @Immutable
    data class Loaded(
        val pageTitle: String,
        val displayTitle: String,
        val leadBlocks: List<WikiBlock> = emptyList(),
        val sections: List<WikiParsedSection> = emptyList(),
        val footnotes: Map<String, WikiFootnote> = emptyMap(),
        val categories: List<String> = emptyList()
    ) : UserPageContentState {
        val hasRenderableContent: Boolean
            get() = leadBlocks.isNotEmpty() || sections.any { it.blocks.isNotEmpty() || it.section.title.isNotBlank() }
    }

    @Immutable
    data class Error(val message: String) : UserPageContentState
}

@Immutable
data class LoadedUserProfile(
    val userInfo: WikiUserInfo,
    val contributions: List<UserContributionItem> = emptyList(),
    val contributionsContinue: String? = null,
    val userPageState: UserPageContentState = UserPageContentState.NotCreated
)

/**
 * Achievement & title metadata parsed from THBWiki's SocialProfile (`#user-page-left`).
 */
@Immutable
data class UserAchievementInfo(
    val currentTitle: String? = null,
    val currentTitleDescription: String? = null,
    val achievementCount: Int? = null,
    val level: Int? = null,
    val currentScore: Int? = null,
    val nextLevelScore: Int? = null,
    val progressPercent: Int? = null,
    val rawScoreText: String? = null
) {
    val hasAnyData: Boolean
        get() = !currentTitle.isNullOrBlank() ||
            achievementCount != null ||
            level != null ||
            currentScore != null ||
            !rawScoreText.isNullOrBlank()

    val hasProgressBarData: Boolean
        get() = level != null ||
            achievementCount != null ||
            currentScore != null ||
            progressPercent != null

    val normalizedProgressFraction: Float
        get() = when {
            progressPercent != null -> progressPercent.coerceIn(0, 100) / 100f
            currentScore != null && nextLevelScore != null && nextLevelScore > 0 ->
                (currentScore.toFloat() / nextLevelScore.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

@Immutable
data class UserSocialRelationItem(
    val username: String,
    val avatarUrl: String,
    val userId: Int = 0
)

@Immutable
data class UserProfileInfoField(
    val label: String,
    val value: String,
    val linkUrl: String? = null,
    val wikiTarget: String? = null
)

@Immutable
enum class UserSocialActivityKind {
    FRIEND,
    FOE,
    GIFT,
    EDIT,
    COMMENT,
    OTHER
}

@Immutable
data class UserSocialActivityItem(
    val kind: UserSocialActivityKind = UserSocialActivityKind.OTHER,
    val summary: String,
    val targetUsername: String? = null,
    val relativeTime: String = "",
    val detailText: String? = null
)

@Immutable
data class UserSocialProfileData(
    val achievement: UserAchievementInfo? = null,
    val friends: List<UserSocialRelationItem> = emptyList(),
    val totalFriendsCount: Int? = null,
    val friendsAllUrl: String? = null,
    val foes: List<UserSocialRelationItem> = emptyList(),
    val totalFoesCount: Int? = null,
    val foesAllUrl: String? = null,
    val aboutMe: String? = null,
    val personalInfo: List<UserProfileInfoField> = emptyList(),
    val interestFields: List<UserProfileInfoField> = emptyList(),
    val recentActivities: List<UserSocialActivityItem> = emptyList(),
    val userPageId: Int = 0,
    val hasUserWikiLink: Boolean = false
) {
    val hasSocialContent: Boolean
        get() = (achievement?.hasAnyData == true) ||
            friends.isNotEmpty() ||
            !aboutMe.isNullOrBlank() ||
            personalInfo.isNotEmpty() ||
            interestFields.isNotEmpty() ||
            recentActivities.isNotEmpty()
}

/**
 * Additional user profile data fetched independently from [UserProfileExtraApi]:
 * SocialProfile HTML sections, `用户Wiki:<name>` (NS 200) native AST, and `用户:<name>` pageId
 * for FlowThread visitor comments.
 */
@Immutable
data class UserProfileExtras(
    val socialProfile: UserSocialProfileData? = null,
    val userWikiPageState: UserPageContentState = UserPageContentState.NotCreated,
    val userPageId: Int = 0,
    val userWikiPageTitle: String? = null
)

@Immutable
enum class RevisionDiffLineKind {
    CONTEXT,
    DELETED,
    ADDED
}

@Immutable
data class RevisionDiffInlineSpan(
    val text: String,
    val isEmphasized: Boolean = false
)

@Immutable
data class RevisionDiffLine(
    val kind: RevisionDiffLineKind,
    val spans: List<RevisionDiffInlineSpan> = emptyList()
) {
    val plainText: String
        get() = spans.joinToString("") { it.text }
}

@Immutable
data class RevisionDiffHunk(
    val header: String,
    val oldLineLabel: String = "",
    val newLineLabel: String = "",
    val lines: List<RevisionDiffLine> = emptyList()
)

@Immutable
data class RevisionDiffData(
    val title: String,
    val revId: Long,
    val parentId: Long,
    val user: String = "",
    val timestampIso: String = "",
    val comment: String = "",
    val fromSize: Int? = null,
    val toSize: Int? = null,
    val sizeDiff: Int? = null,
    val isNewPage: Boolean = false,
    val isEmptyDiff: Boolean = false,
    val hunks: List<RevisionDiffHunk> = emptyList(),
    val addedLineCount: Int = 0,
    val deletedLineCount: Int = 0
) {
    val browserDiffUrl: String
        get() = when {
            parentId > 0L && revId > 0L -> "${ThbWikiSiteConfig.INDEX_URL}?diff=$revId&oldid=$parentId"
            revId > 0L && isNewPage -> "${ThbWikiSiteConfig.INDEX_URL}?oldid=$revId"
            revId > 0L -> "${ThbWikiSiteConfig.INDEX_URL}?diff=prev&oldid=$revId"
            else -> ThbWikiSiteConfig.articleUrl(title)
        }
}

/**
 * Maps authentic THBWiki (`thwiki.cc`) MediaWiki user groups to localized display badges
 * and semantic hierarchy tiers.
 */
object WikiUserGroupCatalog {

    private val IMPLICIT_GROUPS = setOf("*", "user", "named", "temp")

    private val KNOWN_GROUPS: Map<String, Pair<String, UserGroupTier>> = mapOf(
        "bureaucrat" to ("权限姬" to UserGroupTier.ADMIN),
        "sysop" to ("管理姬" to UserGroupTier.ADMIN),
        "staff" to ("组织姬" to UserGroupTier.ADMIN),
        "interface-admin" to ("界面管理姬" to UserGroupTier.ADMIN),
        "suppress" to ("监督员" to UserGroupTier.ADMIN),
        "checkuser" to ("用户查核员" to UserGroupTier.ADMIN),
        "textop" to ("词条管理姬" to UserGroupTier.EDITOR),
        "downop" to ("Down站管理姬" to UserGroupTier.EDITOR),
        "tohomoeop" to ("TohoMoe管理姬" to UserGroupTier.EDITOR),
        "smwadministrator" to ("SMW管理" to UserGroupTier.EDITOR),
        "smwcurator" to ("SMW负责人" to UserGroupTier.EDITOR),
        "smweditor" to ("SMW编辑" to UserGroupTier.EDITOR),
        "widgeteditor" to ("微件编辑" to UserGroupTier.EDITOR),
        "testop" to ("测试管理姬" to UserGroupTier.EDITOR),
        "confirm" to ("已认证的少女" to UserGroupTier.SPECIAL),
        "preconfirm" to ("继续努力少女" to UserGroupTier.SPECIAL),
        "tohomoeuser" to ("TohoMoe编辑" to UserGroupTier.SPECIAL),
        "testuser" to ("测试用户" to UserGroupTier.SPECIAL),
        "bot" to ("机器人" to UserGroupTier.BOT),
        "flow-bot" to ("Flow机器人" to UserGroupTier.BOT),
        "autoconfirmed" to ("自动确认用户" to UserGroupTier.MEMBER)
    )

    /**
     * Resolves a single MediaWiki user group key (including implicit `*` / `user`) to its
     * localized THBWiki Chinese display label and governance hierarchy tier.
     */
    fun resolveGroupMeta(rawGroupKey: String): Pair<String, UserGroupTier> {
        val key = rawGroupKey.trim().lowercase(Locale.ROOT)
        return when (key) {
            "*" -> "全部访客" to UserGroupTier.MEMBER
            "user" -> "注册用户" to UserGroupTier.MEMBER
            "push-subscription-manager" -> "推送订阅管理" to UserGroupTier.SPECIAL
            else -> KNOWN_GROUPS[key] ?: (key.ifBlank { "未知用户组" } to UserGroupTier.MEMBER)
        }
    }

    fun resolveBadges(
        rawGroups: List<String>,
        accountKind: WikiUserAccountKind
    ): List<WikiUserGroupBadge> {
        when (accountKind) {
            WikiUserAccountKind.IP_ADDRESS -> {
                return listOf(WikiUserGroupBadge(key = "ip", label = "IP 访客", tier = UserGroupTier.MEMBER))
            }
            WikiUserAccountKind.ANONYMOUS_GUEST -> {
                return listOf(WikiUserGroupBadge(key = "anonymous", label = "匿名访客", tier = UserGroupTier.MEMBER))
            }
            WikiUserAccountKind.MISSING -> {
                return listOf(WikiUserGroupBadge(key = "missing", label = "未注册账号", tier = UserGroupTier.MEMBER))
            }
            WikiUserAccountKind.REGISTERED -> Unit
        }

        val resolved = rawGroups
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() && it !in IMPLICIT_GROUPS }
            .distinct()
            .map { key ->
                val known = KNOWN_GROUPS[key]
                if (known != null) {
                    WikiUserGroupBadge(key = key, label = known.first, tier = known.second)
                } else {
                    WikiUserGroupBadge(key = key, label = key, tier = UserGroupTier.MEMBER)
                }
            }
            .sortedWith(compareBy<WikiUserGroupBadge> { it.tier.sortOrder }.thenBy { it.label })

        // Hide the generic `autoconfirmed` tag when the user already carries elevated/distinctive THBWiki badges
        val hasDistinctiveBadge = resolved.any { it.key != "autoconfirmed" }
        val filtered = if (hasDistinctiveBadge) {
            resolved.filterNot { it.key == "autoconfirmed" }
        } else {
            resolved
        }

        return filtered.ifEmpty {
            listOf(WikiUserGroupBadge(key = "user", label = "注册用户", tier = UserGroupTier.MEMBER))
        }
    }
}

/**
 * Pure Kotlin helpers for classifying THBWiki user identities (registered vs IPv4/IPv6 vs anonymous
 * FlowThread guests) and safely URL-encoding/decoding usernames in Navigation routes.
 */
object WikiUserIdentity {

    private val ANONYMOUS_PLACEHOLDERS = setOf(
        "匿名访客",
        "匿名用户",
        "匿名",
        "游客",
        "anonymous",
        "guest",
        "unknown"
    )

    private val MASKED_IP_REGEX = Regex("""^[0-9a-fA-F.:*]+$""")
    private val IPV4_REGEX = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")
    private val IPV6_CHARS_REGEX = Regex("""^[0-9a-fA-F:]+$""")

    fun normalizeUsername(raw: String): String =
        raw.trim().replace('_', ' ')

    fun isIpv4(raw: String): Boolean {
        val m = IPV4_REGEX.matchEntire(raw.trim()) ?: return false
        return (1..4).all { idx ->
            val part = m.groupValues[idx].toIntOrNull()
            part != null && part in 0..255
        }
    }

    fun isIpv6(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.length < 2 || trimmed.length > 45) return false
        if (!trimmed.contains(':') || !IPV6_CHARS_REGEX.matches(trimmed)) return false
        val doubleColonCount = trimmed.windowed(2).count { it == "::" }
        if (doubleColonCount > 1) return false
        val colonCount = trimmed.count { it == ':' }
        if (colonCount < 2) return false
        val groups = trimmed.split(':').filter { it.isNotEmpty() }
        if (groups.any { it.length > 4 }) return false
        return if (doubleColonCount == 1) groups.size <= 7 else groups.size == 8
    }

    fun isIpAddress(raw: String): Boolean = isIpv4(raw) || isIpv6(raw)

    fun isAnonymousPlaceholder(raw: String): Boolean {
        val normalized = normalizeUsername(raw)
        if (normalized.isBlank()) return true
        if (normalized.lowercase(Locale.ROOT) in ANONYMOUS_PLACEHOLDERS) return true
        // FlowThread may display masked IPs such as `114.114.*.*`
        if (normalized.contains('*') && MASKED_IP_REGEX.matches(normalized) &&
            (normalized.contains('.') || normalized.contains(':'))
        ) {
            return true
        }
        return false
    }

    fun classifyInitial(username: String, userId: Int): WikiUserAccountKind {
        val normalized = normalizeUsername(username)
        return when {
            isAnonymousPlaceholder(normalized) -> WikiUserAccountKind.ANONYMOUS_GUEST
            isIpAddress(normalized) -> WikiUserAccountKind.IP_ADDRESS
            userId > 0 -> WikiUserAccountKind.REGISTERED
            else -> WikiUserAccountKind.REGISTERED
        }
    }

    fun isCommentGuestOrIp(comment: FlowThreadComment): Boolean {
        if (comment.userId <= 0) return true
        val kind = classifyInitial(comment.username, comment.userId)
        return kind == WikiUserAccountKind.IP_ADDRESS || kind == WikiUserAccountKind.ANONYMOUS_GUEST
    }

    /**
     * Percent-encodes any THBWiki username (Chinese, spaces, `/`, `?`, `#`, `%`, `+`, IPv6 `:`)
     * into an RFC-3986-safe single-segment string for Navigation Compose routes.
     */
    fun encodeRouteUsername(username: String): String {
        val trimmed = username.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            URLEncoder.encode(trimmed, "UTF-8").replace("+", "%20")
        }.getOrDefault(trimmed)
    }

    /**
     * Reverses [encodeRouteUsername], preserving literal `+` characters if present.
     */
    fun decodeRouteUsername(encoded: String): String {
        if (encoded.isEmpty()) return ""
        return runCatching {
            URLDecoder.decode(encoded.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(encoded)
    }

    /**
     * If [rawTarget] points directly to a root user page (`用户:Name` or `User:Name`, excluding subpages
     * like `用户:Name/沙盒` and talk pages `用户讨论:Name`), extracts and returns `Name`; otherwise null.
     */
    fun extractDirectUserPageName(rawTarget: String): String? {
        val pageTitle = WikiTargetRef.parse(rawTarget).pageTitle.trim()
        val rawName = when {
            pageTitle.startsWith("用户:") -> pageTitle.removePrefix("用户:")
            pageTitle.startsWith("User:", ignoreCase = true) -> pageTitle.substring(5)
            else -> return null
        }.trim()
        if (rawName.isBlank() || rawName.contains('/')) return null
        return normalizeUsername(rawName)
    }
}

/**
 * Pure JVM-testable formatters for THBWiki user profile stats, tenure, contribution timestamps,
 * edit summaries, and byte diffs.
 */
object UserProfileFormatters {

    private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
    private val FULL_DATETIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.CHINA)
    private val SHORT_DATETIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm", Locale.CHINA)
    private val SECTION_COMMENT_REGEX = Regex("""^/\*\s*(.*?)\s*\*/\s*(.*)$""")

    fun formatRegistrationDate(iso: String?, zoneId: ZoneId = ZoneId.systemDefault()): String {
        val instant = parseInstant(iso) ?: return "未知"
        return DATE_FORMATTER.format(instant.atZone(zoneId))
    }

    fun formatTenureDuration(
        registrationIso: String?,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val regInstant = parseInstant(registrationIso) ?: return "早期编者"
        val regDate = regInstant.atZone(zoneId).toLocalDate()
        val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        if (regDate.isAfter(nowDate)) return "刚刚加入"

        val period = Period.between(regDate, nowDate)
        return when {
            period.years >= 1 && period.months > 0 -> "${period.years} 年 ${period.months} 个月"
            period.years >= 1 -> "${period.years} 年"
            period.months >= 1 -> "${period.months} 个月"
            period.days >= 1 -> "${period.days} 天"
            else -> "今日加入"
        }
    }

    fun formatContributionTime(
        iso: String?,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val instant = parseInstant(iso) ?: return ""
        val nowInstant = Instant.ofEpochMilli(nowMillis)
        val deltaSec = Duration.between(instant, nowInstant).seconds
        if (deltaSec in 0..59) return "刚刚"
        if (deltaSec in 60..3599) return "${deltaSec / 60} 分钟前"
        if (deltaSec in 3600..86399) return "${deltaSec / 3600} 小时前"
        if (deltaSec in 86400..(7 * 86400 - 1)) return "${deltaSec / 86400} 天前"

        val zoned = instant.atZone(zoneId)
        val nowYear = nowInstant.atZone(zoneId).year
        return if (zoned.year == nowYear) {
            SHORT_DATETIME_FORMATTER.format(zoned)
        } else {
            FULL_DATETIME_FORMATTER.format(zoned)
        }
    }

    fun formatSizeDiff(sizeDiff: Int?): String = when {
        sizeDiff == null -> "—"
        sizeDiff > 0 -> "+$sizeDiff"
        else -> sizeDiff.toString()
    }

    fun formatEditCount(editCount: Int?): String {
        if (editCount == null || editCount < 0) return "—"
        return NumberFormat.getIntegerInstance(Locale.US).format(editCount)
    }

    fun formatGenderLabel(gender: String?): String? = when (gender?.trim()?.lowercase(Locale.ROOT)) {
        "male" -> "♂ 男"
        "female" -> "♀ 女"
        else -> null
    }

    /**
     * Splits a MediaWiki auto-section summary like `/* 人物设定 */ 补充官方出处` into
     * `sectionTitle = "人物设定"` and `body = "补充官方出处"`.
     */
    fun parseEditComment(rawComment: String): Pair<String?, String> {
        val trimmed = rawComment.trim()
        if (trimmed.isEmpty()) return null to ""
        val match = SECTION_COMMENT_REGEX.matchEntire(trimmed) ?: return null to trimmed
        val section = match.groupValues[1].trim().takeIf { it.isNotEmpty() }
        val body = match.groupValues[2].trim()
        return section to body
    }

    private fun parseInstant(iso: String?): Instant? {
        val cleaned = iso?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Instant.parse(cleaned) }.getOrNull()
    }
}
