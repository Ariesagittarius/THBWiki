package cc.thbwiki.reader.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.auth.AuthUserSession
import cc.thbwiki.reader.data.model.UserGroupTier
import cc.thbwiki.reader.data.model.UserProfileFormatters
import cc.thbwiki.reader.data.model.WikiUserGroupBadge
import cc.thbwiki.reader.data.model.WikiUserInfo
import cc.thbwiki.reader.data.network.ThbWikiSiteConfig
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
internal fun authOrganicAvatarShape(userInfo: WikiUserInfo): Shape = when {
    userInfo.isPrivilegedStaff -> MaterialShapes.Flower.toShape()
    userInfo.isBot -> MaterialShapes.Gem.toShape()
    else -> MaterialShapes.Cookie9Sided.toShape()
}

/**
 * Pure-native Material 3 Expressive (MD3E) THBWiki account login bottom sheet (Zero-WebView).
 *
 * Security & UX invariants:
 * - Password state is kept strictly in transient memory (never `rememberSaveable`) and cleared
 *   immediately upon dispatching the login request or dismissing the sheet.
 * - Full Light / Dark / Dynamic Color support via semantic `MaterialTheme.colorScheme` roles.
 * - Reuses `WikiBodyExpressiveKit` transitions + `MaterialTheme.motionScheme`, respecting
 *   [LocalThbReduceMotion].
 */
@Composable
fun AuthLoginSheet(
    authRepository: AuthRepository,
    onDismiss: () -> Unit,
    onLoginSuccess: (AuthUserSession) -> Unit = {},
    contextHint: String? = null,
    isAddingAccount: Boolean = false
) {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalThbReduceMotion.current
    val autofillManager = LocalAutofillManager.current
    val authState by authRepository.sessionState.collectAsState()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    var username by rememberSaveable { mutableStateOf("") }
    // Transient only: never persisted across savedInstanceState or disk.
    val passwordState = remember { TextFieldState() }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberMe by rememberSaveable { mutableStateOf(true) }
    var localValidationError by remember { mutableStateOf<String?>(null) }
    var isLocalSubmitting by remember { mutableStateOf(false) }

    val passwordFocusRequester = remember { FocusRequester() }
    val isSubmitting = isLocalSubmitting || (!isAddingAccount && authState is AuthSessionState.LoggingIn)

    LaunchedEffect(passwordState) {
        var first = true
        snapshotFlow { passwordState.text.toString() }.collect {
            if (first) {
                first = false
            } else {
                if (localValidationError != null) localValidationError = null
                if (!isAddingAccount && authState is AuthSessionState.Error) authRepository.clearError()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            passwordState.clearText()
            passwordVisible = false
            if (!isAddingAccount) {
                authRepository.clearError()
            }
        }
    }

    val errorBannerMessage = localValidationError
        ?: if (!isAddingAccount) (authState as? AuthSessionState.Error)?.message else null

    fun submitLogin() {
        if (isSubmitting) return
        val cleanUser = username.trim()
        val rawPassword = passwordState.text.toString()
        if (cleanUser.isEmpty()) {
            localValidationError = "请输入 THBWiki 用户名"
            return
        }
        if (rawPassword.isEmpty()) {
            localValidationError = "请输入账号密码"
            return
        }
        localValidationError = null
        passwordVisible = false
        isLocalSubmitting = true
        scope.launch {
            try {
                val result = authRepository.login(
                    username = cleanUser,
                    password = rawPassword,
                    rememberMe = rememberMe,
                    preserveActiveSessionOnFailure = isAddingAccount
                )
                result.onSuccess { session ->
                    // Commit Autofill session before clearing passwordState so password managers
                    // can offer to save or update the credentials cleanly.
                    autofillManager?.commit()
                    passwordState.clearText()
                    onLoginSuccess(session)
                    onDismiss()
                }.onFailure { err ->
                    passwordState.clearText()
                    if (isAddingAccount) {
                        localValidationError = err.message?.takeIf { it.isNotBlank() }
                            ?: "登录失败，请检查用户名与密码后重试。"
                    }
                }
            } finally {
                isLocalSubmitting = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            if (!isSubmitting) {
                autofillManager?.cancel()
                passwordState.clearText()
                passwordVisible = false
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 22.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Expressive Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(MaterialShapes.SoftBurst.toShape())
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (isAddingAccount) "添加 THBWiki 账号" else "登录 THBWiki 账号",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = contextHint ?: if (isAddingAccount) {
                            "添加后可在设置中切换"
                        } else {
                            "登录 ${ThbWikiSiteConfig.PRIMARY_HOST}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 2. Wavy progress feedback while submitting
            AnimatedVisibility(
                visible = isSubmitting,
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                LinearWavyProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    amplitude = if (reduceMotion) 0f else 1f,
                    wavelength = 24.dp
                )
            }

            // 3. Smooth recoverable error banner (icon + text, never color alone)
            AnimatedVisibility(
                visible = !errorBannerMessage.isNullOrBlank(),
                enter = wikiExpandTransition(),
                exit = wikiCollapseTransition()
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(
                        width = 0.8.dp,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "错误提示",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp)
                        )
                        Text(
                            text = errorBannerMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 4. Username & Password Inputs
            OutlinedTextField(
                value = username,
                onValueChange = { next ->
                    username = next
                    if (localValidationError != null) localValidationError = null
                    if (authState is AuthSessionState.Error) authRepository.clearError()
                },
                enabled = !isSubmitting,
                singleLine = true,
                label = { Text("用户名") },
                placeholder = {
                    Text(
                        text = "请输入 THBWiki 用户名",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.PersonOutline,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    if (username.isNotEmpty() && !isSubmitting) {
                        IconButton(onClick = { username = "" }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清空用户名",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(
                    onNext = { passwordFocusRequester.requestFocus() }
                ),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentType = ContentType.Username }
            )

            OutlinedSecureTextField(
                state = passwordState,
                enabled = !isSubmitting,
                label = { Text("密码") },
                placeholder = {
                    Text(
                        text = "请输入账号密码",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = { passwordVisible = !passwordVisible },
                        enabled = !isSubmitting
                    ) {
                        Icon(
                            imageVector = if (passwordVisible) {
                                Icons.Rounded.VisibilityOff
                            } else {
                                Icons.Rounded.Visibility
                            },
                            contentDescription = if (passwordVisible) "隐藏密码" else "显示密码"
                        )
                    }
                },
                textObfuscationMode = if (passwordVisible) {
                    TextObfuscationMode.Visible
                } else {
                    TextObfuscationMode.Hidden
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                onKeyboardAction = { submitLogin() },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(passwordFocusRequester)
                    .semantics { contentType = ContentType.Password }
            )

            // 5. RememberMe Switch Row
            Surface(
                onClick = { if (!isSubmitting) rememberMe = !rememberMe },
                enabled = !isSubmitting,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { role = Role.Switch }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "保持登录状态",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "仅加密保存会话，不保存密码",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = rememberMe,
                        onCheckedChange = { if (!isSubmitting) rememberMe = it },
                        enabled = !isSubmitting
                    )
                }
            }

            // 6. Action Buttons (FilledTonalButton cancel + Primary Button submit with LoadingIndicator)
            val cancelInteraction = remember { MutableInteractionSource() }
            val submitInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = {
                        autofillManager?.cancel()
                        passwordState.clearText()
                        passwordVisible = false
                        onDismiss()
                    },
                    enabled = !isSubmitting,
                    shape = CircleShape,
                    interactionSource = cancelInteraction,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .heightIn(min = 48.dp)
                        .expressivePressMotion(cancelInteraction)
                ) {
                    Text(
                        text = "取消",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Button(
                    onClick = ::submitLogin,
                    enabled = !isSubmitting && username.isNotBlank() && passwordState.text.isNotEmpty(),
                    shape = CircleShape,
                    interactionSource = submitInteraction,
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .heightIn(min = 48.dp)
                        .expressivePressMotion(submitInteraction)
                ) {
                    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
                    AnimatedContent(
                        targetState = isSubmitting,
                        transitionSpec = {
                            if (reduceMotion) {
                                fadeIn(snap()) togetherWith fadeOut(snap())
                            } else {
                                fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
                            }
                        },
                        label = "authLoginSubmitContent"
                    ) { busy ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (busy) {
                                LoadingIndicator(
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "正在登录…",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Login,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isAddingAccount) "添加并登录" else "登录",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    }
                }
            }

            Text(
                text = "仅向 ${ThbWikiSiteConfig.PRIMARY_HOST} 发起认证",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            )
        }
    }
}

/**
 * Refined MD3E Account Status Card for the Settings sheet.
 * - Logged out: prompts gentle sign-in via [onRequestLogin].
 * - Logging in: displays live wavy loading feedback.
 * - Logged in: displays `MaterialShapes` organic avatar, username, localized user group badges,
 *   direct navigation to [UserProfileScreen], and sign-out action.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuthAccountSettingsCard(
    sessionState: AuthSessionState,
    onRequestLogin: () -> Unit,
    onOpenUserProfile: (username: String, userId: Int) -> Unit,
    onRequestLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = 0.8.dp,
            color = if (sessionState is AuthSessionState.LoggedIn) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f)
            }
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        AnimatedContent(
            targetState = sessionState,
            contentKey = { state ->
                when (state) {
                    is AuthSessionState.LoggedIn -> "logged_in_${state.user.userId}_${state.user.username}"
                    is AuthSessionState.LoggingIn -> "logging_in"
                    is AuthSessionState.LoggedOut, is AuthSessionState.Error -> "logged_out"
                }
            },
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(snap()) togetherWith fadeOut(snap())
                } else {
                    fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec)
                }
            },
            label = "settingsAccountCardState"
        ) { state ->
            when (state) {
                is AuthSessionState.LoggedIn -> {
                    val user = state.user
                    val wikiUserInfo = remember(user) { user.toWikiUserInfo() }
                    val avatarShape = authOrganicAvatarShape(wikiUserInfo)
                    val profileInteraction = remember(user.userId) { MutableInteractionSource() }
                    val profileA11y = "查看 ${user.username} 的个人主页"

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .expressivePressMotion(profileInteraction, pressedScale = 0.98f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(
                                    interactionSource = profileInteraction,
                                    indication = ripple(bounded = true),
                                    role = Role.Button,
                                    onClickLabel = profileA11y,
                                    onClick = { onOpenUserProfile(user.username, user.userId) }
                                )
                                .semantics(mergeDescendants = true) {
                                    contentDescription = profileA11y
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(avatarShape)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = user.username.take(1).uppercase(),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Black),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                if (user.userId > 0) {
                                    AsyncImage(
                                        model = user.avatarUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = user.username,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Text(
                                    text = "UID #${user.userId} · 编辑 ${UserProfileFormatters.formatEditCount(user.editCount)} 次",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    user.badges.take(4).forEach { badge ->
                                        AuthUserGroupBadgePill(badge = badge)
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilledTonalButton(
                                onClick = { onOpenUserProfile(user.username, user.userId) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 42.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "个人主页",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            OutlinedButton(
                                onClick = onRequestLogout,
                                shape = CircleShape,
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                border = BorderStroke(
                                    width = 0.9.dp,
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.42f)
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                                modifier = Modifier.heightIn(min = 42.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Logout,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "退出登录",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                is AuthSessionState.LoggingIn -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LoadingIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "正在登录 THBWiki…",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (state.username.isNotBlank()) {
                                    Text(
                                        text = state.username,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        LinearWavyProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            amplitude = if (reduceMotion) 0f else 1f,
                            wavelength = 22.dp
                        )
                    }
                }

                is AuthSessionState.LoggedOut, is AuthSessionState.Error -> {
                    val loginBtnInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(MaterialShapes.Cookie9Sided.toShape())
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PersonOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "THBWiki 账号",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "登录后可发表词条评论、回复讨论与查看个人档案",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        FilledTonalButton(
                            onClick = onRequestLogin,
                            shape = CircleShape,
                            interactionSource = loginBtnInteraction,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
                            modifier = Modifier
                                .heightIn(min = 42.dp)
                                .expressivePressMotion(loginBtnInteraction)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Login,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "登录",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuthUserGroupBadgePill(
    badge: WikiUserGroupBadge,
    modifier: Modifier = Modifier
) {
    val (bg, fg) = when (badge.tier) {
        UserGroupTier.ADMIN ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        UserGroupTier.EDITOR ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        UserGroupTier.SPECIAL ->
            MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        UserGroupTier.BOT, UserGroupTier.MEMBER ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = modifier
    ) {
        Text(
            text = badge.label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

/**
 * Explicit MD3 confirmation dialog for signing out and wiping local encrypted cookies.
 */
@Composable
fun AuthLogoutConfirmDialog(
    username: String,
    isLoggingOut: Boolean,
    onDismiss: () -> Unit,
    onConfirmLogout: () -> Unit
) {
    val dialogProperties = rememberThbDialogProperties(
        blurBehindRadius = 16.dp,
        windowShape = AlertDialogDefaults.shape
    )
    AlertDialog(
        onDismissRequest = { if (!isLoggingOut) onDismiss() },
        properties = dialogProperties,
        icon = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
        },
        title = {
            Text(
                text = "退出当前账号？",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Text(
                text = "将退出「$username」的登录会话，并彻底清除本机加密存储的会话 Cookie。你随时可以重新登录。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isLoggingOut
            ) {
                Text("取消")
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmLogout,
                enabled = !isLoggingOut,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                )
            ) {
                if (isLoggingOut) {
                    LoadingIndicator(
                        color = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("退出中…")
                } else {
                    Text("退出登录")
                }
            }
        }
    )
}
