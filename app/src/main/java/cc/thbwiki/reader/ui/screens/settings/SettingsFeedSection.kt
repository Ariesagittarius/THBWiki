package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.settings.FeedDefaultsSnapshot

private val DAY_PRESETS: List<Pair<Int, String>> = listOf(
    7 to "7天",
    14 to "14天",
    30 to "30天",
    90 to "90天"
)

private val RC_LIMIT_PRESETS: List<Pair<Int, String>> = listOf(
    30 to "30",
    50 to "50",
    100 to "100",
    200 to "200"
)

private val WL_LIMIT_PRESETS: List<Pair<Int, String>> = listOf(
    50 to "50",
    100 to "100",
    250 to "250",
    500 to "500"
)

@Composable
internal fun SettingsFeedSection(
    feedDefaults: FeedDefaultsSnapshot,
    isLoggedIn: Boolean,
    onRequestLogin: () -> Unit,
    onRecentChangesDaysChange: (Int) -> Unit,
    onRecentChangesLimitChange: (Int) -> Unit,
    onRecentChangesHideMinorChange: (Boolean) -> Unit,
    onWatchlistDaysChange: (Int) -> Unit,
    onWatchlistLimitChange: (Int) -> Unit,
    onWatchlistHideMinorChange: (Boolean) -> Unit,
    onOpenWatchlist: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SettingsSectionHeader(
            title = "最近更改与监视列表",
            badge = "账号同步"
        )

        if (!isLoggedIn) {
            SettingsLoginRequiredNotice(
                message = "登录后可同步最近更改与监视列表默认筛选",
                onRequestLogin = onRequestLogin
            )
        }

        // Recent Changes defaults
        SettingsGroupedContainer {
            SettingsPresetCapsulesSegmentedRow(
                title = "最近更改默认天数",
                supportingText = "查询最近更改的时间窗口",
                presets = DAY_PRESETS,
                selectedValue = feedDefaults.recentChangesDays,
                onSelect = onRecentChangesDaysChange,
                leadingIcon = Icons.Rounded.History,
                customValueLabel = "当前 ${feedDefaults.recentChangesDays} 天",
                enabled = isLoggedIn,
                index = 0,
                count = 3
            )
            SettingsPresetCapsulesSegmentedRow(
                title = "最近更改每页条数",
                supportingText = "单次拉取与分页加载的记录上限",
                presets = RC_LIMIT_PRESETS,
                selectedValue = feedDefaults.recentChangesLimit,
                onSelect = onRecentChangesLimitChange,
                leadingIcon = Icons.Rounded.FormatListNumbered,
                customValueLabel = "当前 ${feedDefaults.recentChangesLimit} 条",
                enabled = isLoggedIn,
                index = 1,
                count = 3
            )
            SettingsSwitchSegmentedRow(
                title = "最近更改隐藏小编辑",
                supportingText = "打开最近更改时默认过滤小编辑记录",
                leadingIcon = Icons.Rounded.FilterList,
                checked = feedDefaults.recentChangesHideMinor,
                onCheckedChange = onRecentChangesHideMinorChange,
                enabled = isLoggedIn,
                index = 2,
                count = 3
            )
        }

        // Watchlist defaults & native Watchlist screen entry
        SettingsGroupedContainer {
            SettingsActionSegmentedRow(
                title = "查看监视列表",
                supportingText = if (isLoggedIn) {
                    "查看监视词条近期变动并管理已监视词条"
                } else {
                    "登录后可查看并管理账号监视列表"
                },
                leadingIcon = Icons.Rounded.Visibility,
                trailingContent = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "进入监视列表",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = onOpenWatchlist,
                index = 0,
                count = 4
            )
            SettingsPresetCapsulesSegmentedRow(
                title = "监视列表默认天数",
                supportingText = "查询监视列表变动的时间窗口",
                presets = DAY_PRESETS,
                selectedValue = feedDefaults.watchlistDays,
                onSelect = onWatchlistDaysChange,
                leadingIcon = Icons.Rounded.CalendarToday,
                customValueLabel = "当前 ${feedDefaults.watchlistDays} 天",
                enabled = isLoggedIn,
                index = 1,
                count = 4
            )
            SettingsPresetCapsulesSegmentedRow(
                title = "监视列表每页条数",
                supportingText = "单页展示的监视记录上限",
                presets = WL_LIMIT_PRESETS,
                selectedValue = feedDefaults.watchlistLimit,
                onSelect = onWatchlistLimitChange,
                leadingIcon = Icons.Rounded.Schedule,
                customValueLabel = "当前 ${feedDefaults.watchlistLimit} 条",
                enabled = isLoggedIn,
                index = 2,
                count = 4
            )
            SettingsSwitchSegmentedRow(
                title = "监视列表隐藏小编辑",
                supportingText = "监视列表中默认过滤小编辑记录",
                leadingIcon = Icons.Rounded.BookmarkBorder,
                checked = feedDefaults.watchlistHideMinor,
                onCheckedChange = onWatchlistHideMinorChange,
                enabled = isLoggedIn,
                index = 3,
                count = 4
            )
        }
    }
}
