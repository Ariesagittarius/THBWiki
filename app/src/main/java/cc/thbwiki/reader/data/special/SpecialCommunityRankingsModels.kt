package cc.thbwiki.reader.data.special

import androidx.compose.runtime.Immutable
import java.io.IOException
import java.util.Locale

/**
 * Active leaderboard scope for `特殊:用户排行榜` (`TopUsers`) & `特殊:新近用户排行榜` (`TopUsersRecent`).
 */
enum class TopUsersPeriod(
    val id: String,
    val label: String,
    val subtitle: String,
    val canonicalSpecialPath: String,
    val periodQueryParam: String?
) {
    ALL_TIME(
        id = "all",
        label = "总榜",
        subtitle = "社区积分总榜",
        canonicalSpecialPath = "特殊:用户排行榜",
        periodQueryParam = null
    ),
    WEEKLY(
        id = "weekly",
        label = "周榜",
        subtitle = "本周积分榜",
        canonicalSpecialPath = "特殊:新近用户排行榜",
        periodQueryParam = "weekly"
    ),
    MONTHLY(
        id = "monthly",
        label = "月榜",
        subtitle = "本月积分榜",
        canonicalSpecialPath = "特殊:新近用户排行榜",
        periodQueryParam = "monthly"
    );

    companion object {
        fun fromToken(raw: String?): TopUsersPeriod {
            return when (raw?.trim()?.lowercase(Locale.ROOT)) {
                "weekly", "week", "周", "本周" -> WEEKLY
                "monthly", "month", "月", "本月" -> MONTHLY
                else -> ALL_TIME
            }
        }
    }
}

@Immutable
data class TopUserRankItem(
    val rank: Int,
    val username: String,
    val displayName: String,
    val userId: Int = 0,
    val avatarUrl: String = "",
    val points: Long = 0L,
    val formattedPoints: String = "",
    val levelName: String = "",
    val achievementTitle: String? = null,
    val achievementDescription: String? = null
)

@Immutable
data class TopUsersBoardResult(
    val period: TopUsersPeriod,
    val items: List<TopUserRankItem> = emptyList(),
    val webUrl: String = ""
)

/**
 * Raised when THBWiki's upstream WAF (`SafeLine` HTTP 468 / 403 challenge) gates direct HTML
 * retrieval of a non-includable special page such as `Special:TopUsers`.
 */
class SpecialWafChallengeException(
    val webUrl: String,
    val pageTitle: String,
    val httpStatus: Int = 468
) : IOException("站点安全防护需要浏览器验证（HTTP $httpStatus）")

/**
 * Period tabs for `特殊:贡献得分` (`Special:ContributionScores`).
 */
enum class ContributionScoresPeriod(
    val id: String,
    val label: String,
    val days: Int,
    val subtitle: String
) {
    DAYS_7(
        id = "7",
        label = "近 7 天",
        days = 7,
        subtitle = "近 7 天得分"
    ),
    DAYS_30(
        id = "30",
        label = "近 30 天",
        days = 30,
        subtitle = "近 30 天得分"
    ),
    ALL_TIME(
        id = "0",
        label = "总榜",
        days = 0,
        subtitle = "历史总得分"
    );

    companion object {
        fun fromDaysToken(raw: String?): ContributionScoresPeriod {
            val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            return when {
                cleaned == "0" || cleaned == "all" || cleaned == "alltime" || cleaned.contains("历史") || cleaned.contains("总") -> ALL_TIME
                cleaned == "30" || cleaned == "month" || cleaned == "monthly" || cleaned.contains("30") -> DAYS_30
                else -> DAYS_7
            }
        }
    }
}

@Immutable
data class ContributionScoreItem(
    val rank: Int,
    val username: String,
    val displayName: String,
    val userId: Int = 0,
    val avatarUrl: String = "",
    val score: Long = 0L,
    val pagesEdited: Int = 0,
    val totalEdits: Int = 0,
    val achievementTitle: String? = null,
    val achievementDescription: String? = null
)

@Immutable
data class ContributionScoresResult(
    val period: ContributionScoresPeriod,
    val headingTitle: String = "",
    val items: List<ContributionScoreItem> = emptyList()
)
