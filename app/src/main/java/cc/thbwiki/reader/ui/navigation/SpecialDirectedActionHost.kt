package cc.thbwiki.reader.ui.navigation

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Shortcut
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.GalleryImage
import cc.thbwiki.reader.data.model.RevisionDiffTarget
import cc.thbwiki.reader.data.network.NetworkErrorFormatter
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.data.special.ResolvedSpecialRedirect
import cc.thbwiki.reader.data.special.SpecialRedirectType
import cc.thbwiki.reader.ui.components.AuthLoginSheet
import cc.thbwiki.reader.ui.components.FullscreenImageViewerDialog
import cc.thbwiki.reader.ui.components.PageHistoryBottomSheet
import cc.thbwiki.reader.ui.components.RevisionDiffBottomSheet

/**
 * Active lightweight modal / background-resolution request for the 6 directed special routes:
 * `MyPage`, `MyTalk`, `MyContributions`, `PageHistory`, `Redirect`, and `FilePath`.
 *
 * Kept strictly decoupled from [AppNavGraph] so no redundant full screens or monolithic state
 * bloat enters the root navigation graph.
 */
internal sealed interface SpecialDirectedRequest {
    data class LoginRequired(
        val destination: SpecialPageDestination,
        val friendlyTitle: String,
        val reason: String
    ) : SpecialDirectedRequest

    data class PageHistory(val targetTitle: String) : SpecialDirectedRequest

    data class RedirectResolve(
        val initialType: SpecialRedirectType?,
        val initialValue: String
    ) : SpecialDirectedRequest

    data class FilePathResolve(
        val fileName: String,
        val widthPx: Int? = null
    ) : SpecialDirectedRequest
}

/**
 * Pure helper computing the exact target action for `MyPage`, `MyTalk`, and `MyContributions`
 * when the user is already authenticated.
 */
internal sealed interface PersonalSpecialTarget {
    data class UserProfile(val username: String, val userId: Int, val initialTab: Int) : PersonalSpecialTarget
    data class Article(val title: String) : PersonalSpecialTarget
}

internal fun resolveLoggedInPersonalSpecial(
    destination: SpecialPageDestination,
    username: String,
    userId: Int
): PersonalSpecialTarget? {
    val cleanUser = username.trim()
    if (cleanUser.isEmpty()) return null
    return when (destination) {
        is SpecialPageDestination.MyPage -> {
            val sub = destination.subpage.trim('/').trim()
            if (sub.isBlank()) {
                PersonalSpecialTarget.UserProfile(username = cleanUser, userId = userId, initialTab = 0)
            } else {
                PersonalSpecialTarget.Article("用户:$cleanUser/$sub")
            }
        }

        is SpecialPageDestination.MyTalk -> {
            val sub = destination.subpage.trim('/').trim()
            val talkTitle = if (sub.isBlank()) "用户讨论:$cleanUser" else "用户讨论:$cleanUser/$sub"
            PersonalSpecialTarget.Article(talkTitle)
        }

        SpecialPageDestination.MyContributions -> {
            PersonalSpecialTarget.UserProfile(username = cleanUser, userId = userId, initialTab = 1)
        }

        else -> null
    }
}

/**
 * Dispatches `MyPage`, `MyTalk`, and `MyContributions` immediately when logged in, or returns a
 * [SpecialDirectedRequest.LoginRequired] prompt when logged out.
 */
internal fun evaluatePersonalSpecialDispatch(
    destination: SpecialPageDestination,
    authState: AuthSessionState,
    openArticle: (String) -> Unit,
    openUserProfile: (username: String, userId: Int, initialTab: Int) -> Unit
): SpecialDirectedRequest.LoginRequired? {
    val loggedUser = (authState as? AuthSessionState.LoggedIn)?.user
    if (loggedUser != null) {
        when (val target = resolveLoggedInPersonalSpecial(destination, loggedUser.username, loggedUser.userId)) {
            is PersonalSpecialTarget.UserProfile ->
                openUserProfile(target.username, target.userId, target.initialTab)
            is PersonalSpecialTarget.Article ->
                openArticle(target.title)
            null -> Unit
        }
        return null
    }
    return when (destination) {
        is SpecialPageDestination.MyPage -> SpecialDirectedRequest.LoginRequired(
            destination = destination,
            friendlyTitle = if (destination.subpage.isBlank()) "我的用户页" else "我的用户页/${destination.subpage}",
            reason = "登录 THBWiki 账号后即可直达你的专属用户主页或个人子页面。"
        )
        is SpecialPageDestination.MyTalk -> SpecialDirectedRequest.LoginRequired(
            destination = destination,
            friendlyTitle = if (destination.subpage.isBlank()) "我的讨论页" else "我的讨论页/${destination.subpage}",
            reason = "登录 THBWiki 账号后即可查看并回复你的个人讨论页消息。"
        )
        SpecialPageDestination.MyContributions -> SpecialDirectedRequest.LoginRequired(
            destination = destination,
            friendlyTitle = "我的贡献",
            reason = "登录 THBWiki 账号后即可查看你的全部编辑与修订贡献记录。"
        )
        else -> null
    }
}

/**
 * Hosts all lightweight overlays, bottom sheets, and background resolvers required by the 6
 * directed special page routes without cluttering [AppNavGraph].
 */
@Composable
internal fun SpecialDirectedActionHost(
    request: SpecialDirectedRequest?,
    repository: WikiRepository,
    context: Context,
    onDismiss: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenArticleOrUserProfile: (String) -> Unit,
    onOpenArticleRevision: (ArticleRevisionSnapshot) -> Unit,
    onOpenUserProfile: (username: String, userId: Int, initialTab: Int) -> Unit
) {
    var activeDiffTarget by remember { mutableStateOf<RevisionDiffTarget?>(null) }
    var activeViewerImage by remember { mutableStateOf<GalleryImage?>(null) }
    var showLoginSheetFor by remember { mutableStateOf<SpecialDirectedRequest.LoginRequired?>(null) }

    when (request) {
        null -> Unit

        is SpecialDirectedRequest.LoginRequired -> {
            if (showLoginSheetFor == null) {
                AlertDialog(
                    onDismissRequest = onDismiss,
                    icon = {
                        Surface(
                            shape = MaterialShapes.Cookie6Sided.toShape(),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Login,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    },
                    title = {
                        Text(
                            text = "登录后查看「${request.friendlyTitle}」",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    },
                    text = {
                        Text(
                            text = request.reason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = { showLoginSheetFor = request },
                            shape = CircleShape
                        ) {
                            Text("立即登录", fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = onDismiss) {
                            Text("暂不登录")
                        }
                    }
                )
            }
        }

        is SpecialDirectedRequest.PageHistory -> {
            var activeTitle by remember(request) { mutableStateOf(request.targetTitle.trim()) }
            if (activeTitle.isNotBlank()) {
                PageHistoryBottomSheet(
                    articleTitle = activeTitle,
                    displayTitle = activeTitle,
                    activePreviewRevId = null,
                    fetchRevisions = { title, token ->
                        repository.fetchPageRevisions(title = title, continueToken = token, limit = 30)
                    },
                    onDismiss = onDismiss,
                    onInspectDiff = { rev ->
                        onDismiss()
                        activeDiffTarget = rev.toDiffTarget()
                    },
                    onPreviewRevision = { snap ->
                        onDismiss()
                        onOpenArticleRevision(snap)
                    },
                    onReturnToLatest = {
                        onDismiss()
                        onOpenArticle(activeTitle)
                    },
                    onOpenUserProfile = { username, userId ->
                        onDismiss()
                        onOpenUserProfile(username, userId, 0)
                    }
                )
            } else {
                PageHistoryTargetPromptDialog(
                    onDismiss = onDismiss,
                    onConfirmTitle = { title -> activeTitle = title }
                )
            }
        }

        is SpecialDirectedRequest.RedirectResolve -> {
            SpecialRedirectResolverDialog(
                initialType = request.initialType,
                initialValue = request.initialValue,
                repository = repository,
                onDismiss = onDismiss,
                onResolved = { resolved ->
                    when (resolved) {
                        is ResolvedSpecialRedirect.Article -> {
                            onDismiss()
                            onOpenArticleOrUserProfile(resolved.title)
                        }

                        is ResolvedSpecialRedirect.Revision -> {
                            onDismiss()
                            onOpenArticleRevision(resolved.snapshot)
                        }

                        is ResolvedSpecialRedirect.User -> {
                            onDismiss()
                            onOpenUserProfile(resolved.username, resolved.userId, 0)
                        }

                        is ResolvedSpecialRedirect.File -> {
                            onDismiss()
                            onOpenArticle(resolved.info.canonicalTitle)
                        }
                    }
                }
            )
        }

        is SpecialDirectedRequest.FilePathResolve -> {
            SpecialFilePathBottomSheet(
                initialFileName = request.fileName,
                widthPx = request.widthPx,
                repository = repository,
                context = context,
                onDismiss = onDismiss,
                onOpenFileArticle = { canonicalTitle ->
                    onDismiss()
                    onOpenArticle(canonicalTitle)
                },
                onOpenUserProfile = { username ->
                    onDismiss()
                    onOpenUserProfile(username, 0, 0)
                },
                onOpenFullscreenImage = { img ->
                    activeViewerImage = img
                }
            )
        }
    }

    showLoginSheetFor?.let { pendingLogin ->
        AuthLoginSheet(
            authRepository = repository.auth,
            contextHint = "登录后将自动跳转至「${pendingLogin.friendlyTitle}」",
            onDismiss = {
                showLoginSheetFor = null
                onDismiss()
            },
            onLoginSuccess = { user ->
                val dest = pendingLogin.destination
                showLoginSheetFor = null
                onDismiss()
                Toast.makeText(context, "已登录为 ${user.username}", Toast.LENGTH_SHORT).show()
                when (val target = resolveLoggedInPersonalSpecial(dest, user.username, user.userId)) {
                    is PersonalSpecialTarget.UserProfile ->
                        onOpenUserProfile(target.username, target.userId, target.initialTab)
                    is PersonalSpecialTarget.Article ->
                        onOpenArticle(target.title)
                    null -> Unit
                }
            }
        )
    }

    activeDiffTarget?.let { target ->
        RevisionDiffBottomSheet(
            target = target,
            extraApi = repository.extraApi,
            onDismiss = { activeDiffTarget = null },
            onOpenArticle = { title ->
                activeDiffTarget = null
                onOpenArticle(title)
            },
            onPreviewRevision = { snap ->
                activeDiffTarget = null
                onOpenArticleRevision(snap)
            },
            onOpenUserProfile = { username, userId ->
                activeDiffTarget = null
                onOpenUserProfile(username, userId, 0)
            },
            onBrowserLaunchFailed = {
                Toast.makeText(context, "未找到可用的外部浏览器", Toast.LENGTH_SHORT).show()
            }
        )
    }

    activeViewerImage?.let { img ->
        FullscreenImageViewerDialog(
            image = img,
            onDismiss = { activeViewerImage = null }
        )
    }
}

@Composable
private fun PageHistoryTargetPromptDialog(
    onDismiss: () -> Unit,
    onConfirmTitle: (String) -> Unit
) {
    var titleDraft by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = "查询词条修订历史",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "输入任意 THBWiki 词条标题，即可直接打开该页面的完整修订历史与源码对比。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("例如 博丽灵梦") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            val clean = titleDraft.trim()
                            if (clean.isNotEmpty()) onConfirmTitle(clean)
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = titleDraft.trim()
                    if (clean.isNotEmpty()) onConfirmTitle(clean)
                },
                enabled = titleDraft.trim().isNotEmpty(),
                shape = CircleShape
            ) {
                Text("查看历史", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpecialRedirectResolverDialog(
    initialType: SpecialRedirectType?,
    initialValue: String,
    repository: WikiRepository,
    onDismiss: () -> Unit,
    onResolved: (ResolvedSpecialRedirect) -> Unit
) {
    var selectedType by remember(initialType) {
        mutableStateOf(initialType ?: SpecialRedirectType.PAGE)
    }
    var valueInput by remember(initialValue) { mutableStateOf(initialValue.trim()) }
    var activeType by remember(initialType) { mutableStateOf(initialType) }
    var activeValue by remember(initialValue) { mutableStateOf(initialValue.trim()) }
    var attemptNonce by remember { mutableIntStateOf(0) }
    var isResolving by remember {
        mutableStateOf(initialType != null && initialValue.trim().isNotEmpty())
    }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeType, activeValue, attemptNonce) {
        val type = activeType ?: return@LaunchedEffect
        val target = activeValue.trim()
        if (target.isEmpty()) return@LaunchedEffect
        isResolving = true
        errorMsg = null
        runCatching {
            repository.specialRedirect.resolveRedirect(type = type, rawValue = target)
        }.onSuccess { resolved ->
            isResolving = false
            onResolved(resolved)
        }.onFailure { err ->
            isResolving = false
            errorMsg = NetworkErrorFormatter.format(err, "定向目标（${type.label}: $target）").toCompactMessage()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (errorMsg != null) Icons.Rounded.ErrorOutline else Icons.AutoMirrored.Rounded.Shortcut,
                contentDescription = null,
                tint = if (errorMsg != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (isResolving) "正在解析重定向目标…" else "ID 定向解析",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (isResolving) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LoadingIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = "正在解析 ${activeType?.label.orEmpty()}「$activeValue」对应的原生目标…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    if (!errorMsg.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMsg!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SpecialRedirectType.entries.forEach { t ->
                            FilterChip(
                                selected = selectedType == t,
                                onClick = {
                                    selectedType = t
                                    errorMsg = null
                                },
                                shape = CircleShape,
                                label = { Text(t.label) }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = valueInput,
                        onValueChange = {
                            valueInput = it
                            errorMsg = null
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        label = { Text(selectedType.label) },
                        placeholder = { Text(selectedType.placeholder) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (selectedType == SpecialRedirectType.FILE) {
                                KeyboardType.Text
                            } else {
                                KeyboardType.Number
                            },
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                val clean = valueInput.trim()
                                if (clean.isNotEmpty()) {
                                    activeType = selectedType
                                    activeValue = clean
                                    attemptNonce++
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        },
        confirmButton = {
            if (!isResolving) {
                Button(
                    onClick = {
                        val clean = valueInput.trim()
                        if (clean.isNotEmpty()) {
                            activeType = selectedType
                            activeValue = clean
                            attemptNonce++
                        }
                    },
                    enabled = valueInput.trim().isNotEmpty(),
                    shape = CircleShape
                ) {
                    Text(if (errorMsg != null) "重试解析" else "解析跳转", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(if (isResolving) "取消" else "关闭")
            }
        }
    )
}
