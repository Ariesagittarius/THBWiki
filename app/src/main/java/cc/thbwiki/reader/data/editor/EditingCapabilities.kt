package cc.thbwiki.reader.data.editor

/**
 * Pure, testable capability policy derived from the device-local [editingFeaturesEnabled] switch.
 *
 * When [editingFeaturesEnabled] is `false` (pure-reading mode), every editing, page-creation,
 * HotCat category-editing, and editor-preflight facility is closed uniformly without touching
 * remote account preferences or deleting saved local drafts.
 */
data class EditingCapabilities(
    val editingFeaturesEnabled: Boolean = true
) {
    val canOpenEditor: Boolean get() = editingFeaturesEnabled
    val canEditPage: Boolean get() = editingFeaturesEnabled
    val canEditSection: Boolean get() = editingFeaturesEnabled
    val canEditCategoriesWithHotCat: Boolean get() = editingFeaturesEnabled
    val canCreatePages: Boolean get() = editingFeaturesEnabled
    val canRunCreatePreflight: Boolean get() = editingFeaturesEnabled
    val canShowEditorSettings: Boolean get() = editingFeaturesEnabled
    val canShowSandboxEditBanner: Boolean get() = editingFeaturesEnabled

    /** Clears pending or incoming editor requests whenever pure-reading mode is active. */
    fun sanitizeEditorRequest(request: ArticleEditRequest?): ArticleEditRequest? =
        if (canOpenEditor) request else null

    /** Prevents the Create Page sheet from opening or remaining visible in pure-reading mode. */
    fun sanitizeCreatePageSheetVisible(visible: Boolean): Boolean =
        canCreatePages && visible

    /** Gates missing-page creation preflight requests so reading mode never fires editor API calls. */
    fun shouldRunMissingPagePreflight(isMissingPage: Boolean, resolvedTitle: String): Boolean =
        canRunCreatePreflight && isMissingPage && resolvedTitle.isNotBlank()

    /** Gates article-level edit actions (Hero / sticky top bar / TOC section edit). */
    fun canShowArticleEditAction(
        isHistoricalSnapshot: Boolean,
        isEmptyTalkPage: Boolean,
        isMissingPage: Boolean,
        hasCallback: Boolean = true
    ): Boolean = canEditPage &&
        hasCallback &&
        !isHistoricalSnapshot &&
        !isEmptyTalkPage &&
        !isMissingPage

    /** Gates HotCat category editing on the article category footer. */
    fun canShowHotCatAction(
        isHistoricalSnapshot: Boolean,
        isEmptyTalkPage: Boolean,
        isMissingPage: Boolean,
        namespaceId: Int,
        hasCallback: Boolean = true
    ): Boolean = canEditCategoriesWithHotCat &&
        hasCallback &&
        !isHistoricalSnapshot &&
        !isEmptyTalkPage &&
        !isMissingPage &&
        namespaceId >= 0

    companion object {
        val ENABLED = EditingCapabilities(editingFeaturesEnabled = true)
        val READ_ONLY = EditingCapabilities(editingFeaturesEnabled = false)

        fun fromPreference(editingFeaturesEnabled: Boolean): EditingCapabilities =
            if (editingFeaturesEnabled) ENABLED else READ_ONLY
    }
}
