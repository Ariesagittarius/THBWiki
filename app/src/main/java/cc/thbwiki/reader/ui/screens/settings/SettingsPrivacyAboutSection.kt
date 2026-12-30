package cc.thbwiki.reader.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.R
import cc.thbwiki.reader.analytics.AnalyticsBridge
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

private const val AUTHOR_USERNAME = "Ariesagittarius"
private const val AUTHOR_USER_ID = 87005
private const val AUTHOR_EMAIL = "ariesagittarius233@gmail.com"

@Immutable
private data class ContributorProfile(
    val username: String,
    val userId: Int
)

private val APP_CONTRIBUTORS: List<ContributorProfile> = listOf(
    ContributorProfile(username = "VincentDirac", userId = 61758),
    ContributorProfile(username = "Gzz", userId = 29366),
    ContributorProfile(username = "Suika Sakura", userId = 6933)
)

@Composable
internal fun SettingsPrivacySiteSubScreen(
    analyticsEnabled: Boolean,
    onAnalyticsEnabledChange: (Boolean) -> Unit,
    canSwitchSite: Boolean,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onSiteChanged: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentHost by ThbWikiSiteConfig.activeHostFlow.collectAsState()
    val showAnalytics = BuildConfig.ANALYTICS_ENABLED
    val siteOptions = ThbWikiSiteConfig.BUILT_IN_SITES
    val selectedSiteIndex = siteOptions.indexOfFirst { it.host == currentHost }.coerceAtLeast(0)

    NeuralSettingsPageScaffold(
        title = "隐私与站点",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        item(key = "privacy_site_card") {
            NeuralSettingsCard {
                if (showAnalytics) {
                    NeuralSettingsSwitchRow(
                        title = "使用情况分析",
                        subtitle = "发送匿名使用统计，以帮助改进应用",
                        leadingIcon = Icons.Outlined.Insights,
                        checked = analyticsEnabled,
                        onCheckedChange = onAnalyticsEnabledChange
                    )
                    NeuralSettingsDivider()
                }

                if (canSwitchSite) {
                    NeuralSettingsPickerRow(
                        title = "当前站点",
                        subtitle = "切换应用连接的 THBWiki 服务节点",
                        options = siteOptions.map { "${it.label} · ${it.host}" },
                        selectedIndex = selectedSiteIndex,
                        selectedDisplayOverride = currentHost,
                        onSelect = { idx ->
                            val option = siteOptions[idx]
                            if (option.host != currentHost &&
                                ThbWikiSiteConfig.selectBuiltInHost(context, option.host)
                            ) {
                                onSiteChanged?.invoke(option.host)
                                Toast.makeText(
                                    context,
                                    "已切换至 ${option.host}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        leadingIcon = Icons.Outlined.Public
                    )
                } else {
                    NeuralSettingsInfoRow(
                        title = "当前站点",
                        value = currentHost,
                        leadingIcon = Icons.Outlined.Public
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsFeedbackSubScreen(
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = rememberSettingsNeuralColors()
    val categories = remember { listOf("建议", "问题", "其他") }
    var selectedCategory by remember { mutableStateOf(categories.first()) }
    var message by remember { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }

    LaunchedEffect(sent) {
        if (sent) {
            delay(2400L)
            sent = false
        }
    }

    NeuralSettingsPageScaffold(
        title = "发送反馈",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        item(key = "feedback_form") {
            NeuralSettingsCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        categories.forEach { cat ->
                            val active = selectedCategory == cat
                            Surface(
                                onClick = { selectedCategory = cat },
                                shape = CircleShape,
                                color = if (active) colors.accent else colors.pageBackground
                            ) {
                                Text(
                                    text = cat,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                    color = if (active) {
                                        if (colors.isDark) Color(0xFF062E6F) else Color.White
                                    } else {
                                        colors.subtitleText
                                    },
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = message,
                        onValueChange = {
                            message = it.take(500)
                            if (sent) sent = false
                        },
                        placeholder = {
                            Text(
                                text = "描述你的问题或建议",
                                fontSize = 15.sp,
                                color = colors.subtitleText
                            )
                        },
                        minLines = 4,
                        maxLines = 8,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.pageBackground,
                            unfocusedContainerColor = colors.pageBackground,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.divider,
                            cursorColor = colors.accent
                        ),
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            lineHeight = 22.sp,
                            color = colors.titleText
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (sent) "反馈已发送" else "${message.length} / 500",
                            fontSize = 13.sp,
                            color = if (sent) colors.accent else colors.subtitleText
                        )

                        Button(
                            onClick = {
                                if (AnalyticsBridge.sendFeedback(message, selectedCategory)) {
                                    message = ""
                                    sent = true
                                }
                            },
                            enabled = message.isNotBlank(),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = if (colors.isDark) Color(0xFF062E6F) else Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "发送",
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsAboutSubScreen(
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colors = rememberSettingsNeuralColors()

    NeuralSettingsPageScaffold(
        title = "关于",
        onBack = onBack,
        snackbarHostState = snackbarHostState,
        modifier = modifier
    ) {
        item(key = "about_app_info") {
            NeuralSettingsCard {
                NeuralSettingsInfoRow(
                    title = "版本",
                    value = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    leadingIcon = Icons.Outlined.Info
                )
                NeuralSettingsDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) {
                            onOpenUserProfile(AUTHOR_USERNAME, AUTHOR_USER_ID)
                        }
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PersonOutline,
                        contentDescription = null,
                        tint = colors.iconTint,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(16.dp))
                    Text(
                        text = "开发者",
                        fontSize = 16.sp,
                        color = colors.titleText,
                        modifier = Modifier.weight(1f)
                    )
                    Image(
                        painter = painterResource(id = R.drawable.author_avatar),
                        contentDescription = AUTHOR_USERNAME,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = AUTHOR_USERNAME,
                        fontSize = 14.5.sp,
                        color = colors.subtitleText
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = colors.chevronTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
                NeuralSettingsDivider()
                NeuralSettingsInfoRow(
                    title = "联系邮箱",
                    value = AUTHOR_EMAIL,
                    leadingIcon = Icons.Outlined.Email,
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("邮箱", AUTHOR_EMAIL))
                        Toast.makeText(context, "已复制邮箱", Toast.LENGTH_SHORT).show()
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$AUTHOR_EMAIL"))
                            )
                        }
                    }
                )
            }
        }

        item(key = "about_contributors") {
            Column(modifier = Modifier.fillMaxWidth()) {
                NeuralSettingsSectionLabel("贡献者")
                NeuralSettingsCard {
                    APP_CONTRIBUTORS.forEachIndexed { idx, contributor ->
                        if (idx > 0) NeuralSettingsDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    onOpenUserProfile(contributor.username, contributor.userId)
                                }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(colors.divider),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = contributor.username.take(1).uppercase(),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.titleText
                                )
                                AsyncImage(
                                    model = ThbWikiSiteConfig.avatarUrl(contributor.userId),
                                    contentDescription = contributor.username,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Text(
                                text = contributor.username,
                                fontSize = 16.sp,
                                color = colors.titleText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = colors.chevronTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        item(key = "about_disclaimer") {
            Text(
                text = "本应用为第三方独立开发，非 THBWiki 官方客户端",
                fontSize = 12.5.sp,
                color = colors.subtitleText,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 12.dp)
            )
        }
    }
}
