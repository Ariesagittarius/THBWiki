package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.auth.AuthRepository
import cc.thbwiki.reader.data.network.ThbWikiApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class HotCatPageSession(
    val loadedSource: LoadedEditableWikitext,
    val analysis: HotCatPageCategoryAnalysis,
    val submissionDecision: EditSubmissionDecision
)

@Immutable
data class HotCatCategoryCheckResult(
    val requestedName: String,
    val resolvedName: String,
    val exists: Boolean,
    val isRedirect: Boolean = false,
    val isHidden: Boolean = false,
    val isInvalid: Boolean = false,
    val memberCount: Int = 0
)

@Immutable
data class HotCatSubmitResult(
    val outcome: EditSubmitOutcome,
    val updatedWikitext: String,
    val summary: String
)

/**
 * Data and submission facade for native HotCat category editing:
 * - Loads full-page source + timestamps via [ArticleEditorRepository.loadEditableWikitext]
 * - Reuses [EditorIntelligenceRepository.searchCategories] for prefix autocomplete
 * - Pre-checks target category existence / redirects / hidden status via
 *   `action=query&titles=分类:...&prop=info|categoryinfo&redirects=1`
 * - Submits strictly through [ArticleEditorRepository.submitEdit] & [EditSubmissionPolicy.evaluate]
 */
class HotCatRepository(
    private val apiClient: ThbWikiApiClient,
    private val editorRepository: ArticleEditorRepository,
    private val intelligenceRepository: EditorIntelligenceRepository,
    private val authRepository: AuthRepository
) {
    private val categoryCheckCache = ConcurrentHashMap<String, HotCatCategoryCheckResult>()

    suspend fun loadPageCategoriesSession(
        title: String,
        renderedVisibleCategories: List<String>,
        renderedHiddenCategories: List<String> = emptyList()
    ): HotCatPageSession {
        val loaded = editorRepository.loadEditableWikitext(
            title = title,
            section = null,
            sectionTitle = null
        )
        val analysis = HotCatEngine.classifyPageCategories(
            wikitext = loaded.wikitext,
            renderedVisibleCategories = renderedVisibleCategories,
            renderedHiddenCategories = renderedHiddenCategories
        )
        val decision = EditSubmissionPolicy.evaluate(
            title = loaded.title,
            user = authRepository.currentUser,
            section = null
        )
        return HotCatPageSession(
            loadedSource = loaded,
            analysis = analysis,
            submissionDecision = decision
        )
    }

    suspend fun searchCategories(
        query: String,
        limit: Int = 12
    ): List<CategorySuggestion> = intelligenceRepository.searchCategories(query = query, limit = limit)

    suspend fun checkCategoryStatus(categoryName: String): HotCatCategoryCheckResult? {
        val clean = HotCatEngine.stripCategoryNamespacePrefix(categoryName)
        if (clean.isEmpty()) return null
        val key = HotCatEngine.canonicalComparisonKey(clean)
        categoryCheckCache[key]?.let { return it }

        val root = try {
            apiClient.getJson(params = buildCategoryCheckParams(clean))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            return null
        }
        val parsed = parseCategoryCheckResponse(root = root, requestedName = clean)
        if (!parsed.isInvalid) {
            if (categoryCheckCache.size > MAX_CHECK_CACHE_SIZE) {
                categoryCheckCache.clear()
            }
            categoryCheckCache[key] = parsed
        }
        return parsed
    }

    fun evaluateSubmissionPolicy(title: String): EditSubmissionDecision =
        EditSubmissionPolicy.evaluate(
            title = title,
            user = authRepository.currentUser,
            section = null
        )

    suspend fun submitCategoryEdit(
        session: HotCatPageSession,
        operations: List<HotCatOperation>,
        customSummary: String? = null,
        minor: Boolean = false,
        captchaAnswer: EditorCaptchaAnswer? = null
    ): HotCatSubmitResult {
        val hiddenNames = buildSet {
            session.analysis.editableCategories.filter { it.isHidden }.forEach { add(it.name) }
            session.analysis.templateCategories.filter { it.isHidden }.forEach { add(it.name) }
        }
        val applied = HotCatEngine.applyCategoryOperations(
            wikitext = session.loadedSource.wikitext,
            operations = operations,
            hiddenCategories = hiddenNames
        )
        val effectiveSummary = customSummary?.trim()?.takeIf { it.isNotEmpty() }
            ?: applied.editSummary

        if (!applied.hasChanges) {
            return HotCatSubmitResult(
                outcome = EditSubmitOutcome.Success(
                    title = session.loadedSource.title,
                    pageId = session.loadedSource.pageId,
                    oldRevId = session.loadedSource.revId,
                    newRevId = session.loadedSource.revId,
                    newTimestamp = session.loadedSource.baseTimestamp,
                    noChange = true
                ),
                updatedWikitext = applied.updatedWikitext,
                summary = effectiveSummary
            )
        }

        val outcome = editorRepository.submitEdit(
            title = session.loadedSource.title,
            text = applied.updatedWikitext,
            summary = effectiveSummary,
            minor = minor,
            watchlist = "preferences",
            section = null,
            baseTimestamp = session.loadedSource.baseTimestamp,
            startTimestamp = session.loadedSource.startTimestamp,
            captchaAnswer = captchaAnswer,
            createOnly = false
        )
        return HotCatSubmitResult(
            outcome = outcome,
            updatedWikitext = applied.updatedWikitext,
            summary = effectiveSummary
        )
    }

    companion object {
        private const val MAX_CHECK_CACHE_SIZE = 256

        fun buildCategoryCheckParams(categoryName: String): Map<String, String> {
            val clean = HotCatEngine.stripCategoryNamespacePrefix(categoryName)
            return mapOf(
                "action" to "query",
                "titles" to "${HotCatEngine.CANONICAL_CATEGORY_NAMESPACE}:$clean",
                "prop" to "info|categoryinfo",
                "redirects" to "1",
                "converttitles" to "1"
            )
        }

        fun parseCategoryCheckResponse(
            root: JsonObject,
            requestedName: String
        ): HotCatCategoryCheckResult {
            val cleanReq = HotCatEngine.stripCategoryNamespacePrefix(requestedName)
            val queryObj = root["query"] as? JsonObject
                ?: return HotCatCategoryCheckResult(
                    requestedName = cleanReq,
                    resolvedName = cleanReq,
                    exists = false
                )

            val redirectsArr = queryObj["redirects"] as? JsonArray
            val redirectTarget = redirectsArr?.lastOrNull()?.let { it as? JsonObject }
                ?.get("to")?.jsonPrimitive?.contentOrNull
                ?.let { HotCatEngine.stripCategoryNamespacePrefix(it) }
                ?.takeIf { it.isNotEmpty() }

            val pageObj = (queryObj["pages"] as? JsonArray)
                ?.firstOrNull() as? JsonObject
                ?: return HotCatCategoryCheckResult(
                    requestedName = cleanReq,
                    resolvedName = redirectTarget ?: cleanReq,
                    exists = false,
                    isRedirect = redirectTarget != null
                )

            val isInvalid = pageObj.isTruthyMwFlag("invalid")
            val isMissing = pageObj.isTruthyMwFlag("missing")
            val isKnown = pageObj.isTruthyMwFlag("known")
            val rawPageTitle = pageObj["title"]?.jsonPrimitive?.contentOrNull
                ?.let { HotCatEngine.stripCategoryNamespacePrefix(it) }
                ?.takeIf { it.isNotEmpty() }
            val resolvedName = redirectTarget ?: rawPageTitle ?: cleanReq
            val exists = !isInvalid && (!isMissing || isKnown)

            val catInfoObj = pageObj["categoryinfo"] as? JsonObject
            val memberCount = catInfoObj?.get("size")?.jsonPrimitive?.intOrNull
                ?: catInfoObj?.get("pages")?.jsonPrimitive?.intOrNull
                ?: 0
            val isHidden = catInfoObj?.isTruthyMwFlag("hidden") == true

            return HotCatCategoryCheckResult(
                requestedName = cleanReq,
                resolvedName = resolvedName,
                exists = exists,
                isRedirect = redirectTarget != null &&
                    HotCatEngine.canonicalComparisonKey(redirectTarget) != HotCatEngine.canonicalComparisonKey(cleanReq),
                isHidden = isHidden,
                isInvalid = isInvalid,
                memberCount = memberCount
            )
        }

        private fun JsonObject.isTruthyMwFlag(key: String): Boolean {
            val prim = this[key] as? JsonPrimitive ?: return false
            if (prim.booleanOrNull == true) return true
            return prim.isString && (prim.content.isEmpty() || prim.content.equals("true", ignoreCase = true))
        }
    }
}
