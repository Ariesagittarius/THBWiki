package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import cc.thbwiki.reader.data.settings.FeedDefaultsSnapshot

private val DAY_PRESETS: List<Pair<Int, String>> = listOf(
    7 to "7 天",
    14 to "14 天",
    30 to "30 天",
    90 to "90 天"
)

private val RC_LIMIT_PRESETS: List<Pair<Int, String>> = listOf(
    30 to "30 条",
    50 to "50 条",
    100 to "100 条",
    200 to "200 条"
)

private val WL_LIMIT_PRESETS: List<Pair<Int, String>> = listOf(
    50 to "50 条",
    100 to "100 条",
    250 to "250 条",
    500 to "500 条"
)

@Composable
internal fun SettingsFeedSubScreen(
    feedDefaults: FeedDefaultsSnapshot,
    isLoggedIn: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRequestLogin: () -> Unit,
    onRecentChangesDaysChange: (Int) -> Unit,
    onRecentChangesLimitChange: (Int) -> Unit,
    onRecentChangesHideMinorChange: (Boolean) -> Unit,
    onWatchlistDaysChange: (Int) -> Unit,
    onWatchlistLimitChange: (Int) -> Unit,
    onWatchlistHideMinorChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    NeuralSettingsPageScaffold(
        title = "动态与监视",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        if (!isLoggedIn) {
            item(key = "feed_login_notice") {
                NeuralSettingsLoginNotice(
                    message = "登录后可同步最近更改与监视列表的筛选设置",
                    onRequestLogin = onRequestLogin
                )
            }
        }

        item(key = "feed_recent_changes") {
            val daysIdx = DAY_PRESETS.indexOfFirst { it.first == feedDefaults.recentChangesDays }
            val limitIdx = RC_LIMIT_PRESETS.indexOfFirst { it.first == feedDefaults.recentChangesLimit }

            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("最近更改")
                NeuralSettingsCard {
                    NeuralSettingsPickerRow(
                        title = "默认天数",
                        options = DAY_PRESETS.map { it.second },
                        selectedIndex = daysIdx,
                        selectedDisplayOverride = if (daysIdx < 0) "${feedDefaults.recentChangesDays} 天" else null,
                        onSelect = { idx -> onRecentChangesDaysChange(DAY_PRESETS[idx].first) },
                        leadingIcon = Icons.Outlined.History,
                        enabled = isLoggedIn
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsPickerRow(
                        title = "每页条数",
                        options = RC_LIMIT_PRESETS.map { it.second },
                        selectedIndex = limitIdx,
                        selectedDisplayOverride = if (limitIdx < 0) "${feedDefaults.recentChangesLimit} 条" else null,
                        onSelect = { idx -> onRecentChangesLimitChange(RC_LIMIT_PRESETS[idx].first) },
                        leadingIcon = Icons.Outlined.FormatListNumbered,
                        enabled = isLoggedIn
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "隐藏小编辑",
                        leadingIcon = Icons.Outlined.FilterList,
                        checked = feedDefaults.recentChangesHideMinor,
                        onCheckedChange = onRecentChangesHideMinorChange,
                        enabled = isLoggedIn
                    )
                }
            }
        }

        item(key = "feed_watchlist") {
            val daysIdx = DAY_PRESETS.indexOfFirst { it.first == feedDefaults.watchlistDays }
            val limitIdx = WL_LIMIT_PRESETS.indexOfFirst { it.first == feedDefaults.watchlistLimit }

            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("监视列表")
                NeuralSettingsCard {
                    NeuralSettingsPickerRow(
                        title = "默认天数",
                        options = DAY_PRESETS.map { it.second },
                        selectedIndex = daysIdx,
                        selectedDisplayOverride = if (daysIdx < 0) "${feedDefaults.watchlistDays} 天" else null,
                        onSelect = { idx -> onWatchlistDaysChange(DAY_PRESETS[idx].first) },
                        leadingIcon = Icons.Outlined.CalendarToday,
                        enabled = isLoggedIn
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsPickerRow(
                        title = "每页条数",
                        options = WL_LIMIT_PRESETS.map { it.second },
                        selectedIndex = limitIdx,
                        selectedDisplayOverride = if (limitIdx < 0) "${feedDefaults.watchlistLimit} 条" else null,
                        onSelect = { idx -> onWatchlistLimitChange(WL_LIMIT_PRESETS[idx].first) },
                        leadingIcon = Icons.Outlined.Schedule,
                        enabled = isLoggedIn
                    )
                    NeuralSettingsDivider()
                    NeuralSettingsSwitchRow(
                        title = "隐藏小编辑",
                        leadingIcon = Icons.Outlined.BookmarkBorder,
                        checked = feedDefaults.watchlistHideMinor,
                        onCheckedChange = onWatchlistHideMinorChange,
                        enabled = isLoggedIn
                    )
                }
            }
        }
    }
}
