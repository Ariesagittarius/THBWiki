package cc.thbwiki.reader.ui.screens.special

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiRevisionFormatters
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.ResolvedPermalink
import cc.thbwiki.reader.ui.components.ExpressiveLoadingView
import cc.thbwiki.reader.ui.components.NamespacePill
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.theme.ThbCodeFontFamily

private sealed interface PermalinkLookupState {
    data object Idle : PermalinkLookupState
    data object Resolving : PermalinkLookupState
    data class Resolved(val data: ResolvedPermalink) : PermalinkLookupState
    data class Error(val message: String) : PermalinkLookupState
}

/**
 * Pure-native MD3E screen for `特殊:固定链接` (`Special:PermanentLink` / `Special:Permalink`).
 *
 * - When launched with a `revId` (`initialRevId > 0`), resolves metadata immediately and seamlessly
 *   hands off directly to `ArticleScreen` in historical snapshot mode (via [onAutoOpenSnapshot]).
 * - When launched without `revId` (or after an invalid ID), presents a polished revision lookup
 *   card with instant resolution, metadata preview, and direct actions to open snapshot, view diff,
 *   or open the live article.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpecialPermalinkScreen(
    repository: WikiRepository,
    initialRevId: Long? = null,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onPreviewRevision: (ArticleRevisionSnapshot) -> Unit,
    onAutoOpenSnapshot: (ArticleRevisionSnapshot) -> Unit,
    onOpenDiffForRev: (Long) -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val keyboard = LocalSoftwareKeyboardController.current

    var revInput by rememberSaveable {
        mutableStateOf(initialRevId?.takeIf { it > 0L }?.toString().orEmpty())
    }
    var activeRevId by rememberSaveable {
        mutableStateOf(initialRevId?.takeIf { it > 0L })
    }
    var hasAutoRedirected by rememberSaveable { mutableStateOf(false) }
    var lookupNonce by remember { mutableIntStateOf(0) }
    var inputError by remember { mutableStateOf<String?>(null) }
    var state by remember {
        mutableStateOf<PermalinkLookupState>(
            if (initialRevId != null && initialRevId > 0L) PermalinkLookupState.Resolving
            else PermalinkLookupState.Idle
        )
    }

    LaunchedEffect(activeRevId, lookupNonce) {
        val targetRev = activeRevId ?: return@LaunchedEffect
        state = PermalinkLookupState.Resolving
        runCatching {
            repository.specialRevisions.resolvePermalink(targetRev)
        }.onSuccess { resolved ->
            state = PermalinkLookupState.Resolved(resolved)
            if (initialRevId != null && initialRevId > 0L && !hasAutoRedirected) {
                hasAutoRedirected = true
                onAutoOpenSnapshot(resolved.snapshot)
            }
        }.onFailure { err ->
            state = PermalinkLookupState.Error(
                NetworkErrorFormatter.format(err, "修订 #$targetRev").toCompactMessage()
            )
        }
    }

    fun triggerLookup() {
        val parsed = revInput.trim().toLongOrNull()?.takeIf { it > 0L }
        if (parsed == null) {
            inputError = "请输入有效的正整数修订号（revid）"
            return
        }
        inputError = null
        keyboard?.hide()
        activeRevId = parsed
        lookupNonce++
    }

    SpecialPageScaffold(
        title = "固定链接",
        subtitle = if (activeRevId != null) "修订 #$activeRevId 历史快照解析" else "通过修订号直达词条历史快照",
        onBack = onBack,
        modifier = modifier
    ) { _, adaptive ->
        val hPad = adaptive.browseHorizontalPadding

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = hPad,
                end = hPad,
                top = 10.dp,
                bottom = 32.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "permalink_input_card") {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = MaterialShapes.SoftBurst.toShape(),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Link,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "修订号直达历史快照",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "输入 MediaWiki 修订号（如 985968），以原生排版还原该时间点的词条内容",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        OutlinedTextField(
                            value = revInput,
                            onValueChange = {
                                revInput = it.filter { ch -> ch.isDigit() }
                                inputError = null
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(18.dp),
                            label = { Text("修订版本号 (revid / oldid)") },
                            placeholder = { Text("例如 985968") },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(onGo = { triggerLookup() }),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (!inputError.isNullOrBlank()) {
                            Text(
                                text = inputError!!,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Button(
                            onClick = ::triggerLookup,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("解析并查看快照", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            item(key = "permalink_result_area") {
                AnimatedContent(
                    targetState = state,
                    transitionSpec = {
                        if (reduceMotion) fadeIn(snap()) togetherWith fadeOut(snap())
                        else fadeIn() togetherWith fadeOut()
                    },
                    label = "permalinkResultState"
                ) { current ->
                    when (current) {
                        PermalinkLookupState.Idle -> Unit

                        PermalinkLookupState.Resolving -> {
                            ExpressiveLoadingView(
                                message = "正在解析修订 #${activeRevId ?: ""} 元数据…",
                                contained = true
                            )
                        }

                        is PermalinkLookupState.Error -> {
                            SpecialErrorStateCard(
                                message = current.message,
                                onRetry = { lookupNonce++ }
                            )
                        }

                        is PermalinkLookupState.Resolved -> {
                            ResolvedPermalinkCard(
                                resolved = current.data,
                                onOpenSnapshot = { onPreviewRevision(current.data.snapshot) },
                                onOpenLatest = { onOpenArticle(current.data.canonicalTitle) },
                                onOpenDiff = { onOpenDiffForRev(current.data.snapshot.revId) },
                                onOpenUserProfile = onOpenUserProfile
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ResolvedPermalinkCard(
    resolved: ResolvedPermalink,
    onOpenSnapshot: () -> Unit,
    onOpenLatest: () -> Unit,
    onOpenDiff: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit
) {
    val snap = resolved.snapshot
    val formattedTime = remember(snap.timestampIso) {
        WikiRevisionFormatters.formatCstFullDateTime(snap.timestampIso)
    }
    val (sectionTag, body) = remember(snap.comment) {
        UserProfileFormatters.parseEditComment(snap.comment)
    }
    val summaryText = remember(sectionTag, body) {
        buildString {
            if (!sectionTag.isNullOrBlank()) append("「$sectionTag」")
            if (body.isNotBlank()) {
                if (isNotEmpty()) append(" ")
                append(body)
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = resolved.canonicalTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (snap.namespace != 0) {
                    NamespacePill(snap.namespace)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                SpecialTonalBadge(
                    text = "#${snap.revId}",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                if (resolved.isLatest) {
                    SpecialTonalBadge(
                        text = "当前最新版本",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                } else if (resolved.latestRevId != null) {
                    SpecialTonalBadge(
                        text = "历史固定版（最新 #${resolved.latestRevId}）",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                if (snap.sizeBytes != null) {
                    SpecialTonalBadge(text = formatByteSize(snap.sizeBytes.toLong()))
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (snap.user.isNotBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Button) {
                                onOpenUserProfile(snap.user, snap.userId)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = snap.user,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (formattedTime.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = formattedTime,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = ThbCodeFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (summaryText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenSnapshot,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1.2f)
                        .heightIn(min = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("打开快照", fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = onOpenLatest,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("最新版")
                }
            }

            OutlinedButton(
                onClick = onOpenDiff,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 42.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("查看此修订与上一版的源码差异")
            }
        }
    }
}
