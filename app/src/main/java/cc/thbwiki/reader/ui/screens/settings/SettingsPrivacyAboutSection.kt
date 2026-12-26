package cc.thbwiki.reader.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.ui.theme.DeveloperAboutCard
import cc.thbwiki.reader.ui.theme.DeveloperFeedbackCard

@Composable
internal fun SettingsPrivacyAboutSection(
    analyticsEnabled: Boolean,
    onAnalyticsEnabledChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val showAnalytics = BuildConfig.ANALYTICS_ENABLED
    val rowCount = if (showAnalytics) 3 else 2

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SettingsSectionHeader(title = "存储与隐私")

        SettingsGroupedContainer {
            var rowIndex = 0
            if (showAnalytics) {
                SettingsSwitchSegmentedRow(
                    title = "体验分析",
                    supportingText = "PostHog 轻量匿名统计",
                    leadingIcon = Icons.Rounded.Insights,
                    iconTint = MaterialTheme.colorScheme.tertiary,
                    checked = analyticsEnabled,
                    onCheckedChange = onAnalyticsEnabledChange,
                    index = rowIndex++,
                    count = rowCount
                )
            }
            SettingsInfoSegmentedRow(
                label = "应用版本",
                value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                leadingIcon = Icons.Rounded.Info,
                index = rowIndex++,
                count = rowCount
            )
            SettingsInfoSegmentedRow(
                label = "当前站点",
                value = ThbWikiSiteConfig.PRIMARY_HOST,
                leadingIcon = Icons.Rounded.Public,
                index = rowIndex,
                count = rowCount
            )
        }

        if (showAnalytics) {
            DeveloperFeedbackCard()
        }

        DeveloperAboutCard()

        Text(
            text = "本应用为第三方独立开发，非 THBWiki 官方客户端",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp)
        )
    }
}
