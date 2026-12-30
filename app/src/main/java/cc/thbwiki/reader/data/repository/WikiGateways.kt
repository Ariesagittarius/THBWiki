package cc.thbwiki.reader.data.repository

import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.auth.AuthSessionState
import cc.thbwiki.reader.data.editor.ActiveTemplateCallContext
import cc.thbwiki.reader.data.editor.CachedBoilerplateCatalog
import cc.thbwiki.reader.data.editor.CachedEditToolsSnapshot
import cc.thbwiki.reader.data.editor.CategorySuggestion
import cc.thbwiki.reader.data.editor.CreatePagePreflightResult
import cc.thbwiki.reader.data.editor.EditConflictPrecheckResult
import cc.thbwiki.reader.data.editor.EditSubmitOutcome
import cc.thbwiki.reader.data.editor.EditorCaptchaAnswer
import cc.thbwiki.reader.data.editor.EditorDraftRecord
import cc.thbwiki.reader.data.editor.EditorPagePermissionState
import cc.thbwiki.reader.data.editor.EditorPreviewResult
import cc.thbwiki.reader.data.editor.EditorUploadOutcome
import cc.thbwiki.reader.data.editor.EditorWorkflowRepository
import cc.thbwiki.reader.data.editor.HotCatRepository
import cc.thbwiki.reader.data.editor.LinkDiagnosticResult
import cc.thbwiki.reader.data.editor.LoadedEditableWikitext
import cc.thbwiki.reader.data.editor.LocalEditorPreferences
import cc.thbwiki.reader.data.editor.ParserFunctionDocRepository
import cc.thbwiki.reader.data.lua.console.ScribuntoConsoleRepository
import cc.thbwiki.reader.data.editor.PreSubmitRiskCheckResult
import cc.thbwiki.reader.data.editor.ServerCompareDiffResult
import cc.thbwiki.reader.data.editor.TemplateCompletionCandidate
import cc.thbwiki.reader.data.editor.TemplateParamInfo
import cc.thbwiki.reader.data.editor.ThbActiveFormAssist
import cc.thbwiki.reader.data.editor.ThbFormEditRepository
import cc.thbwiki.reader.data.editor.WikiLinkSuggestion
import cc.thbwiki.reader.data.editor.WikitextSiteInfo
import cc.thbwiki.reader.data.local.FavoriteEntity
import cc.thbwiki.reader.data.local.HistoryEntity
import cc.thbwiki.reader.data.local.OfflineArticleMetadata
import cc.thbwiki.reader.data.local.SearchHistoryEntity
import cc.thbwiki.reader.data.model.ArticleRevisionSnapshot
import cc.thbwiki.reader.data.model.CategoryMembersPage
import cc.thbwiki.reader.data.model.FlowThreadComment
import cc.thbwiki.reader.data.model.HomePortalSnapshot
import cc.thbwiki.reader.data.model.LoadedUserProfile
import cc.thbwiki.reader.data.model.OfflineReadingState
import cc.thbwiki.reader.data.model.PageRevisionsPage
import cc.thbwiki.reader.data.model.RecentChangeItem
import cc.thbwiki.reader.data.model.SavedSmwPreset
import cc.thbwiki.reader.data.model.SearchResultItem
import cc.thbwiki.reader.data.model.SmwQueryResponse
import cc.thbwiki.reader.data.model.SmwQuerySpec
import cc.thbwiki.reader.data.model.SubjectSemanticProperty
import cc.thbwiki.reader.data.model.UserContributionsPage
import cc.thbwiki.reader.data.model.UserPageContentState
import cc.thbwiki.reader.data.model.UserProfileExtras
import cc.thbwiki.reader.data.model.WikiPageSummary
import cc.thbwiki.reader.data.model.WikiSiteUserStats
import cc.thbwiki.reader.data.network.UserProfileExtraApi
import cc.thbwiki.reader.data.parser.templates.flow.FlowTopicPageResult
import cc.thbwiki.reader.data.settings.EditorDefaultsSnapshot
import cc.thbwiki.reader.data.settings.ReadingDisplayDefaultsSnapshot
import cc.thbwiki.reader.data.template.TemplateInspectionReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Narrow domain gateways injected into feature ViewModels instead of passing the entire
 * [WikiRepository] god-object. Each gateway defines only the capabilities required by its
 * corresponding feature screen, enabling clean JVM unit testing with lightweight fakes.
 */
interface HomeFeedGateway {
    suspend fun fetchHomePortalSnapshot(): HomePortalSnapshot
    suspend fun fetchFeaturedPages(titles: List<String>): List<WikiPageSummary>
    suspend fun fetchCuratedHeroArtworks(
        extraTitles: List<String> = emptyList(),
        excludeUrls: Set<String> = emptySet()
    ): List<String>

    suspend fun fetchRandomWanderCharacters(
        count: Int = 5,
        excludeTitles: Set<String> = emptySet(),
        fallbackTitles: List<String> = emptyList()
    ): List<WikiPageSummary>

    suspend fun fetchRandomSpotlightPage(excludeTitles: Set<String> = emptySet()): WikiPageSummary?
    suspend fun fetchRecentChanges(limit: Int = 18): List<RecentChangeItem>
    suspend fun fetchOfficialExhibitionWorks(
        count: Int = 7,
        excludeTitles: Set<String> = emptySet()
    ): List<Pair<String, WikiPageSummary>>

    suspend fun fetchHomeDiscoveryBatch(
        count: Int = 6,
        excludeTitles: Set<String> = emptySet()
    ): List<WikiPageSummary>

    fun isSafeDiscoveryTitle(title: String): Boolean
}

interface ExploreFeedGateway {
    suspend fun fetchSiteUserStats(forceRefresh: Boolean = false): WikiSiteUserStats
    suspend fun loadExploreCategoryPage(
        tabIndex: Int,
        continueToken: String? = null,
        limit: Int = 24
    ): Pair<List<WikiPageSummary>, String?>

    suspend fun searchExploreCategory(
        tabIndex: Int,
        query: String,
        limit: Int = 24
    ): List<WikiPageSummary>
}

interface LibraryGateway {
    val authRepository: AuthRepository
    val authSessionState: StateFlow<AuthSessionState>
    val unreadNotificationsCount: StateFlow<Int>
    fun observeHistory(): Flow<List<HistoryEntity>>
    fun observeFavorites(): Flow<List<FavoriteEntity>>
    fun observeOfflineArticles(): Flow<List<OfflineArticleMetadata>>
    fun observeOfflineTotalBytes(): Flow<Long>
    suspend fun clearHistory()
    suspend fun deleteOfflineArticle(rawTitle: String)
    suspend fun deleteOfflineArticles(rawTitles: List<String>): OrphanGcResult
    suspend fun clearAllOfflineArticles()
    suspend fun runOfflineGc(): OrphanGcResult
    suspend fun syncFavoritesOfflineIncremental(
        favoriteTitles: List<String>,
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): OfflineBatchSyncSummary

    suspend fun syncOutdatedOfflineArticles(
        onProgress: ((completed: Int, total: Int) -> Unit)? = null
    ): OfflineBatchSyncSummary
}

interface SearchGateway {
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>
    suspend fun clearSearchHistory()
    suspend fun fetchRandomKeywords(limit: Int = 10): List<String>
    suspend fun searchPrefix(prefix: String): List<String>
    suspend fun searchFullText(
        query: String,
        offset: Int = 0,
        namespaces: String = "0|506|508|512",
        titleOnly: Boolean = false
    ): List<SearchResultItem>

    suspend fun executeSmwSearch(spec: SmwQuerySpec): SmwQueryResponse
    suspend fun browseSmwProperties(search: String = "", limit: Int = 40): List<String>
    suspend fun browseSmwPropertyValues(
        property: String,
        search: String = "",
        limit: Int = 24
    ): List<String>

    val savedSmwPresets: Flow<List<SavedSmwPreset>>
    suspend fun saveSmwPreset(preset: SavedSmwPreset)
    suspend fun deleteSmwPreset(presetId: String)
}

interface UserProfileGateway {
    val authRepository: AuthRepository
    val extraApi: UserProfileExtraApi
    val authSessionState: StateFlow<AuthSessionState>
    val resolvedAchievementTitleDisplay: StateFlow<String?>
    val fontScale: Flow<Float>

    suspend fun loadUserProfile(
        rawUsername: String,
        initialUserId: Int = 0,
        forceRefresh: Boolean = false
    ): LoadedUserProfile

    suspend fun loadMoreUserContributions(
        rawUsername: String,
        continueToken: String,
        limit: Int = 30
    ): UserContributionsPage

    suspend fun loadUserExtras(rawUsername: String, forceRefresh: Boolean = false): UserProfileExtras
    suspend fun loadUserWikiPage(rawUsername: String, forceRefresh: Boolean = false): UserPageContentState
    suspend fun loadComments(
        pageId: Int,
        forceRefresh: Boolean
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>>

    suspend fun postComment(
        pageId: Int,
        content: String,
        parentPostId: String?
    ): Result<Unit>
}

interface ArticleGateway {
    val authRepository: AuthRepository
    val hotCatRepository: HotCatRepository
    val extraApi: UserProfileExtraApi

    val authSessionState: StateFlow<AuthSessionState>
    val watchedStates: StateFlow<Map<String, Boolean>>
    val readingDisplayDefaults: StateFlow<ReadingDisplayDefaultsSnapshot>
    val fontScale: Flow<Float>
    val themeSeedIndex: Flow<Int>
    val themeMode: Flow<Int>
    val linkOpenMode: Flow<Int>
    val linkModeFabEnabled: Flow<Boolean>
    val linkModeFabXFraction: Flow<Float>
    val linkModeFabYFraction: Flow<Float>
    val headingWeightOffset: Flow<Int>
    val bodyWeightOffset: Flow<Int>
    val immersiveThemeEnabled: Flow<Boolean>

    fun evictArticleCache(title: String)
    fun observeArticleLoad(
        rawTitle: String,
        forceRefresh: Boolean = false,
        extraQueryParams: Map<String, String> = emptyMap()
    ): Flow<LoadedArticle>

    suspend fun loadArticle(
        rawTitle: String,
        forceRefresh: Boolean = false,
        extraQueryParams: Map<String, String> = emptyMap()
    ): LoadedArticle

    suspend fun loadArticleRevision(
        oldId: Long,
        fallbackTitle: String = "",
        suppliedSnapshot: ArticleRevisionSnapshot? = null
    ): LoadedArticle

    suspend fun hasOfflineSnapshot(rawTitle: String): Boolean
    fun isNetworkAvailable(): Boolean
    fun observeIsOffline(rawTitle: String): Flow<Boolean>
    suspend fun saveArticleOffline(
        rawTitle: String,
        readingState: OfflineReadingState? = null
    ): OfflineSaveResult

    suspend fun deleteOfflineArticle(rawTitle: String)
    suspend fun saveOfflineReadingState(rawTitle: String, state: OfflineReadingState)
    suspend fun getOfflineReadingState(rawTitle: String): OfflineReadingState?

    suspend fun loadMoreCategoryMembers(categoryTitle: String, continueToken: String): CategoryMembersPage
    suspend fun fetchPageRevisions(
        title: String,
        continueToken: String? = null,
        limit: Int = 30
    ): PageRevisionsPage

    suspend fun fetchSubjectSemanticProperties(title: String): List<SubjectSemanticProperty>
    fun observeIsFavorite(title: String): Flow<Boolean>
    suspend fun toggleFavorite(summary: WikiPageSummary, currentlyFav: Boolean)

    suspend fun loadComments(
        pageId: Int,
        forceRefresh: Boolean
    ): Pair<List<FlowThreadComment>, List<FlowThreadComment>>

    suspend fun postComment(
        pageId: Int,
        content: String,
        parentPostId: String?
    ): Result<Unit>

    suspend fun loadMoreFlowTopics(
        boardPage: String,
        offset: String?,
        offsetId: String?,
        sortBy: String = "updated",
        limit: Int = 10
    ): Result<FlowTopicPageResult>

    suspend fun postFlowReply(
        topicPage: String,
        replyToId: String,
        content: String
    ): Result<Unit>

    suspend fun createFlowTopic(
        boardPage: String,
        topicTitle: String,
        content: String
    ): Result<Unit>

    suspend fun checkCreatePagePreflight(title: String): CreatePagePreflightResult

    fun clearCachedWatchStates()
    fun recordLocalWatchState(title: String, watched: Boolean)
    suspend fun fetchWatchStatus(title: String): Boolean
    suspend fun watchTitles(titles: List<String>)
    suspend fun unwatchTitles(titles: List<String>)

    suspend fun setFontScale(scale: Float)
    suspend fun setThemeSeedIndex(index: Int)
    suspend fun setThemeMode(mode: Int)
    suspend fun setHeadingWeightOffset(offset: Int)
    suspend fun setBodyWeightOffset(offset: Int)
    suspend fun setImmersiveThemeEnabled(enabled: Boolean)
    suspend fun setLinkOpenMode(mode: Int)
    suspend fun setLinkModeFabEnabled(enabled: Boolean)
    suspend fun setLinkModeFabPosition(xFraction: Float, yFraction: Float)
}

interface ArticleEditorGateway {
    val authRepository: AuthRepository
    val editorWorkflowRepository: EditorWorkflowRepository
    val formEditRepository: ThbFormEditRepository
    val parserFunctionDocRepository: ParserFunctionDocRepository
    val scribuntoConsoleRepository: ScribuntoConsoleRepository?
        get() = null
    val authSessionState: StateFlow<AuthSessionState>
    val watchedStates: StateFlow<Map<String, Boolean>>
    val editorDefaults: StateFlow<EditorDefaultsSnapshot>
    val fontScale: Flow<Float>
    val localEditorPreferences: Flow<LocalEditorPreferences>

    suspend fun updateLocalEditorPreferences(transform: (LocalEditorPreferences) -> LocalEditorPreferences)

    suspend fun loadEditableWikitext(
        title: String,
        section: String? = null,
        sectionTitle: String? = null
    ): LoadedEditableWikitext

    fun getCachedPreview(
        title: String,
        section: String?,
        wikitext: String,
        singleSectionOnly: Boolean
    ): EditorPreviewResult?

    suspend fun previewWikitext(
        title: String,
        wikitext: String,
        section: String? = null,
        singleSectionOnly: Boolean = false,
        forceRefresh: Boolean = false
    ): EditorPreviewResult

    suspend fun submitEdit(
        title: String,
        text: String,
        summary: String,
        minor: Boolean,
        watchlist: String = "preferences",
        section: String? = null,
        baseTimestamp: String? = null,
        startTimestamp: String? = null,
        captchaAnswer: EditorCaptchaAnswer? = null,
        createOnly: Boolean = false
    ): EditSubmitOutcome

    suspend fun loadDraft(title: String, section: String?): EditorDraftRecord?
    suspend fun saveDraft(record: EditorDraftRecord)
    suspend fun deleteDraft(title: String, section: String?)

    suspend fun getSiteInfo(forceRefresh: Boolean = false): WikitextSiteInfo
    suspend fun searchTemplates(query: String, limit: Int = 12): List<TemplateCompletionCandidate>
    suspend fun suggestTemplateParams(
        templateName: String,
        query: String,
        existingParams: Set<String>
    ): List<TemplateParamInfo>

    suspend fun searchWikiLinksAndFiles(
        query: String,
        filesOnly: Boolean = false,
        limit: Int = 10
    ): List<WikiLinkSuggestion>

    suspend fun searchCategories(query: String, limit: Int = 12): List<CategorySuggestion>
    suspend fun checkLinksExistence(titles: Collection<String>): LinkDiagnosticResult

    suspend fun compareWithServerPst(
        title: String,
        originalText: String,
        currentText: String,
        fromRevId: Long = 0L,
        section: String? = null,
        isNewPage: Boolean = false
    ): ServerCompareDiffResult

    suspend fun checkRemoteRevisionConflict(title: String, baseRevId: Long): EditConflictPrecheckResult?
    suspend fun prewarmStashEditSilent(
        title: String,
        text: String,
        summary: String,
        baseRevId: Long,
        section: String? = null
    )

    suspend fun fetchPagePermissionState(title: String, isNewPage: Boolean): EditorPagePermissionState?
    suspend fun fetchRecentUserSummaries(username: String, limit: Int = 20): List<String>
    suspend fun fetchEditTools(forceRefresh: Boolean = false): CachedEditToolsSnapshot
    suspend fun runPreSubmitRiskCheck(
        title: String,
        originalWikitext: String,
        currentWikitext: String,
        isNewPage: Boolean
    ): PreSubmitRiskCheckResult

    suspend fun uploadImage(
        filename: String,
        comment: String,
        descriptionText: String,
        mimeType: String,
        fileBytes: ByteArray,
        ignoreWarnings: Boolean = false
    ): EditorUploadOutcome

    suspend fun resolveActiveFormAssist(
        wikitext: String,
        pageTitle: String,
        activeCall: ActiveTemplateCallContext?,
        cursorOffset: Int? = null
    ): ThbActiveFormAssist

    suspend fun suggestConditionalTemplateParams(
        wikitext: String,
        pageTitle: String,
        templateName: String,
        query: String,
        existingParams: Set<String>
    ): List<TemplateParamInfo>

    suspend fun fetchEditorTemplateAnalysis(templateName: String): TemplateInspectionReport?
    fun recordLocalWatchState(title: String, watched: Boolean)
    suspend fun fetchWatchStatus(title: String): Boolean
}

interface CreatePageGateway {
    val authRepository: AuthRepository
    val authSessionState: StateFlow<AuthSessionState>
    suspend fun checkCreatePagePreflight(title: String): CreatePagePreflightResult
    suspend fun fetchBoilerplateCatalog(forceRefresh: Boolean = false): CachedBoilerplateCatalog
    suspend fun fetchBoilerplateContent(fullTitle: String): String?
}
