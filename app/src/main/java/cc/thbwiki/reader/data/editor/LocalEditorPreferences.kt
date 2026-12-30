package cc.thbwiki.reader.data.editor

import androidx.compose.runtime.Immutable

/**
 * Device-local preferences controlling native Sora Editor visual chrome and editing aids.
 * Persisted locally in DataStore and kept strictly separate from MediaWiki account-synced options.
 */
@Immutable
data class LocalEditorPreferences(
    val showLineNumbers: Boolean = true,
    val wordWrap: Boolean = true,
    val highlightCurrentLine: Boolean = true,
    val showInvisibleChars: Boolean = false,
    val autoCloseBracketsAndTags: Boolean = true,
    val bracketMatching: Boolean = true,
    val highlightSelectionMatches: Boolean = true,
    val stickyScroll: Boolean = true,
    val showIndentGuides: Boolean = true,
    val enableLocalLint: Boolean = true,
    val enableColorPreview: Boolean = true
)
