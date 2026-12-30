package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable
import cc.thbwiki.reader.data.model.WikiBlock
import cc.thbwiki.reader.data.model.WikiFootnote
import cc.thbwiki.reader.data.model.WikiSection

/**
 * Target specification when launching [cc.thbwiki.reader.ui.screens.ArticleEditorScreen].
 * - [section] == `null`: Full-page / full-chapter Wikitext editing.
 * - [section] == `"0"`: Lead section editing.
 * - [section] == `"1"`, `"2"`, ...: Specific MediaWiki section index editing.
 */
@Immutable
data class ArticleEditRequest(
    val title: String,
    val displayTitle: String = title,
    val section: String? = null,
    val sectionTitle: String? = null,
    val availableSections: List<WikiSection> = emptyList(),
    val isCreateNewPage: Boolean = false,
    val initialTemplateContent: String? = null,
    val initialSummary: String? = null
) {
    val isFullPage: Boolean
        get() = isCreateNewPage || section.isNullOrBlank()

    val scopeBadgeLabel: String
        get() = when {
            isCreateNewPage -> "新建页面"
            isFullPage -> "整页编辑"
            section == "0" -> "编辑导语 · 第 0 节"
            !sectionTitle.isNullOrBlank() -> "小节 #$section · $sectionTitle"
            else -> "小节 #$section"
        }
}

@Immutable
data class LoadedEditableWikitext(
    val title: String,
    val pageId: Int,
    val revId: Long,
    val section: String?,
    val sectionTitle: String?,
    val wikitext: String,
    val baseTimestamp: String?,
    val startTimestamp: String?,
    val isNewPage: Boolean = false,
    val contentModel: String? = null
)

@Immutable
data class EditorPreviewResult(
    val html: String,
    val blocks: List<WikiBlock>,
    val footnotes: Map<String, WikiFootnote> = emptyMap(),
    val diagnostics: EditorPreviewDiagnostics = EditorPreviewDiagnostics()
)

@Immutable
data class EditorCaptchaChallenge(
    val id: String,
    val type: String,
    val mime: String,
    val question: String,
    val imageUrl: String? = null
)

@Immutable
data class EditorCaptchaAnswer(
    val id: String,
    val word: String
)

@Immutable
sealed interface EditSubmitOutcome {
    @Immutable
    data class Success(
        val title: String,
        val pageId: Int,
        val oldRevId: Long,
        val newRevId: Long,
        val newTimestamp: String?,
        val noChange: Boolean
    ) : EditSubmitOutcome

    @Immutable
    data class CaptchaRequired(
        val challenge: EditorCaptchaChallenge,
        val message: String = "提交前请完成 THBWiki 人机验证问题"
    ) : EditSubmitOutcome

    @Immutable
    data class EditConflict(
        val message: String
    ) : EditSubmitOutcome

    @Immutable
    data class ArticleAlreadyExists(
        val title: String,
        val message: String
    ) : EditSubmitOutcome

    @Immutable
    data class BlockedByAbuseFilter(
        val filterId: String?,
        val description: String,
        val warningMessage: String,
        val actions: List<String>,
        val isWarningOnly: Boolean
    ) : EditSubmitOutcome

    @Immutable
    data class BlockedBySpamBlacklist(
        val matchedEntries: List<String>,
        val message: String
    ) : EditSubmitOutcome

    @Immutable
    data class SessionExpired(
        val message: String
    ) : EditSubmitOutcome

    @Immutable
    data class RestrictedToWebEditor(
        val title: String,
        val webEditUrl: String,
        val message: String
    ) : EditSubmitOutcome

    @Immutable
    data class Failure(
        val code: String?,
        val message: String
    ) : EditSubmitOutcome
}
