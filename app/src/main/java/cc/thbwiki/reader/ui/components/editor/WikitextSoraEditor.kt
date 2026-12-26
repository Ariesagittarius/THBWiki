package cc.thbwiki.reader.ui.components.editor

import android.content.Context
import android.graphics.Typeface
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import cc.thbwiki.reader.data.settings.WikiEditFont
import cc.thbwiki.reader.ui.theme.LocalThbDarkTheme
import io.github.rosemoe.sora.event.ContentChangeEvent
import io.github.rosemoe.sora.event.SelectionChangeEvent
import io.github.rosemoe.sora.event.SubscriptionReceipt
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.DefaultGrammarDefinition
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.widget.CodeEditor
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import org.eclipse.tm4e.core.registry.IGrammarSource
import org.eclipse.tm4e.core.registry.IThemeSource
import java.util.Locale

internal const val WIKITEXT_GRAMMAR_ASSET_PATH = "textmate/wikitext.tmLanguage.json"
internal const val WIKITEXT_SCOPE_NAME = "text.wikitext.thbwiki"

/**
 * Generates a dynamic TextMate JSON theme directly from the active Material 3 [ColorScheme],
 * ensuring Light mode, Dark mode, all 6 THBWiki seed palettes, and Android 12+ Dynamic Color
 * harmonize across headings, templates, links, tags, comments, and THBWiki DSL directives.
 */
object WikitextMd3ThemeBuilder {

    internal fun Color.toHexRgb(): String {
        val argb = this.toArgb()
        return String.format(Locale.US, "#%06X", argb and 0xFFFFFF)
    }

    /**
     * Emits Android `Color.parseColor` compatible `#AARRGGBB` hex for translucent editor chrome colors.
     * Note: Sora's `TextMateColorScheme.applyVSCTheme` passes `colors` values directly into
     * `android.graphics.Color.parseColor(String)`, which expects `#RRGGBB` or `#AARRGGBB`.
     */
    internal fun Color.toHexArgb(): String {
        val argb = this.toArgb()
        val a = (argb ushr 24) and 0xFF
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return String.format(Locale.US, "#%02X%02X%02X%02X", a, r, g, b)
    }

    private fun tokenRule(
        name: String,
        scopes: List<String>,
        foreground: Color,
        fontStyle: String? = null
    ): JsonObject = buildJsonObject {
        put("name", JsonPrimitive(name))
        put("scope", JsonArray(scopes.map { JsonPrimitive(it) }))
        put(
            "settings",
            buildJsonObject {
                put("foreground", JsonPrimitive(foreground.toHexRgb()))
                if (!fontStyle.isNullOrBlank()) {
                    put("fontStyle", JsonPrimitive(fontStyle))
                }
            }
        )
    }

    fun buildThemeJson(colorScheme: ColorScheme, isDark: Boolean): String {
        val bg = colorScheme.surfaceContainerLowest
        val fg = colorScheme.onSurface
        val muted = colorScheme.onSurfaceVariant
        val headingColor = colorScheme.primary
        val headingPunct = lerp(colorScheme.primary, colorScheme.outline, 0.42f)
        val templateNameColor = colorScheme.secondary
        val templateParamColor = colorScheme.tertiary
        val linkColor = colorScheme.primary
        val linkLabelColor = lerp(colorScheme.onSurface, colorScheme.primary, if (isDark) 0.34f else 0.28f)
        val externalLinkColor = colorScheme.tertiary
        val tagColor = lerp(colorScheme.error, colorScheme.primary, if (isDark) 0.32f else 0.24f)
        val dslKeywordColor = colorScheme.tertiary
        val commentColor = lerp(muted, bg, if (isDark) 0.22f else 0.16f)
        val punctColor = lerp(muted, colorScheme.outline, 0.35f)
        val tableOpColor = lerp(colorScheme.secondary, colorScheme.outline, 0.25f)
        val selectionBg = colorScheme.primary.copy(alpha = if (isDark) 0.30f else 0.20f)
        val activeLineBg = colorScheme.surfaceContainerLow

        val root = buildJsonObject {
            put("name", JsonPrimitive(if (isDark) "THBWiki MD3E Dark" else "THBWiki MD3E Light"))
            put("type", JsonPrimitive(if (isDark) "dark" else "light"))
            put(
                "colors",
                buildJsonObject {
                    put("editor.background", JsonPrimitive(bg.toHexRgb()))
                    put("editor.foreground", JsonPrimitive(fg.toHexRgb()))
                    put("editor.lineHighlightBackground", JsonPrimitive(activeLineBg.toHexRgb()))
                    put("editor.selectionBackground", JsonPrimitive(selectionBg.toHexArgb()))
                    put("editorCursor.foreground", JsonPrimitive(colorScheme.primary.toHexRgb()))
                    put("editorLineNumber.foreground", JsonPrimitive(muted.copy(alpha = 0.65f).toHexArgb()))
                    put("editorLineNumber.activeForeground", JsonPrimitive(colorScheme.primary.toHexRgb()))
                    put("editorGutter.background", JsonPrimitive(colorScheme.surfaceContainerLow.toHexRgb()))
                    put("editorIndentGuide.background", JsonPrimitive(colorScheme.outlineVariant.toHexRgb()))
                }
            )
            put(
                "tokenColors",
                buildJsonArray {
                    add(
                        tokenRule(
                            name = "Wikitext Comments",
                            scopes = listOf(
                                "comment.block.html.wikitext",
                                "punctuation.definition.comment.wikitext"
                            ),
                            foreground = commentColor,
                            fontStyle = "italic"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Wikitext Headings",
                            scopes = listOf(
                                "markup.heading.wikitext",
                                "entity.name.section.wikitext"
                            ),
                            foreground = headingColor,
                            fontStyle = "bold"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Heading Punctuation",
                            scopes = listOf("punctuation.definition.heading.wikitext"),
                            foreground = headingPunct,
                            fontStyle = "bold"
                        )
                    )
                    add(
                        tokenRule(
                            name = "THBWiki DSL & Magic Words",
                            scopes = listOf("keyword.control.dsl.thbwiki"),
                            foreground = dslKeywordColor,
                            fontStyle = "bold"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Templates & Parser Functions",
                            scopes = listOf(
                                "entity.name.function.template.wikitext",
                                "support.function.parser.wikitext"
                            ),
                            foreground = templateNameColor,
                            fontStyle = "bold"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Template Parameters",
                            scopes = listOf(
                                "variable.other.parameter.wikitext",
                                "variable.parameter.template.wikitext"
                            ),
                            foreground = templateParamColor
                        )
                    )
                    add(
                        tokenRule(
                            name = "Internal Wiki Links",
                            scopes = listOf(
                                "entity.name.link.wikitext",
                                "support.type.namespace.wikitext",
                                "variable.other.anchor.wikitext"
                            ),
                            foreground = linkColor
                        )
                    )
                    add(
                        tokenRule(
                            name = "Link Display Labels",
                            scopes = listOf("string.other.link.title.wikitext"),
                            foreground = linkLabelColor
                        )
                    )
                    add(
                        tokenRule(
                            name = "External Links",
                            scopes = listOf("markup.underline.link.external.wikitext"),
                            foreground = externalLinkColor,
                            fontStyle = "underline"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Ref / Nowiki / HTML Tags",
                            scopes = listOf(
                                "entity.name.tag.ref.wikitext",
                                "entity.name.tag.nowiki.wikitext",
                                "entity.name.tag.html.wikitext"
                            ),
                            foreground = tagColor,
                            fontStyle = "bold"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Tag Attributes",
                            scopes = listOf("entity.other.attribute-name.wikitext"),
                            foreground = templateParamColor
                        )
                    )
                    add(
                        tokenRule(
                            name = "Attribute Strings",
                            scopes = listOf("string.quoted.double.wikitext"),
                            foreground = templateNameColor
                        )
                    )
                    add(
                        tokenRule(
                            name = "Verbatim / Nowiki Body",
                            scopes = listOf("markup.raw.verbatim.wikitext"),
                            foreground = muted
                        )
                    )
                    add(
                        tokenRule(
                            name = "Bold Italic",
                            scopes = listOf(
                                "markup.bold.italic.wikitext",
                                "markup.bold.italic.content.wikitext"
                            ),
                            foreground = fg,
                            fontStyle = "bold italic"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Bold",
                            scopes = listOf(
                                "markup.bold.wikitext",
                                "markup.bold.content.wikitext"
                            ),
                            foreground = fg,
                            fontStyle = "bold"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Italic",
                            scopes = listOf(
                                "markup.italic.wikitext",
                                "markup.italic.content.wikitext"
                            ),
                            foreground = fg,
                            fontStyle = "italic"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Tables & Lists",
                            scopes = listOf(
                                "keyword.operator.table.wikitext",
                                "punctuation.definition.list.wikitext",
                                "punctuation.separator.hr.wikitext"
                            ),
                            foreground = tableOpColor,
                            fontStyle = "bold"
                        )
                    )
                    add(
                        tokenRule(
                            name = "Wikitext Delimiters & Punctuation",
                            scopes = listOf(
                                "punctuation.definition.template.begin.wikitext",
                                "punctuation.definition.template.end.wikitext",
                                "punctuation.definition.template-var.begin.wikitext",
                                "punctuation.definition.template-var.end.wikitext",
                                "punctuation.definition.link.begin.wikitext",
                                "punctuation.definition.link.end.wikitext",
                                "punctuation.definition.tag.begin.wikitext",
                                "punctuation.definition.tag.end.wikitext",
                                "punctuation.definition.bold.wikitext",
                                "punctuation.definition.italic.wikitext",
                                "punctuation.definition.bold-italic.wikitext",
                                "punctuation.separator.pipe.wikitext",
                                "punctuation.separator.key-value.wikitext"
                            ),
                            foreground = punctColor
                        )
                    )
                }
            )
        }
        return root.toString()
    }
}

/**
 * Custom [TextMateColorScheme] that synchronizes all Sora Editor UI surface, gutter,
 * cursor, selection, delimiter, and popup colors with the active Material 3 [ColorScheme].
 */
private class ThbMd3TextMateColorScheme(
    themeRegistry: ThemeRegistry,
    themeModel: ThemeModel,
    initialMd3Scheme: ColorScheme,
    initialDarkMode: Boolean
) : TextMateColorScheme(themeRegistry, themeModel) {

    // Explicitly nullable because super.<init>() -> EditorColorScheme.<init>() invokes overridden
    // applyDefault() before subclass fields are initialized; nullable prevents R8/kotlinc elision.
    private var md3Scheme: ColorScheme? = null
    private var darkMode: Boolean = false

    init {
        md3Scheme = initialMd3Scheme
        darkMode = initialDarkMode
        applyMd3ChromeColors()
    }

    fun updateMd3Palette(colorScheme: ColorScheme, isDark: Boolean) {
        md3Scheme = colorScheme
        darkMode = isDark
        applyMd3ChromeColors()
    }

    override fun applyDefault() {
        super.applyDefault()
        // Re-apply MD3 chrome slots whenever super resets defaults during theme changes
        if (md3Scheme != null) {
            applyMd3ChromeColors()
        }
    }

    private fun applyMd3ChromeColors() {
        val cs = md3Scheme ?: return
        applyMd3ChromeToScheme(this, cs, darkMode)
    }
}

private fun applyMd3ChromeToScheme(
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
    target.setColor(EditorColorScheme.NON_PRINTABLE_CHAR, cs.outlineVariant.toArgb())
    target.setColor(EditorColorScheme.BLOCK_LINE, cs.outlineVariant.copy(alpha = 0.55f).toArgb())
    target.setColor(EditorColorScheme.BLOCK_LINE_CURRENT, cs.primary.copy(alpha = 0.65f).toArgb())
    target.setColor(EditorColorScheme.LINE_NUMBER_PANEL, cs.secondaryContainer.toArgb())
    target.setColor(EditorColorScheme.LINE_NUMBER_PANEL_TEXT, cs.onSecondaryContainer.toArgb())
    target.setColor(EditorColorScheme.UNDERLINE, cs.tertiary.toArgb())
}

private object WikitextGrammarCache {
    @Volatile
    private var cachedGrammarJson: String? = null

    fun loadGrammarJson(context: Context): String {
        cachedGrammarJson?.let { return it }
        return synchronized(this) {
            cachedGrammarJson ?: context.assets
                .open(WIKITEXT_GRAMMAR_ASSET_PATH)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
                .also { cachedGrammarJson = it }
        }
    }
}

/**
 * Lifecycle-safe owner of a single Sora [CodeEditor] instance with isolated [GrammarRegistry]
 * and [ThemeRegistry] so switching between Edit / Preview / Diff preserves Undo/Redo history,
 * cursor position, and scroll state, while exiting the editor releases all native/TextMate
 * resources with zero memory leaks.
 */
@Stable
class WikitextEditorController(
    context: Context,
    initialColorScheme: ColorScheme,
    initialDark: Boolean,
    initialFontScale: Float,
    initialEditFont: WikiEditFont = WikiEditFont.MONOSPACE,
    private val onUserTextChanged: (String) -> Unit
) {
    val editor: CodeEditor = CodeEditor(context)

    private var themeRegistry: ThemeRegistry? = null
    private var grammarRegistry: GrammarRegistry? = null
    private var textMateColorScheme: ThbMd3TextMateColorScheme? = null
    private var textMateLanguage: TextMateLanguage? = null
    private val receipts = mutableListOf<SubscriptionReceipt<*>>()

    @Volatile
    private var suppressChangeCallbacks = false

    @Volatile
    private var released = false

    val isReleased: Boolean
        get() = released

    private var themeRevision = 0
    private var lastAppliedThemeSignature: Int = 0

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var cursorLine by mutableIntStateOf(1)
        private set
    var cursorColumn by mutableIntStateOf(1)
        private set

    init {
        configureEditorSurface(initialFontScale, initialEditFont)
        applyFallbackMd3Scheme(initialColorScheme, initialDark)
        setupTextMateEngine(context, initialColorScheme, initialDark)
        subscribeEditorEvents()
    }

    private fun applyFallbackMd3Scheme(colorScheme: ColorScheme, isDark: Boolean) {
        runCatching {
            val fallback = EditorColorScheme()
            applyMd3ChromeToScheme(fallback, colorScheme, isDark)
            editor.colorScheme = fallback
        }
    }

    private fun configureEditorSurface(fontScale: Float, editFont: WikiEditFont) {
        runCatching {
            editor.apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                isWordwrap = true
                isLineNumberEnabled = true
                setPinLineNumber(true)
                setHighlightCurrentLine(true)
                setLineSpacing(0f, 1.34f)
                typefaceText = editFont.toAndroidTypeface()
                typefaceLineNumber = Typeface.MONOSPACE
                setTextSize((14.5f * fontScale).coerceIn(12f, 21f))
                isUndoEnabled = true
                isEditable = true
            }
        }
    }

    private fun setupTextMateEngine(
        context: Context,
        colorScheme: ColorScheme,
        isDark: Boolean
    ) {
        var createdThemeRegistry: ThemeRegistry? = null
        var createdGrammarRegistry: GrammarRegistry? = null
        var createdLanguage: TextMateLanguage? = null
        runCatching {
            val tReg = ThemeRegistry().also { createdThemeRegistry = it }
            val gReg = GrammarRegistry(null).also { createdGrammarRegistry = it }

            val themeModel = buildLoadedThemeModel(colorScheme, isDark)
            // Bind theme into isolated GrammarRegistry BEFORE loading grammar / dispatching listeners
            // so TM4E token color IDs match ThbMd3TextMateColorScheme's Theme color map.
            gReg.setTheme(themeModel)
            tReg.loadTheme(themeModel, false)
            tReg.setTheme(themeModel)

            val scheme = ThbMd3TextMateColorScheme(tReg, themeModel, colorScheme, isDark)
            editor.colorScheme = scheme

            val grammarJson = WikitextGrammarCache.loadGrammarJson(context)
            val grammarSource = IGrammarSource.fromString(IGrammarSource.ContentType.JSON, grammarJson)
            val grammarDef = DefaultGrammarDefinition.withGrammarSource(
                grammarSource,
                "wikitext",
                WIKITEXT_SCOPE_NAME
            )
            val lang = TextMateLanguage.create(
                grammarDef,
                gReg,
                tReg,
                false
            ).also { createdLanguage = it }
            lang.isAutoCompleteEnabled = false
            editor.setEditorLanguage(lang)

            themeRegistry = tReg
            grammarRegistry = gReg
            textMateColorScheme = scheme
            textMateLanguage = lang
            lastAppliedThemeSignature = computeThemeSignature(colorScheme, isDark)
        }.onFailure {
            // Graceful fallback: dispose any partial TextMate resources and preserve a usable MD3 editor
            runCatching { editor.setEditorLanguage(null) }
            runCatching { createdLanguage?.destroy() }
            runCatching { createdGrammarRegistry?.dispose() }
            runCatching { createdThemeRegistry?.dispose() }
            themeRegistry = null
            grammarRegistry = null
            textMateColorScheme = null
            textMateLanguage = null
            applyFallbackMd3Scheme(colorScheme, isDark)
            lastAppliedThemeSignature = computeThemeSignature(colorScheme, isDark)
        }
    }

    private fun subscribeEditorEvents() {
        runCatching {
            receipts += editor.subscribeEvent(ContentChangeEvent::class.java) { _, _ ->
                if (released) return@subscribeEvent
                refreshToolbarMetrics()
                if (!suppressChangeCallbacks) {
                    onUserTextChanged(editor.text.toString())
                }
            }
            receipts += editor.subscribeEvent(SelectionChangeEvent::class.java) { _, _ ->
                if (released) return@subscribeEvent
                refreshToolbarMetrics()
            }
        }
    }

    private fun refreshToolbarMetrics() {
        if (released) return
        runCatching {
            canUndo = editor.canUndo()
            canRedo = editor.canRedo()
            val cursor = editor.cursor
            cursorLine = cursor.leftLine + 1
            cursorColumn = cursor.leftColumn + 1
        }
    }

    private fun buildLoadedThemeModel(colorScheme: ColorScheme, isDark: Boolean): ThemeModel {
        themeRevision += 1
        val themeJson = WikitextMd3ThemeBuilder.buildThemeJson(colorScheme, isDark)
        val source = IThemeSource.fromString(IThemeSource.ContentType.JSON, themeJson)
        val model = ThemeModel(source, "thbwiki_md3_$themeRevision")
        model.isDark = isDark
        model.load()
        return model
    }

    private fun computeThemeSignature(cs: ColorScheme, isDark: Boolean): Int {
        var h = if (isDark) 1 else 0
        h = 31 * h + cs.primary.toArgb()
        h = 31 * h + cs.secondary.toArgb()
        h = 31 * h + cs.tertiary.toArgb()
        h = 31 * h + cs.surfaceContainerLowest.toArgb()
        h = 31 * h + cs.onSurface.toArgb()
        h = 31 * h + cs.error.toArgb()
        return h
    }

    fun applyTheme(colorScheme: ColorScheme, isDark: Boolean) {
        if (released) return
        val sig = computeThemeSignature(colorScheme, isDark)
        if (sig == lastAppliedThemeSignature) return
        lastAppliedThemeSignature = sig
        val tReg = themeRegistry
        val gReg = grammarRegistry
        val scheme = textMateColorScheme
        if (tReg == null || gReg == null || scheme == null) {
            applyFallbackMd3Scheme(colorScheme, isDark)
            runCatching { editor.invalidate() }
            return
        }
        runCatching {
            val newModel = buildLoadedThemeModel(colorScheme, isDark)
            // Update isolated GrammarRegistry before dispatching ThemeRegistry listeners
            gReg.setTheme(newModel)
            tReg.loadTheme(newModel, false)
            tReg.setTheme(newModel)
            scheme.updateMd3Palette(colorScheme, isDark)
            textMateLanguage?.analyzeManager?.rerun()
            editor.invalidate()
        }.onFailure {
            applyFallbackMd3Scheme(colorScheme, isDark)
            runCatching { editor.invalidate() }
        }
    }

    fun applyFontScale(fontScale: Float) {
        if (released) return
        runCatching {
            editor.setTextSize((14.5f * fontScale).coerceIn(12f, 21f))
        }
    }

    fun applyEditFont(editFont: WikiEditFont) {
        if (released) return
        runCatching {
            val target = editFont.toAndroidTypeface()
            if (editor.typefaceText != target) {
                editor.typefaceText = target
                editor.invalidate()
            }
        }
    }

    fun setEditable(editable: Boolean) {
        if (released) return
        runCatching {
            editor.isEditable = editable
        }
    }

    /**
     * Loads external text (from server or draft restore) into Sora Editor without echoing back
     * into the user-edit state handler.
     */
    fun setTextProgrammatically(newText: String) {
        if (released) return
        runCatching {
            if (editor.text.toString() == newText) {
                refreshToolbarMetrics()
                return
            }
            suppressChangeCallbacks = true
            try {
                editor.setText(newText)
            } finally {
                suppressChangeCallbacks = false
            }
            refreshToolbarMetrics()
        }
    }

    /**
     * Inserts a Wikitext delimiter pair (`prefix` + `suffix`), wrapping any active selection
     * or placing the cursor squarely inside the delimiters when nothing is selected.
     */
    fun insertOrWrap(prefix: String, suffix: String = "") {
        if (released || !editor.isEditable) return
        runCatching {
            val cursor = editor.cursor
            if (cursor.isSelected && suffix.isNotEmpty()) {
                val content = editor.text
                val selected = runCatching {
                    content.subSequence(cursor.left, cursor.right).toString()
                }.getOrDefault("")
                val wrapped = prefix + selected + suffix
                editor.insertText(wrapped, wrapped.length)
            } else {
                val combined = prefix + suffix
                val cursorPos = prefix.length.coerceIn(0, combined.length)
                editor.insertText(combined, cursorPos)
            }
            editor.requestFocus()
            refreshToolbarMetrics()
        }
    }

    fun undo() {
        if (released || !editor.isEditable) return
        runCatching {
            if (editor.canUndo()) {
                editor.undo()
                refreshToolbarMetrics()
            }
        }
    }

    fun redo() {
        if (released || !editor.isEditable) return
        runCatching {
            if (editor.canRedo()) {
                editor.redo()
                refreshToolbarMetrics()
            }
        }
    }

    fun release() {
        if (released) return
        released = true
        receipts.forEach { runCatching { it.unsubscribe() } }
        receipts.clear()
        runCatching { (editor.parent as? ViewGroup)?.removeView(editor) }
        runCatching { editor.setEditorLanguage(null) }
        runCatching { textMateLanguage?.destroy() }
        textMateLanguage = null
        runCatching { editor.release() }
        runCatching { grammarRegistry?.dispose() }
        runCatching { themeRegistry?.dispose() }
        grammarRegistry = null
        themeRegistry = null
        textMateColorScheme = null
    }
}

private fun WikiEditFont.toAndroidTypeface(): Typeface = when (this) {
    WikiEditFont.MONOSPACE -> Typeface.MONOSPACE
    WikiEditFont.SANS_SERIF -> Typeface.SANS_SERIF
    WikiEditFont.SERIF -> Typeface.SERIF
}

@Composable
fun rememberWikitextEditorController(
    fontScale: Float,
    editFont: WikiEditFont = WikiEditFont.MONOSPACE,
    onUserTextChanged: (String) -> Unit
): WikitextEditorController {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val isDark = LocalThbDarkTheme.current
    val latestCallback by rememberUpdatedState(onUserTextChanged)

    val controller = remember {
        WikitextEditorController(
            context = context,
            initialColorScheme = colorScheme,
            initialDark = isDark,
            initialFontScale = fontScale,
            initialEditFont = editFont,
            onUserTextChanged = { latestCallback(it) }
        )
    }

    LaunchedEffect(colorScheme, isDark) {
        controller.applyTheme(colorScheme, isDark)
    }

    LaunchedEffect(fontScale) {
        controller.applyFontScale(fontScale)
    }

    LaunchedEffect(editFont) {
        controller.applyEditFont(editFont)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.release()
        }
    }

    return controller
}

@Composable
fun WikitextSoraEditorView(
    controller: WikitextEditorController,
    modifier: Modifier = Modifier
) {
    if (controller.isReleased) return
    AndroidView(
        factory = {
            val view = controller.editor
            (view.parent as? ViewGroup)?.removeView(view)
            view
        },
        update = { view ->
            if (!controller.isReleased && view.parent == null) {
                view.requestLayout()
            }
        },
        onRelease = { view ->
            // Detach cleanly without releasing Sora Editor so Edit/Preview/Diff switches preserve undo stack
            (view.parent as? ViewGroup)?.removeView(view)
        },
        modifier = modifier.fillMaxSize()
    )
}
