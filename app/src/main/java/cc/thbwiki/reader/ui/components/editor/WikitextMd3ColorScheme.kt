package cc.thbwiki.reader.ui.components.editor

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import io.github.rosemoe.sora.lang.styling.TextStyle
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme

internal object WikitextColorIds {
    const val COMMENT = 101
    const val HEADING_PUNCT = 102
    const val HEADING_TEXT = 103
    const val HR = 104
    const val DSL_MAGIC = 105
    const val DSL_KEY = 106
    const val TABLE_OP = 107
    const val LIST_MARKER = 108
    const val TEMPLATE_DELIM = 109
    const val TEMPLATE_NAME = 110
    const val PARSER_FUNCTION = 111
    const val TEMPLATE_PARAM = 112
    const val TEMPLATE_VAR_DELIM = 113
    const val TEMPLATE_VAR_NAME = 114
    const val LINK_DELIM = 115
    const val LINK_NAMESPACE = 116
    const val LINK_TITLE = 117
    const val LINK_ANCHOR = 118
    const val LINK_DISPLAY = 119
    const val EXTERNAL_LINK = 120
    const val EXTENSION_TAG = 121
    const val HTML_TAG = 122
    const val TAG_ATTR_NAME = 123
    const val TAG_ATTR_VALUE = 124
    const val VERBATIM_BODY = 125
    const val BOLD_TEXT = 126
    const val PUNCTUATION = 127
    const val FOLD_FG = 128
    const val FOLD_BG = 129
    const val SPECIAL_CHAR_FG = 130
    const val SPECIAL_CHAR_BG = 131
    const val HEX_COLOR_FG = 132
    const val JSON_KEY = 133
    const val JSON_STRING = 134
    const val JSON_NUMBER = 135
    const val JSON_BOOL = 136
    const val JSON_NULL = 137
    const val JSON_PUNCT = 138
    const val JSON_ERROR = 139
}

/**
 * Material 3 Expressive [EditorColorScheme] synchronizing all Sora Editor surface chrome,
 * diagnostics, tooltips, and Wikitext syntax token slots directly with the active MD3 [ColorScheme].
 */
class WikitextMd3ColorScheme(
    initialMd3Scheme: ColorScheme,
    initialDarkMode: Boolean
) : EditorColorScheme(initialDarkMode) {

    // Nullable because EditorColorScheme.<init>() invokes applyDefault() before subclass init runs.
    private var md3Scheme: ColorScheme? = null
    private var darkMode: Boolean = initialDarkMode

    init {
        md3Scheme = initialMd3Scheme
        darkMode = initialDarkMode
        applyMd3Palette()
    }

    fun updateMd3Palette(colorScheme: ColorScheme, isDark: Boolean) {
        md3Scheme = colorScheme
        darkMode = isDark
        applyMd3Palette()
    }

    override fun applyDefault() {
        super.applyDefault()
        if (md3Scheme != null) {
            applyMd3Palette()
        }
    }

    private fun applyMd3Palette() {
        val cs = md3Scheme ?: return
        applyMd3ChromeToScheme(this, cs, darkMode)
        applyMd3SyntaxTokensToScheme(this, cs, darkMode)
    }

    companion object {
        fun tokenStyle(type: WikitextTokenType): Long = when (type) {
            WikitextTokenType.NORMAL -> TextStyle.makeStyle(EditorColorScheme.TEXT_NORMAL)
            WikitextTokenType.COMMENT -> TextStyle.makeStyle(WikitextColorIds.COMMENT, 0, false, true, false)
            WikitextTokenType.HEADING_PUNCT -> TextStyle.makeStyle(WikitextColorIds.HEADING_PUNCT, 0, true, false, false)
            WikitextTokenType.HEADING_TEXT -> TextStyle.makeStyle(WikitextColorIds.HEADING_TEXT, 0, true, false, false)
            WikitextTokenType.HR -> TextStyle.makeStyle(WikitextColorIds.HR, 0, true, false, false)
            WikitextTokenType.DSL_MAGIC -> TextStyle.makeStyle(WikitextColorIds.DSL_MAGIC, 0, true, false, false)
            WikitextTokenType.DSL_KEY -> TextStyle.makeStyle(WikitextColorIds.DSL_KEY, 0, true, false, false)
            WikitextTokenType.TABLE_OP -> TextStyle.makeStyle(WikitextColorIds.TABLE_OP, 0, true, false, false)
            WikitextTokenType.LIST_MARKER -> TextStyle.makeStyle(WikitextColorIds.LIST_MARKER, 0, true, false, false)
            WikitextTokenType.TEMPLATE_DELIM -> TextStyle.makeStyle(WikitextColorIds.TEMPLATE_DELIM)
            WikitextTokenType.TEMPLATE_NAME -> TextStyle.makeStyle(WikitextColorIds.TEMPLATE_NAME, 0, true, false, false)
            WikitextTokenType.PARSER_FUNCTION -> TextStyle.makeStyle(WikitextColorIds.PARSER_FUNCTION, 0, true, false, false)
            WikitextTokenType.TEMPLATE_PARAM -> TextStyle.makeStyle(WikitextColorIds.TEMPLATE_PARAM)
            WikitextTokenType.TEMPLATE_VAR_DELIM -> TextStyle.makeStyle(WikitextColorIds.TEMPLATE_VAR_DELIM)
            WikitextTokenType.TEMPLATE_VAR_NAME -> TextStyle.makeStyle(WikitextColorIds.TEMPLATE_VAR_NAME, 0, true, false, false)
            WikitextTokenType.LINK_DELIM -> TextStyle.makeStyle(WikitextColorIds.LINK_DELIM)
            WikitextTokenType.LINK_NAMESPACE -> TextStyle.makeStyle(WikitextColorIds.LINK_NAMESPACE)
            WikitextTokenType.LINK_TITLE -> TextStyle.makeStyle(WikitextColorIds.LINK_TITLE)
            WikitextTokenType.LINK_ANCHOR -> TextStyle.makeStyle(WikitextColorIds.LINK_ANCHOR)
            WikitextTokenType.LINK_DISPLAY -> TextStyle.makeStyle(WikitextColorIds.LINK_DISPLAY)
            WikitextTokenType.EXTERNAL_LINK -> TextStyle.makeStyle(WikitextColorIds.EXTERNAL_LINK)
            WikitextTokenType.EXTENSION_TAG -> TextStyle.makeStyle(WikitextColorIds.EXTENSION_TAG, 0, true, false, false)
            WikitextTokenType.HTML_TAG -> TextStyle.makeStyle(WikitextColorIds.HTML_TAG, 0, true, false, false)
            WikitextTokenType.TAG_ATTR_NAME -> TextStyle.makeStyle(WikitextColorIds.TAG_ATTR_NAME)
            WikitextTokenType.TAG_ATTR_VALUE -> TextStyle.makeStyle(WikitextColorIds.TAG_ATTR_VALUE)
            WikitextTokenType.VERBATIM_BODY -> TextStyle.makeStyle(WikitextColorIds.VERBATIM_BODY)
            WikitextTokenType.BOLD_ITALIC -> TextStyle.makeStyle(WikitextColorIds.BOLD_TEXT, 0, true, true, false)
            WikitextTokenType.BOLD -> TextStyle.makeStyle(WikitextColorIds.BOLD_TEXT, 0, true, false, false)
            WikitextTokenType.ITALIC -> TextStyle.makeStyle(WikitextColorIds.BOLD_TEXT, 0, false, true, false)
            WikitextTokenType.PUNCTUATION -> TextStyle.makeStyle(WikitextColorIds.PUNCTUATION)
            WikitextTokenType.FOLD_PLACEHOLDER -> TextStyle.makeStyle(WikitextColorIds.FOLD_FG, WikitextColorIds.FOLD_BG, true, false, false)
            WikitextTokenType.SPECIAL_CHAR -> TextStyle.makeStyle(WikitextColorIds.SPECIAL_CHAR_FG, WikitextColorIds.SPECIAL_CHAR_BG, true, false, false)
            WikitextTokenType.HEX_COLOR -> TextStyle.makeStyle(WikitextColorIds.HEX_COLOR_FG, 0, true, false, false)
        }
    }
}

internal fun applyMd3ChromeToScheme(
    target: EditorColorScheme,
    cs: ColorScheme,
    darkMode: Boolean
) {
    val bg = cs.surfaceContainerLowest.toArgb()
    val gutterBg = cs.surfaceContainerLow.toArgb()
    val currentLineBg = cs.surfaceContainerLow.toArgb()
    val textNormal = cs.onSurface.toArgb()
    val lineNum = cs.onSurfaceVariant.copy(alpha = 0.62f).toArgb()
    val lineNumActive = cs.primary.toArgb()
    val divider = cs.outlineVariant.copy(alpha = 0.65f).toArgb()
    val selectionBg = cs.primary.copy(alpha = if (darkMode) 0.30f else 0.20f).toArgb()
    val cursorColor = cs.primary.toArgb()
    val scrollThumb = cs.outline.copy(alpha = 0.45f).toArgb()
    val scrollThumbPressed = cs.primary.copy(alpha = 0.72f).toArgb()
    val scrollTrack = Color.Transparent.toArgb()
    val popupBg = cs.surfaceContainerHigh.toArgb()
    val popupIcon = cs.onSurface.toArgb()
    val delimBg = cs.primaryContainer.copy(alpha = if (darkMode) 0.45f else 0.65f).toArgb()
    val delimFg = cs.onPrimaryContainer.toArgb()

    target.setColor(EditorColorScheme.WHOLE_BACKGROUND, bg)
    target.setColor(EditorColorScheme.LINE_NUMBER_BACKGROUND, gutterBg)
    target.setColor(EditorColorScheme.LINE_NUMBER, lineNum)
    target.setColor(EditorColorScheme.LINE_NUMBER_CURRENT, lineNumActive)
    target.setColor(EditorColorScheme.LINE_DIVIDER, divider)
    target.setColor(EditorColorScheme.CURRENT_LINE, currentLineBg)
    target.setColor(EditorColorScheme.TEXT_NORMAL, textNormal)
    target.setColor(EditorColorScheme.SELECTION_INSERT, cursorColor)
    target.setColor(EditorColorScheme.SELECTION_HANDLE, cursorColor)
    target.setColor(EditorColorScheme.SELECTED_TEXT_BACKGROUND, selectionBg)
    target.setColor(EditorColorScheme.TEXT_SELECTED, textNormal)
    target.setColor(EditorColorScheme.SCROLL_BAR_THUMB, scrollThumb)
    target.setColor(EditorColorScheme.SCROLL_BAR_THUMB_PRESSED, scrollThumbPressed)
    target.setColor(EditorColorScheme.SCROLL_BAR_TRACK, scrollTrack)
    target.setColor(EditorColorScheme.TEXT_ACTION_WINDOW_BACKGROUND, popupBg)
    target.setColor(EditorColorScheme.TEXT_ACTION_WINDOW_ICON_COLOR, popupIcon)
    target.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_BACKGROUND, delimBg)
    target.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_FOREGROUND, delimFg)
    target.setColor(EditorColorScheme.HIGHLIGHTED_DELIMITERS_UNDERLINE, cursorColor)
    target.setColor(EditorColorScheme.NON_PRINTABLE_CHAR, cs.outline.copy(alpha = if (darkMode) 0.72f else 0.62f).toArgb())
    target.setColor(EditorColorScheme.BLOCK_LINE, cs.outlineVariant.copy(alpha = 0.55f).toArgb())
    target.setColor(EditorColorScheme.BLOCK_LINE_CURRENT, cs.primary.copy(alpha = 0.65f).toArgb())
    target.setColor(EditorColorScheme.LINE_NUMBER_PANEL, cs.secondaryContainer.toArgb())
    target.setColor(EditorColorScheme.LINE_NUMBER_PANEL_TEXT, cs.onSecondaryContainer.toArgb())
    target.setColor(EditorColorScheme.UNDERLINE, cs.tertiary.toArgb())
    target.setColor(EditorColorScheme.MATCHED_TEXT_BACKGROUND, cs.tertiaryContainer.copy(alpha = if (darkMode) 0.52f else 0.72f).toArgb())
    target.setColor(EditorColorScheme.STICKY_SCROLL_DIVIDER, cs.outlineVariant.copy(alpha = 0.85f).toArgb())
    target.setColor(EditorColorScheme.TEXT_INLAY_HINT_BACKGROUND, cs.secondaryContainer.toArgb())
    target.setColor(EditorColorScheme.TEXT_INLAY_HINT_FOREGROUND, cs.onSecondaryContainer.toArgb())

    // Diagnostics & tooltips mapped to MD3E semantic roles
    val warningColor = lerp(cs.error, cs.tertiary, 0.52f).toArgb()
    target.setColor(EditorColorScheme.PROBLEM_ERROR, cs.error.toArgb())
    target.setColor(EditorColorScheme.PROBLEM_WARNING, warningColor)
    target.setColor(EditorColorScheme.PROBLEM_TYPO, cs.secondary.toArgb())
    target.setColor(EditorColorScheme.DIAGNOSTIC_TOOLTIP_BACKGROUND, cs.surfaceContainerHigh.toArgb())
    target.setColor(EditorColorScheme.DIAGNOSTIC_TOOLTIP_BRIEF_MSG, cs.onSurface.toArgb())
    target.setColor(EditorColorScheme.DIAGNOSTIC_TOOLTIP_DETAILED_MSG, cs.onSurfaceVariant.toArgb())
    target.setColor(EditorColorScheme.DIAGNOSTIC_TOOLTIP_ACTION, cs.primary.toArgb())
}

private fun applyMd3SyntaxTokensToScheme(
    target: EditorColorScheme,
    cs: ColorScheme,
    darkMode: Boolean
) {
    val bg = cs.surfaceContainerLowest
    val fg = cs.onSurface
    val muted = cs.onSurfaceVariant
    val headingColor = cs.primary
    val headingPunct = lerp(cs.primary, cs.outline, 0.42f)
    val templateNameColor = cs.secondary
    val parserFnColor = lerp(cs.secondary, cs.tertiary, 0.45f)
    val templateParamColor = cs.tertiary
    val linkColor = cs.primary
    val linkLabelColor = lerp(fg, cs.primary, if (darkMode) 0.34f else 0.28f)
    val externalLinkColor = cs.tertiary
    val tagColor = lerp(cs.error, cs.primary, if (darkMode) 0.32f else 0.24f)
    val extTagColor = lerp(cs.error, cs.tertiary, if (darkMode) 0.35f else 0.28f)
    val dslKeywordColor = cs.tertiary
    val commentColor = lerp(muted, bg, if (darkMode) 0.22f else 0.16f)
    val punctColor = lerp(muted, cs.outline, 0.35f)
    val tableOpColor = lerp(cs.secondary, cs.outline, 0.25f)

    target.setColor(WikitextColorIds.COMMENT, commentColor.toArgb())
    target.setColor(WikitextColorIds.HEADING_PUNCT, headingPunct.toArgb())
    target.setColor(WikitextColorIds.HEADING_TEXT, headingColor.toArgb())
    target.setColor(WikitextColorIds.HR, punctColor.toArgb())
    target.setColor(WikitextColorIds.DSL_MAGIC, dslKeywordColor.toArgb())
    target.setColor(WikitextColorIds.DSL_KEY, dslKeywordColor.toArgb())
    target.setColor(WikitextColorIds.TABLE_OP, tableOpColor.toArgb())
    target.setColor(WikitextColorIds.LIST_MARKER, tableOpColor.toArgb())
    target.setColor(WikitextColorIds.TEMPLATE_DELIM, punctColor.toArgb())
    target.setColor(WikitextColorIds.TEMPLATE_NAME, templateNameColor.toArgb())
    target.setColor(WikitextColorIds.PARSER_FUNCTION, parserFnColor.toArgb())
    target.setColor(WikitextColorIds.TEMPLATE_PARAM, templateParamColor.toArgb())
    target.setColor(WikitextColorIds.TEMPLATE_VAR_DELIM, punctColor.toArgb())
    target.setColor(WikitextColorIds.TEMPLATE_VAR_NAME, templateParamColor.toArgb())
    target.setColor(WikitextColorIds.LINK_DELIM, punctColor.toArgb())
    target.setColor(WikitextColorIds.LINK_NAMESPACE, lerp(linkColor, cs.secondary, 0.35f).toArgb())
    target.setColor(WikitextColorIds.LINK_TITLE, linkColor.toArgb())
    target.setColor(WikitextColorIds.LINK_ANCHOR, templateParamColor.toArgb())
    target.setColor(WikitextColorIds.LINK_DISPLAY, linkLabelColor.toArgb())
    target.setColor(WikitextColorIds.EXTERNAL_LINK, externalLinkColor.toArgb())
    target.setColor(WikitextColorIds.EXTENSION_TAG, extTagColor.toArgb())
    target.setColor(WikitextColorIds.HTML_TAG, tagColor.toArgb())
    target.setColor(WikitextColorIds.TAG_ATTR_NAME, templateParamColor.toArgb())
    target.setColor(WikitextColorIds.TAG_ATTR_VALUE, templateNameColor.toArgb())
    target.setColor(WikitextColorIds.VERBATIM_BODY, muted.toArgb())
    target.setColor(WikitextColorIds.BOLD_TEXT, fg.toArgb())
    target.setColor(WikitextColorIds.PUNCTUATION, punctColor.toArgb())
    target.setColor(WikitextColorIds.FOLD_FG, cs.onSecondaryContainer.toArgb())
    target.setColor(WikitextColorIds.FOLD_BG, cs.secondaryContainer.toArgb())
    target.setColor(WikitextColorIds.SPECIAL_CHAR_FG, cs.onErrorContainer.toArgb())
    target.setColor(WikitextColorIds.SPECIAL_CHAR_BG, cs.errorContainer.copy(alpha = if (darkMode) 0.65f else 0.75f).toArgb())
    target.setColor(WikitextColorIds.HEX_COLOR_FG, cs.tertiary.toArgb())
    target.setColor(WikitextColorIds.JSON_KEY, cs.primary.toArgb())
    target.setColor(WikitextColorIds.JSON_STRING, cs.tertiary.toArgb())
    target.setColor(WikitextColorIds.JSON_NUMBER, cs.secondary.toArgb())
    target.setColor(WikitextColorIds.JSON_BOOL, lerp(cs.primary, cs.tertiary, 0.45f).toArgb())
    target.setColor(WikitextColorIds.JSON_NULL, muted.toArgb())
    target.setColor(WikitextColorIds.JSON_PUNCT, punctColor.toArgb())
    target.setColor(WikitextColorIds.JSON_ERROR, cs.error.toArgb())

    // Standard Sora Editor syntax token slots (used by ScribuntoLuaLanguage, LuaSimpleLanguage, etc.)
    // Sora's default EditorColorScheme leaves slots like ATTRIBUTE_VALUE unmapped/invisible on light
    // surfaces and uses light-only defaults on dark surfaces; explicitly bind every slot to MD3E roles.
    val luaNumberColor = lerp(cs.error, cs.tertiary, if (darkMode) 0.35f else 0.28f)
    val luaFunctionColor = lerp(cs.primary, cs.tertiary, 0.48f)
    val luaOperatorColor = lerp(cs.secondary, cs.primary, 0.35f)
    target.setColor(EditorColorScheme.COMMENT, commentColor.toArgb())
    target.setColor(EditorColorScheme.KEYWORD, cs.primary.toArgb())
    target.setColor(EditorColorScheme.LITERAL, cs.tertiary.toArgb())
    target.setColor(EditorColorScheme.ATTRIBUTE_VALUE, luaNumberColor.toArgb())
    target.setColor(EditorColorScheme.ATTRIBUTE_NAME, templateParamColor.toArgb())
    target.setColor(EditorColorScheme.FUNCTION_NAME, luaFunctionColor.toArgb())
    target.setColor(EditorColorScheme.OPERATOR, luaOperatorColor.toArgb())
    target.setColor(EditorColorScheme.ANNOTATION, parserFnColor.toArgb())
    target.setColor(EditorColorScheme.HTML_TAG, tagColor.toArgb())
    target.setColor(EditorColorScheme.IDENTIFIER_NAME, fg.toArgb())
    target.setColor(EditorColorScheme.IDENTIFIER_VAR, fg.toArgb())
}
