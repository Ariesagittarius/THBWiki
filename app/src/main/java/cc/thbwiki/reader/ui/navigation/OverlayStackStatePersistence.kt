package cc.thbwiki.reader.ui.navigation

import androidx.lifecycle.SavedStateHandle
import cc.thbwiki.reader.data.editor.ArticleEditRequest
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.WikiSection
import cc.thbwiki.reader.data.special.ContributionScoresPeriod
import cc.thbwiki.reader.data.special.DiffRelativeMode
import cc.thbwiki.reader.data.special.SpecialRedirectType
import cc.thbwiki.reader.data.special.TopUsersPeriod
import cc.thbwiki.reader.ui.viewmodel.OverlayStackStoreViewModel
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val overlayPersistJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Serializable
private data class PersistedRevisionSnapshot(
    val title: String,
    val revId: Long,
    val parentId: Long = 0L,
    val namespace: Int = 0,
    val user: String = "",
    val userId: Int = 0,
    val timestampIso: String = "",
    val comment: String = "",
    val sizeBytes: Int? = null,
    val sizeDiff: Int? = null,
    val isMinor: Boolean = false,
    val isNewPage: Boolean = parentId <= 0L,
    val tags: List<String> = emptyList()
)

@Serializable
private sealed interface PersistedSpecialDest {
    @Serializable data object RecentChanges : PersistedSpecialDest
    @Serializable data object Watchlist : PersistedSpecialDest
    @Serializable data object Notifications : PersistedSpecialDest
    @Serializable data object MemberDirectory : PersistedSpecialDest
    @Serializable data object Settings : PersistedSpecialDest
    @Serializable data class Search(val initialQuery: String = "", val preferSmw: Boolean = false) : PersistedSpecialDest
    @Serializable data class UserContributions(val username: String) : PersistedSpecialDest
    @Serializable data class Diff(val fromRevId: Long? = null, val toRevId: Long? = null, val relativeName: String? = null) : PersistedSpecialDest
    @Serializable data class PermanentLink(val revId: Long? = null) : PersistedSpecialDest
    @Serializable data class WhatLinksHere(val targetTitle: String = "", val namespaceId: Int? = null, val hideLinks: Boolean = false, val hideTransclusions: Boolean = false, val hideRedirects: Boolean = false, val hideImages: Boolean = false) : PersistedSpecialDest
    @Serializable data class PrefixIndex(val prefix: String = "", val namespaceId: Int = 0, val hideRedirects: Boolean = false) : PersistedSpecialDest
    @Serializable data class AllPages(val from: String = "", val namespaceId: Int = 0, val hideRedirects: Boolean = false) : PersistedSpecialDest
    @Serializable data class Log(val logType: String = "", val user: String = "", val targetPage: String = "") : PersistedSpecialDest
    @Serializable data class Categories(val from: String = "") : PersistedSpecialDest
    @Serializable data object Statistics : PersistedSpecialDest
    @Serializable data object Version : PersistedSpecialDest
    @Serializable data class MyPage(val subpage: String = "") : PersistedSpecialDest
    @Serializable data class MyTalk(val subpage: String = "") : PersistedSpecialDest
    @Serializable data object MyContributions : PersistedSpecialDest
    @Serializable data class PageHistory(val targetTitle: String = "") : PersistedSpecialDest
    @Serializable data class Redirect(val targetTypeName: String? = null, val targetValue: String = "") : PersistedSpecialDest
    @Serializable data class FilePath(val fileName: String = "", val widthPx: Int? = null) : PersistedSpecialDest
    @Serializable data object SpecialPages : PersistedSpecialDest
    @Serializable data class ListFiles(val initialUser: String = "", val initialPrefix: String = "", val preferNewest: Boolean = true) : PersistedSpecialDest
    @Serializable data class NewPages(val namespaceId: Int? = null, val excludeRedirects: Boolean = true, val creator: String = "") : PersistedSpecialDest
    @Serializable data class CategoryTree(val rootCategory: String = "") : PersistedSpecialDest
    @Serializable data class QueryPage(val boardId: String) : PersistedSpecialDest
    @Serializable data class RecentChangesLinked(val targetTitle: String = "", val showLinkedTo: Boolean = false, val namespaceId: Int? = null, val days: Int = 7, val hideMinor: Boolean = false, val hideBots: Boolean = true) : PersistedSpecialDest
    @Serializable data class PageInfo(val targetTitle: String = "") : PersistedSpecialDest
    @Serializable data class CiteThisPage(val targetTitle: String = "", val revId: Long? = null) : PersistedSpecialDest
    @Serializable data class TopUsers(val periodName: String) : PersistedSpecialDest
    @Serializable data class ContributionScores(val periodName: String) : PersistedSpecialDest
    @Serializable data object NativeArticlePassThrough : PersistedSpecialDest
    @Serializable data class WebFallback(val title: String, val webUrl: String) : PersistedSpecialDest
}

@Serializable
private sealed interface PersistedOverlayEntry {
    @Serializable
    data class Article(
        val slotId: String,
        val pageId: String,
        val rawTitle: String,
        val cleanTitle: String,
        val queryParams: Map<String, String> = emptyMap(),
        val inPlaceReloadNonce: Int = 0,
        val initialRevisionSnapshot: PersistedRevisionSnapshot? = null
    ) : PersistedOverlayEntry

    @Serializable
    data class UserProfile(
        val slotId: String,
        val pageId: String,
        val encodedUsername: String,
        val username: String,
        val userId: Int = 0,
        val initialTab: Int = 0
    ) : PersistedOverlayEntry

    @Serializable
    data class SpecialPage(
        val slotId: String,
        val pageId: String,
        val destination: PersistedSpecialDest
    ) : PersistedOverlayEntry

    @Serializable
    data class SitewideComments(
        val slotId: String,
        val pageId: String
    ) : PersistedOverlayEntry

    @Serializable
    data class TemplateBrowser(
        val slotId: String,
        val pageId: String
    ) : PersistedOverlayEntry

    @Serializable
    data class TemplateInspector(
        val slotId: String,
        val pageId: String,
        val templateName: String
    ) : PersistedOverlayEntry
}

@Serializable
private data class PersistedWikiSection(
    val index: String,
    val level: Int,
    val title: String,
    val number: String,
    val anchor: String,
    val htmlLevel: Int = level + 1
)

@Serializable
private data class PersistedArticleEditRequest(
    val title: String,
    val displayTitle: String = title,
    val section: String? = null,
    val sectionTitle: String? = null,
    val availableSections: List<PersistedWikiSection> = emptyList(),
    val isCreateNewPage: Boolean = false,
    val initialTemplateContent: String? = null,
    val initialSummary: String? = null
)

private fun SpecialPageDestination.toPersisted(): PersistedSpecialDest = when (this) {
    SpecialPageDestination.RecentChanges -> PersistedSpecialDest.RecentChanges
    SpecialPageDestination.Watchlist -> PersistedSpecialDest.Watchlist
    SpecialPageDestination.Notifications -> PersistedSpecialDest.Notifications
    SpecialPageDestination.MemberDirectory -> PersistedSpecialDest.MemberDirectory
    SpecialPageDestination.Settings -> PersistedSpecialDest.Settings
    is SpecialPageDestination.Search -> PersistedSpecialDest.Search(initialQuery, preferSmw)
    is SpecialPageDestination.UserContributions -> PersistedSpecialDest.UserContributions(username)
    is SpecialPageDestination.Diff -> PersistedSpecialDest.Diff(fromRevId, toRevId, relative?.name)
    is SpecialPageDestination.PermanentLink -> PersistedSpecialDest.PermanentLink(revId)
    is SpecialPageDestination.WhatLinksHere -> PersistedSpecialDest.WhatLinksHere(targetTitle, namespaceId, hideLinks, hideTransclusions, hideRedirects, hideImages)
    is SpecialPageDestination.PrefixIndex -> PersistedSpecialDest.PrefixIndex(prefix, namespaceId, hideRedirects)
    is SpecialPageDestination.AllPages -> PersistedSpecialDest.AllPages(from, namespaceId, hideRedirects)
    is SpecialPageDestination.Log -> PersistedSpecialDest.Log(logType, user, targetPage)
    is SpecialPageDestination.Categories -> PersistedSpecialDest.Categories(from)
    SpecialPageDestination.Statistics -> PersistedSpecialDest.Statistics
    SpecialPageDestination.Version -> PersistedSpecialDest.Version
    is SpecialPageDestination.MyPage -> PersistedSpecialDest.MyPage(subpage)
    is SpecialPageDestination.MyTalk -> PersistedSpecialDest.MyTalk(subpage)
    SpecialPageDestination.MyContributions -> PersistedSpecialDest.MyContributions
    is SpecialPageDestination.PageHistory -> PersistedSpecialDest.PageHistory(targetTitle)
    is SpecialPageDestination.Redirect -> PersistedSpecialDest.Redirect(targetType?.name, targetValue)
    is SpecialPageDestination.FilePath -> PersistedSpecialDest.FilePath(fileName, widthPx)
    SpecialPageDestination.SpecialPages -> PersistedSpecialDest.SpecialPages
    is SpecialPageDestination.ListFiles -> PersistedSpecialDest.ListFiles(initialUser, initialPrefix, preferNewest)
    is SpecialPageDestination.NewPages -> PersistedSpecialDest.NewPages(namespaceId, excludeRedirects, creator)
    is SpecialPageDestination.CategoryTree -> PersistedSpecialDest.CategoryTree(rootCategory)
    is SpecialPageDestination.QueryPage -> PersistedSpecialDest.QueryPage(boardId)
    is SpecialPageDestination.RecentChangesLinked -> PersistedSpecialDest.RecentChangesLinked(targetTitle, showLinkedTo, namespaceId, days, hideMinor, hideBots)
    is SpecialPageDestination.PageInfo -> PersistedSpecialDest.PageInfo(targetTitle)
    is SpecialPageDestination.CiteThisPage -> PersistedSpecialDest.CiteThisPage(targetTitle, revId)
    is SpecialPageDestination.TopUsers -> PersistedSpecialDest.TopUsers(period.name)
    is SpecialPageDestination.ContributionScores -> PersistedSpecialDest.ContributionScores(period.name)
    SpecialPageDestination.NativeArticlePassThrough -> PersistedSpecialDest.NativeArticlePassThrough
    is SpecialPageDestination.WebFallback -> PersistedSpecialDest.WebFallback(title, webUrl)
}

private fun PersistedSpecialDest.toDomain(): SpecialPageDestination = when (this) {
    PersistedSpecialDest.RecentChanges -> SpecialPageDestination.RecentChanges
    PersistedSpecialDest.Watchlist -> SpecialPageDestination.Watchlist
    PersistedSpecialDest.Notifications -> SpecialPageDestination.Notifications
    PersistedSpecialDest.MemberDirectory -> SpecialPageDestination.MemberDirectory
    PersistedSpecialDest.Settings -> SpecialPageDestination.Settings
    is PersistedSpecialDest.Search -> SpecialPageDestination.Search(initialQuery, preferSmw)
    is PersistedSpecialDest.UserContributions -> SpecialPageDestination.UserContributions(username)
    is PersistedSpecialDest.Diff -> SpecialPageDestination.Diff(
        fromRevId = fromRevId,
        toRevId = toRevId,
        relative = relativeName?.let { name -> runCatching { DiffRelativeMode.valueOf(name) }.getOrNull() }
    )
    is PersistedSpecialDest.PermanentLink -> SpecialPageDestination.PermanentLink(revId)
    is PersistedSpecialDest.WhatLinksHere -> SpecialPageDestination.WhatLinksHere(targetTitle, namespaceId, hideLinks, hideTransclusions, hideRedirects, hideImages)
    is PersistedSpecialDest.PrefixIndex -> SpecialPageDestination.PrefixIndex(prefix, namespaceId, hideRedirects)
    is PersistedSpecialDest.AllPages -> SpecialPageDestination.AllPages(from, namespaceId, hideRedirects)
    is PersistedSpecialDest.Log -> SpecialPageDestination.Log(logType, user, targetPage)
    is PersistedSpecialDest.Categories -> SpecialPageDestination.Categories(from)
    PersistedSpecialDest.Statistics -> SpecialPageDestination.Statistics
    PersistedSpecialDest.Version -> SpecialPageDestination.Version
    is PersistedSpecialDest.MyPage -> SpecialPageDestination.MyPage(subpage)
    is PersistedSpecialDest.MyTalk -> SpecialPageDestination.MyTalk(subpage)
    PersistedSpecialDest.MyContributions -> SpecialPageDestination.MyContributions
    is PersistedSpecialDest.PageHistory -> SpecialPageDestination.PageHistory(targetTitle)
    is PersistedSpecialDest.Redirect -> SpecialPageDestination.Redirect(
        targetType = targetTypeName?.let { name -> runCatching { SpecialRedirectType.valueOf(name) }.getOrNull() },
        targetValue = targetValue
    )
    is PersistedSpecialDest.FilePath -> SpecialPageDestination.FilePath(fileName, widthPx)
    PersistedSpecialDest.SpecialPages -> SpecialPageDestination.SpecialPages
    is PersistedSpecialDest.ListFiles -> SpecialPageDestination.ListFiles(initialUser, initialPrefix, preferNewest)
    is PersistedSpecialDest.NewPages -> SpecialPageDestination.NewPages(namespaceId, excludeRedirects, creator)
    is PersistedSpecialDest.CategoryTree -> SpecialPageDestination.CategoryTree(rootCategory)
    is PersistedSpecialDest.QueryPage -> SpecialPageDestination.QueryPage(boardId)
    is PersistedSpecialDest.RecentChangesLinked -> SpecialPageDestination.RecentChangesLinked(targetTitle, showLinkedTo, namespaceId, days, hideMinor, hideBots)
    is PersistedSpecialDest.PageInfo -> SpecialPageDestination.PageInfo(targetTitle)
    is PersistedSpecialDest.CiteThisPage -> SpecialPageDestination.CiteThisPage(targetTitle, revId)
    is PersistedSpecialDest.TopUsers -> SpecialPageDestination.TopUsers(
        period = runCatching { TopUsersPeriod.valueOf(periodName) }.getOrDefault(TopUsersPeriod.ALL_TIME)
    )
    is PersistedSpecialDest.ContributionScores -> SpecialPageDestination.ContributionScores(
        period = runCatching { ContributionScoresPeriod.valueOf(periodName) }.getOrDefault(ContributionScoresPeriod.DAYS_7)
    )
    PersistedSpecialDest.NativeArticlePassThrough -> SpecialPageDestination.NativeArticlePassThrough
    is PersistedSpecialDest.WebFallback -> SpecialPageDestination.WebFallback(title, webUrl)
}

internal fun saveOverlayStackToHandle(
    handle: SavedStateHandle,
    entries: List<ReaderOverlayEntry>
) {
    if (entries.isEmpty()) {
        handle[OverlayStackStoreViewModel.KEY_OVERLAY_STACK_SNAPSHOT_JSON] = ""
        return
    }
    val persisted = entries.map { entry ->
        when (entry) {
            is ReaderOverlayEntry.Article -> PersistedOverlayEntry.Article(
                slotId = entry.slotId,
                pageId = entry.pageId,
                rawTitle = entry.rawTitle,
                cleanTitle = entry.cleanTitle,
                queryParams = entry.queryParams,
                inPlaceReloadNonce = entry.inPlaceReloadNonce,
                initialRevisionSnapshot = entry.initialRevisionSnapshot?.let { snap ->
                    PersistedRevisionSnapshot(
                        title = snap.title,
                        revId = snap.revId,
                        parentId = snap.parentId,
                        namespace = snap.namespace,
                        user = snap.user,
                        userId = snap.userId,
                        timestampIso = snap.timestampIso,
                        comment = snap.comment,
                        sizeBytes = snap.sizeBytes,
                        sizeDiff = snap.sizeDiff,
                        isMinor = snap.isMinor,
                        isNewPage = snap.isNewPage,
                        tags = snap.tags
                    )
                }
            )
            is ReaderOverlayEntry.UserProfile -> PersistedOverlayEntry.UserProfile(
                slotId = entry.slotId,
                pageId = entry.pageId,
                encodedUsername = entry.encodedUsername,
                username = entry.username,
                userId = entry.userId,
                initialTab = entry.initialTab
            )
            is ReaderOverlayEntry.SpecialPage -> PersistedOverlayEntry.SpecialPage(
                slotId = entry.slotId,
                pageId = entry.pageId,
                destination = entry.destination.toPersisted()
            )
            is ReaderOverlayEntry.SitewideComments -> PersistedOverlayEntry.SitewideComments(
                slotId = entry.slotId,
                pageId = entry.pageId
            )
            is ReaderOverlayEntry.TemplateBrowser -> PersistedOverlayEntry.TemplateBrowser(
                slotId = entry.slotId,
                pageId = entry.pageId
            )
            is ReaderOverlayEntry.TemplateInspector -> PersistedOverlayEntry.TemplateInspector(
                slotId = entry.slotId,
                pageId = entry.pageId,
                templateName = entry.templateName
            )
        }
    }
    handle[OverlayStackStoreViewModel.KEY_OVERLAY_STACK_SNAPSHOT_JSON] =
        overlayPersistJson.encodeToString(persisted)
}

internal fun restoreOverlayStackFromHandle(handle: SavedStateHandle): List<ReaderOverlayEntry>? {
    val raw = handle.get<String>(OverlayStackStoreViewModel.KEY_OVERLAY_STACK_SNAPSHOT_JSON)
        ?: return null
    if (raw.isBlank()) return emptyList()
    return runCatching {
        overlayPersistJson.decodeFromString<List<PersistedOverlayEntry>>(raw).map { p ->
            when (p) {
                is PersistedOverlayEntry.Article -> ReaderOverlayEntry.Article(
                    slotId = p.slotId,
                    pageId = p.pageId,
                    rawTitle = p.rawTitle,
                    cleanTitle = p.cleanTitle,
                    queryParams = p.queryParams,
                    inPlaceReloadNonce = p.inPlaceReloadNonce,
                    initialRevisionSnapshot = p.initialRevisionSnapshot?.let { s ->
                        ArticleRevisionSnapshot(
                            title = s.title,
                            revId = s.revId,
                            parentId = s.parentId,
                            namespace = s.namespace,
                            user = s.user,
                            userId = s.userId,
                            timestampIso = s.timestampIso,
                            comment = s.comment,
                            sizeBytes = s.sizeBytes,
                            sizeDiff = s.sizeDiff,
                            isMinor = s.isMinor,
                            isNewPage = s.isNewPage,
                            tags = s.tags
                        )
                    }
                )
                is PersistedOverlayEntry.UserProfile -> ReaderOverlayEntry.UserProfile(
                    slotId = p.slotId,
                    pageId = p.pageId,
                    encodedUsername = p.encodedUsername,
                    username = p.username,
                    userId = p.userId,
                    initialTab = p.initialTab
                )
                is PersistedOverlayEntry.SpecialPage -> ReaderOverlayEntry.SpecialPage(
                    slotId = p.slotId,
                    pageId = p.pageId,
                    destination = p.destination.toDomain()
                )
                is PersistedOverlayEntry.SitewideComments -> ReaderOverlayEntry.SitewideComments(
                    slotId = p.slotId,
                    pageId = p.pageId
                )
                is PersistedOverlayEntry.TemplateBrowser -> ReaderOverlayEntry.TemplateBrowser(
                    slotId = p.slotId,
                    pageId = p.pageId
                )
                is PersistedOverlayEntry.TemplateInspector -> ReaderOverlayEntry.TemplateInspector(
                    slotId = p.slotId,
                    pageId = p.pageId,
                    templateName = p.templateName
                )
            }
        }
    }.getOrNull()
}

internal fun saveActiveEditorToHandle(
    handle: SavedStateHandle,
    request: ArticleEditRequest?,
    sessionId: String?
) {
    if (request == null || sessionId.isNullOrBlank()) {
        handle[OverlayStackStoreViewModel.KEY_ACTIVE_EDITOR_SNAPSHOT_JSON] = ""
        handle[OverlayStackStoreViewModel.KEY_ACTIVE_EDITOR_SESSION_ID] = ""
        return
    }
    val persisted = PersistedArticleEditRequest(
        title = request.title,
        displayTitle = request.displayTitle,
        section = request.section,
        sectionTitle = request.sectionTitle,
        availableSections = request.availableSections.map { sec ->
            PersistedWikiSection(
                index = sec.index,
                level = sec.level,
                title = sec.title,
                number = sec.number,
                anchor = sec.anchor,
                htmlLevel = sec.htmlLevel
            )
        },
        isCreateNewPage = request.isCreateNewPage,
        initialTemplateContent = request.initialTemplateContent?.take(32_768),
        initialSummary = request.initialSummary
    )
    handle[OverlayStackStoreViewModel.KEY_ACTIVE_EDITOR_SNAPSHOT_JSON] =
        overlayPersistJson.encodeToString(persisted)
    handle[OverlayStackStoreViewModel.KEY_ACTIVE_EDITOR_SESSION_ID] = sessionId
}

internal fun restoreActiveEditorFromHandle(handle: SavedStateHandle): Pair<ArticleEditRequest, String>? {
    val raw = handle.get<String>(OverlayStackStoreViewModel.KEY_ACTIVE_EDITOR_SNAPSHOT_JSON)
        ?.takeIf { it.isNotBlank() } ?: return null
    val sessionId = handle.get<String>(OverlayStackStoreViewModel.KEY_ACTIVE_EDITOR_SESSION_ID)
        ?.takeIf { it.isNotBlank() } ?: return null
    return runCatching {
        val p = overlayPersistJson.decodeFromString<PersistedArticleEditRequest>(raw)
        val req = ArticleEditRequest(
            title = p.title,
            displayTitle = p.displayTitle,
            section = p.section,
            sectionTitle = p.sectionTitle,
            availableSections = p.availableSections.map { sec ->
                WikiSection(
                    index = sec.index,
                    level = sec.level,
                    title = sec.title,
                    number = sec.number,
                    anchor = sec.anchor,
                    htmlLevel = sec.htmlLevel
                )
            },
            isCreateNewPage = p.isCreateNewPage,
            initialTemplateContent = p.initialTemplateContent,
            initialSummary = p.initialSummary
        )
        req to sessionId
    }.getOrNull()
}
