package cc.thbwiki.reader.ui.components.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.WikiTargetRef
import cc.thbwiki.reader.data.model.WikiUserIdentity
import cc.thbwiki.reader.data.repository.ArticleGateway
import cc.thbwiki.reader.data.repository.WikiRepository
import cc.thbwiki.reader.ui.navigation.SpecialPageDestination
import cc.thbwiki.reader.ui.navigation.SpecialPageOverlayContent
import cc.thbwiki.reader.ui.navigation.SpecialPageRouter
import cc.thbwiki.reader.ui.navigation.supportsOverlayStack
import cc.thbwiki.reader.ui.screens.ArticleScreen
import cc.thbwiki.reader.ui.screens.TemplateBrowserScreen
import cc.thbwiki.reader.ui.screens.TemplateInspectorScreen
import cc.thbwiki.reader.ui.screens.UserProfileScreen
import cc.thbwiki.reader.ui.theme.LocalThbReduceMotion
import cc.thbwiki.reader.ui.viewmodel.LocalOverlaySavedStateHandle
import cc.thbwiki.reader.ui.viewmodel.OverlayEntryOwner
import java.util.UUID

sealed interface EditorTemplateToolEntry {
    val entryId: String

    data object Browser : EditorTemplateToolEntry {
        override val entryId: String get() = "editor_tool_browser"
    }

    data class Inspector(
        val templateName: String,
        val liveWikitextOverride: String? = null,
        override val entryId: String = UUID.randomUUID().toString()
    ) : EditorTemplateToolEntry

    data class Article(
        val title: String,
        val initialRevisionSnapshot: ArticleRevisionSnapshot? = null,
        override val entryId: String = UUID.randomUUID().toString()
    ) : EditorTemplateToolEntry

    data class SpecialPage(
        val destination: SpecialPageDestination,
        override val entryId: String = UUID.randomUUID().toString()
    ) : EditorTemplateToolEntry

    data class UserProfile(
        val username: String,
        val userId: Int = 0,
        val initialTab: Int = 0,
        override val entryId: String = UUID.randomUUID().toString()
    ) : EditorTemplateToolEntry
}

internal sealed interface EditorToolNavigationDecision {
    data class PushEntry(val entry: EditorTemplateToolEntry) : EditorToolNavigationDecision
    data class DelegateSpecial(val destination: SpecialPageDestination) : EditorToolNavigationDecision
}

internal fun resolveEditorToolWikiTarget(rawTitle: String): EditorToolNavigationDecision {
    val specialDest = SpecialPageRouter.resolve(rawTitle)
    if (specialDest != null) {
        return when {
            specialDest == SpecialPageDestination.NativeArticlePassThrough ->
                EditorToolNavigationDecision.PushEntry(EditorTemplateToolEntry.Article(rawTitle))

            specialDest is SpecialPageDestination.UserContributions ->
                EditorToolNavigationDecision.PushEntry(
                    EditorTemplateToolEntry.UserProfile(
                        username = specialDest.username,
                        initialTab = 1
                    )
                )

            specialDest.supportsOverlayStack() ->
                EditorToolNavigationDecision.PushEntry(
                    EditorTemplateToolEntry.SpecialPage(destination = specialDest)
                )

            else ->
                EditorToolNavigationDecision.DelegateSpecial(specialDest)
        }
    }

    val parsed = WikiTargetRef.parse(rawTitle)
    val directUser = if (parsed.queryParams.isEmpty() && parsed.fragment == null) {
        WikiUserIdentity.extractDirectUserPageName(rawTitle)
    } else {
        null
    }
    return if (directUser != null) {
        EditorToolNavigationDecision.PushEntry(
            EditorTemplateToolEntry.UserProfile(username = directUser)
        )
    } else {
        EditorToolNavigationDecision.PushEntry(EditorTemplateToolEntry.Article(rawTitle))
    }
}

/**
 * Lightweight non-destructive overlay stack hosted above [cc.thbwiki.reader.ui.screens.ArticleEditorScreen]
 * so opening the Template Browser, Template Inspector (including subtemplate drill-down), a
 * template Wiki article, or native Special pages (链入页面, 页面信息, 链出更改, 引用此页面, etc.)
 * never tears down the Sora Editor instance or unsaved draft.
 */
@Composable
fun EditorTemplateToolOverlay(
    stack: SnapshotStateList<EditorTemplateToolEntry>,
    articleGateway: ArticleGateway,
    templateRepository: WikiRepository,
    onInsertSnippetAndClose: (String) -> Unit,
    onFallbackSpecialDestination: ((SpecialPageDestination) -> Boolean)? = null,
    onOpenSitewideComments: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val reduceMotion = LocalThbReduceMotion.current
    val hostLifecycleOwner = LocalLifecycleOwner.current
    val entryOwners = remember { linkedMapOf<String, OverlayEntryOwner>() }
    val entryHandles = remember { linkedMapOf<String, SavedStateHandle>() }

    val activeIds = stack.map { it.entryId }.toSet()
    LaunchedEffect(activeIds) {
        val staleIds = entryOwners.keys.filter { it !in activeIds }
        staleIds.forEach { id ->
            entryOwners.remove(id)?.clear()
            entryHandles.remove(id)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            entryOwners.values.forEach { it.clear() }
            entryOwners.clear()
            entryHandles.clear()
        }
    }

    val popTop: () -> Unit = {
        if (stack.isNotEmpty()) {
            stack.removeAt(stack.lastIndex)
        }
    }

    val openSpecialInStack: (SpecialPageDestination) -> Boolean = { dest ->
        when {
            dest == SpecialPageDestination.NativeArticlePassThrough -> false
            dest is SpecialPageDestination.UserContributions -> {
                stack.add(
                    EditorTemplateToolEntry.UserProfile(
                        username = dest.username,
                        initialTab = 1
                    )
                )
                true
            }
            dest.supportsOverlayStack() -> {
                val topSpecial = stack.lastOrNull() as? EditorTemplateToolEntry.SpecialPage
                if (topSpecial?.destination != dest) {
                    stack.add(EditorTemplateToolEntry.SpecialPage(destination = dest))
                }
                true
            }
            else -> onFallbackSpecialDestination?.invoke(dest) == true
        }
    }

    val openWikiTarget: (String) -> Unit = { rawTitle ->
        when (val decision = resolveEditorToolWikiTarget(rawTitle)) {
            is EditorToolNavigationDecision.PushEntry -> stack.add(decision.entry)
            is EditorToolNavigationDecision.DelegateSpecial -> {
                onFallbackSpecialDestination?.invoke(decision.destination)
            }
        }
    }

    BackHandler(enabled = stack.isNotEmpty()) {
        popTop()
    }

    CapturedAnimatedVisibility(
        visible = stack.isNotEmpty(),
        enter = if (reduceMotion) fadeIn(snap()) else fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
        exit = if (reduceMotion) fadeOut(snap()) else fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        modifier = modifier.fillMaxSize()
    ) {
        val top = stack.lastOrNull() ?: return@CapturedAnimatedVisibility
        val entryOwner = remember(top.entryId) {
            entryOwners.getOrPut(top.entryId) { OverlayEntryOwner(restoredState = null) }
        }
        val entryHandle = remember(top.entryId) {
            entryHandles.getOrPut(top.entryId) { SavedStateHandle() }
        }
        DisposableEffect(entryOwner, hostLifecycleOwner) {
            val observer = LifecycleEventObserver { source, _ ->
                entryOwner.syncLifecycleState(source.lifecycle.currentState, isTop = true)
            }
            entryOwner.syncLifecycleState(hostLifecycleOwner.lifecycle.currentState, isTop = true)
            hostLifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                hostLifecycleOwner.lifecycle.removeObserver(observer)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
        ) {
            key(top.entryId) {
                CompositionLocalProvider(
                    LocalViewModelStoreOwner provides entryOwner,
                    LocalSavedStateRegistryOwner provides entryOwner,
                    LocalLifecycleOwner provides entryOwner,
                    LocalOverlaySavedStateHandle provides entryHandle
                ) {
                    when (top) {
                        EditorTemplateToolEntry.Browser -> {
                            TemplateBrowserScreen(
                                repository = templateRepository,
                                onBack = popTop,
                                onOpenTemplateInspector = { name ->
                                    stack.add(EditorTemplateToolEntry.Inspector(name))
                                },
                                onOpenArticle = openWikiTarget
                            )
                        }

                        is EditorTemplateToolEntry.Inspector -> {
                            TemplateInspectorScreen(
                                templateName = top.templateName,
                                repository = templateRepository,
                                onBack = popTop,
                                onOpenArticle = openWikiTarget,
                                onOpenTemplateInspector = { subName ->
                                    stack.add(EditorTemplateToolEntry.Inspector(subName))
                                },
                                onInsertSnippet = { snippet ->
                                    onInsertSnippetAndClose(snippet)
                                },
                                liveWikitextOverride = top.liveWikitextOverride
                            )
                        }

                        is EditorTemplateToolEntry.Article -> {
                            val directSpecial = remember(top.title) {
                                SpecialPageRouter.resolve(top.title)
                                    ?.takeIf { it.supportsOverlayStack() }
                            }
                            if (directSpecial != null) {
                                SpecialPageOverlayContent(
                                    destination = directSpecial,
                                    repository = templateRepository,
                                    onBack = popTop,
                                    onOpenArticle = openWikiTarget,
                                    onOpenArticleRevision = { snapshot ->
                                        stack.add(
                                            EditorTemplateToolEntry.Article(
                                                title = snapshot.title,
                                                initialRevisionSnapshot = snapshot
                                            )
                                        )
                                    },
                                    onOpenUserProfile = { username, userId ->
                                        stack.add(
                                            EditorTemplateToolEntry.UserProfile(
                                                username = username,
                                                userId = userId
                                            )
                                        )
                                    },
                                    onOpenUserProfileWithTab = { username, userId, tab ->
                                        stack.add(
                                            EditorTemplateToolEntry.UserProfile(
                                                username = username,
                                                userId = userId,
                                                initialTab = tab
                                            )
                                        )
                                    },
                                    onNavigateSpecial = openSpecialInStack,
                                    onOpenSitewideComments = { onOpenSitewideComments?.invoke() },
                                    onOpenTemplateBrowser = {
                                        stack.add(EditorTemplateToolEntry.Browser)
                                    }
                                )
                            } else {
                                ArticleScreen(
                                    title = top.title,
                                    gateway = articleGateway,
                                    originLabel = "编辑器",
                                    initialRevisionSnapshot = top.initialRevisionSnapshot,
                                    onBack = popTop,
                                    onOpenArticle = openWikiTarget,
                                    onOpenUserProfile = { username, userId ->
                                        stack.add(
                                            EditorTemplateToolEntry.UserProfile(
                                                username = username,
                                                userId = userId
                                            )
                                        )
                                    },
                                    onOpenTemplateInspector = { tplTarget ->
                                        stack.add(EditorTemplateToolEntry.Inspector(tplTarget))
                                    }
                                )
                            }
                        }

                        is EditorTemplateToolEntry.SpecialPage -> {
                            SpecialPageOverlayContent(
                                destination = top.destination,
                                repository = templateRepository,
                                onBack = popTop,
                                onOpenArticle = openWikiTarget,
                                onOpenArticleRevision = { snapshot ->
                                    stack.add(
                                        EditorTemplateToolEntry.Article(
                                            title = snapshot.title,
                                            initialRevisionSnapshot = snapshot
                                        )
                                    )
                                },
                                onOpenUserProfile = { username, userId ->
                                    stack.add(
                                        EditorTemplateToolEntry.UserProfile(
                                            username = username,
                                            userId = userId
                                        )
                                    )
                                },
                                onOpenUserProfileWithTab = { username, userId, tab ->
                                    stack.add(
                                        EditorTemplateToolEntry.UserProfile(
                                            username = username,
                                            userId = userId,
                                            initialTab = tab
                                        )
                                    )
                                },
                                onNavigateSpecial = openSpecialInStack,
                                onOpenSitewideComments = { onOpenSitewideComments?.invoke() },
                                onOpenTemplateBrowser = {
                                    stack.add(EditorTemplateToolEntry.Browser)
                                }
                            )
                        }

                        is EditorTemplateToolEntry.UserProfile -> {
                            UserProfileScreen(
                                username = top.username,
                                initialUserId = top.userId,
                                initialTab = top.initialTab,
                                gateway = templateRepository,
                                onBack = popTop,
                                onOpenArticle = openWikiTarget,
                                onOpenUserProfile = { username, userId ->
                                    stack.add(
                                        EditorTemplateToolEntry.UserProfile(
                                            username = username,
                                            userId = userId
                                        )
                                    )
                                },
                                onPreviewRevision = { snapshot ->
                                    stack.add(
                                        EditorTemplateToolEntry.Article(
                                            title = snapshot.title,
                                            initialRevisionSnapshot = snapshot
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}
