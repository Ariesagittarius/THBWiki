package cc.thbwiki.reader.data.settings

import androidx.compose.runtime.Immutable
import kotlin.math.roundToInt

/**
 * MediaWiki `editfont` preference values for the native Wikitext editor.
 */
@Immutable
enum class WikiEditFont(
    val remoteValue: String,
    val displayLabel: String
) {
    MONOSPACE("monospace", "等宽"),
    SANS_SERIF("sans-serif", "无衬线"),
    SERIF("serif", "衬线");

    companion object {
        fun fromRemoteValue(raw: String?): WikiEditFont {
            val normalized = raw?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { it.remoteValue == normalized } ?: MONOSPACE
        }
    }
}

/**
 * Declarative strongly-typed descriptor binding a domain preference value [T] to its
 * MediaWiki `userinfo.options` / `action=options` remote option key.
 *
 * Returning `null` from [encode] instructs MediaWiki `action=options` to reset the key
 * back to the wiki's site default.
 */
@Immutable
data class WikiOptionDescriptor<T>(
    val remoteKey: String,
    val defaultValue: T,
    val encode: (T) -> String?,
    val decode: (String?) -> T,
    val coerce: (T) -> T = { it }
) {
    fun decodeCoerced(raw: String?): T = coerce(decode(raw))

    fun decodeFrom(rawOptions: Map<String, String?>): T {
        if (!rawOptions.containsKey(remoteKey)) return coerce(defaultValue)
        return decodeCoerced(rawOptions[remoteKey])
    }

    fun encodeCoerced(value: T): String? = encode(coerce(value))
}

/**
 * Phase 1 standard MediaWiki preference descriptors.
 */
object WikiOptionCatalog {

    private fun booleanOption(
        remoteKey: String,
        defaultValue: Boolean
    ): WikiOptionDescriptor<Boolean> = WikiOptionDescriptor(
        remoteKey = remoteKey,
        defaultValue = defaultValue,
        encode = { value -> if (value) "1" else "0" },
        decode = { raw ->
            when (raw?.trim()?.lowercase()) {
                null -> defaultValue
                "1", "true", "yes", "on" -> true
                "0", "false", "no", "off", "" -> false
                else -> defaultValue
            }
        }
    )

    private fun intOption(
        remoteKey: String,
        defaultValue: Int,
        minValue: Int,
        maxValue: Int
    ): WikiOptionDescriptor<Int> = WikiOptionDescriptor(
        remoteKey = remoteKey,
        defaultValue = defaultValue,
        encode = { value -> value.coerceIn(minValue, maxValue).toString() },
        decode = { raw ->
            val trimmed = raw?.trim()
            val parsed = trimmed?.toIntOrNull()
                ?: trimmed?.toDoubleOrNull()?.takeIf { it.isFinite() }?.roundToInt()
            (parsed ?: defaultValue).coerceIn(minValue, maxValue)
        },
        coerce = { value -> value.coerceIn(minValue, maxValue) }
    )

    // --- Editor preferences ---
    val MINOR_DEFAULT: WikiOptionDescriptor<Boolean> = booleanOption(
        remoteKey = "minordefault",
        defaultValue = false
    )

    val FORCE_EDIT_SUMMARY: WikiOptionDescriptor<Boolean> = booleanOption(
        remoteKey = "forceeditsummary",
        defaultValue = false
    )

    val USE_EDIT_WARNING: WikiOptionDescriptor<Boolean> = booleanOption(
        remoteKey = "useeditwarning",
        defaultValue = true
    )

    val EDIT_FONT: WikiOptionDescriptor<WikiEditFont> = WikiOptionDescriptor(
        remoteKey = "editfont",
        defaultValue = WikiEditFont.MONOSPACE,
        encode = { font -> font.remoteValue },
        decode = { raw -> WikiEditFont.fromRemoteValue(raw) }
    )

    // --- Recent changes preferences ---
    val RC_DAYS: WikiOptionDescriptor<Int> = intOption(
        remoteKey = "rcdays",
        defaultValue = 7,
        minValue = 1,
        maxValue = 90
    )

    val RC_LIMIT: WikiOptionDescriptor<Int> = intOption(
        remoteKey = "rclimit",
        defaultValue = 50,
        minValue = 10,
        maxValue = 500
    )

    val RC_HIDE_MINOR: WikiOptionDescriptor<Boolean> = booleanOption(
        remoteKey = "hideminor",
        defaultValue = false
    )

    // --- Watchlist preferences (modeled in Phase 1, consumed by Watchlist UI in Phase 3) ---
    val WATCHLIST_DAYS: WikiOptionDescriptor<Int> = intOption(
        remoteKey = "watchlistdays",
        defaultValue = 7,
        minValue = 1,
        maxValue = 90
    )

    val WATCHLIST_LIMIT: WikiOptionDescriptor<Int> = intOption(
        remoteKey = "wllimit",
        defaultValue = 250,
        minValue = 10,
        maxValue = 500
    )

    val WATCHLIST_HIDE_MINOR: WikiOptionDescriptor<Boolean> = booleanOption(
        remoteKey = "watchlisthideminor",
        defaultValue = false
    )

    val WATCH_DEFAULT: WikiOptionDescriptor<Boolean> = booleanOption(
        remoteKey = "watchdefault",
        defaultValue = false
    )

    val WATCH_CREATIONS: WikiOptionDescriptor<Boolean> = booleanOption(
        remoteKey = "watchcreations",
        defaultValue = false
    )

    // --- Reading display preferences ---
    val SHOW_HIDDEN_CATS: WikiOptionDescriptor<Boolean> = booleanOption(
        remoteKey = "showhiddencats",
        defaultValue = false
    )

    val allPhase1Descriptors: List<WikiOptionDescriptor<*>> = listOf(
        MINOR_DEFAULT,
        FORCE_EDIT_SUMMARY,
        USE_EDIT_WARNING,
        EDIT_FONT,
        RC_DAYS,
        RC_LIMIT,
        RC_HIDE_MINOR,
        WATCHLIST_DAYS,
        WATCHLIST_LIMIT,
        WATCHLIST_HIDE_MINOR,
        WATCH_DEFAULT,
        WATCH_CREATIONS,
        SHOW_HIDDEN_CATS
    )

    val byRemoteKey: Map<String, WikiOptionDescriptor<*>> =
        allPhase1Descriptors.associateBy { it.remoteKey }
}

/**
 * Read-only domain projection of editor preferences consumed by `ArticleEditorScreen`.
 */
@Immutable
data class EditorDefaultsSnapshot(
    val minorDefault: Boolean = WikiOptionCatalog.MINOR_DEFAULT.defaultValue,
    val forceEditSummary: Boolean = WikiOptionCatalog.FORCE_EDIT_SUMMARY.defaultValue,
    val useEditWarning: Boolean = WikiOptionCatalog.USE_EDIT_WARNING.defaultValue,
    val editFont: WikiEditFont = WikiOptionCatalog.EDIT_FONT.defaultValue,
    val watchDefault: Boolean = WikiOptionCatalog.WATCH_DEFAULT.defaultValue,
    val watchCreations: Boolean = WikiOptionCatalog.WATCH_CREATIONS.defaultValue
) {
    companion object {
        fun fromRawOptions(rawOptions: Map<String, String?>): EditorDefaultsSnapshot =
            EditorDefaultsSnapshot(
                minorDefault = WikiOptionCatalog.MINOR_DEFAULT.decodeFrom(rawOptions),
                forceEditSummary = WikiOptionCatalog.FORCE_EDIT_SUMMARY.decodeFrom(rawOptions),
                useEditWarning = WikiOptionCatalog.USE_EDIT_WARNING.decodeFrom(rawOptions),
                editFont = WikiOptionCatalog.EDIT_FONT.decodeFrom(rawOptions),
                watchDefault = WikiOptionCatalog.WATCH_DEFAULT.decodeFrom(rawOptions),
                watchCreations = WikiOptionCatalog.WATCH_CREATIONS.decodeFrom(rawOptions)
            )
    }
}

/**
 * Read-only domain projection of Recent Changes & Watchlist defaults.
 */
@Immutable
data class FeedDefaultsSnapshot(
    val recentChangesDays: Int = WikiOptionCatalog.RC_DAYS.defaultValue,
    val recentChangesLimit: Int = WikiOptionCatalog.RC_LIMIT.defaultValue,
    val recentChangesHideMinor: Boolean = WikiOptionCatalog.RC_HIDE_MINOR.defaultValue,
    val watchlistDays: Int = WikiOptionCatalog.WATCHLIST_DAYS.defaultValue,
    val watchlistLimit: Int = WikiOptionCatalog.WATCHLIST_LIMIT.defaultValue,
    val watchlistHideMinor: Boolean = WikiOptionCatalog.WATCHLIST_HIDE_MINOR.defaultValue
) {
    companion object {
        fun fromRawOptions(rawOptions: Map<String, String?>): FeedDefaultsSnapshot =
            FeedDefaultsSnapshot(
                recentChangesDays = WikiOptionCatalog.RC_DAYS.decodeFrom(rawOptions),
                recentChangesLimit = WikiOptionCatalog.RC_LIMIT.decodeFrom(rawOptions),
                recentChangesHideMinor = WikiOptionCatalog.RC_HIDE_MINOR.decodeFrom(rawOptions),
                watchlistDays = WikiOptionCatalog.WATCHLIST_DAYS.decodeFrom(rawOptions),
                watchlistLimit = WikiOptionCatalog.WATCHLIST_LIMIT.decodeFrom(rawOptions),
                watchlistHideMinor = WikiOptionCatalog.WATCHLIST_HIDE_MINOR.decodeFrom(rawOptions)
            )
    }
}

/**
 * Phase 2 extension contract for age-rated content visibility policy.
 * Defaults strictly hide R-15, R-18, and R-18G content.
 */
@Immutable
data class ContentRatingPolicy(
    val showR15: Boolean = false,
    val showR18: Boolean = false,
    val showR18G: Boolean = false
) {
    val isAllRestrictedHidden: Boolean
        get() = !showR15 && !showR18 && !showR18G
}

/**
 * Phase 2 extension snapshot carrying THBWiki-specific custom preferences (`userjs-*`,
 * content rating policy, etc.) so future phases plug into [UserSettingsCoordinator]
 * without modifying the core sync engine.
 */
@Immutable
data class ThbCustomPrefsSnapshot(
    val contentRating: ContentRatingPolicy = ContentRatingPolicy(),
    val selectedAchievementTitleKey: String = "",
    val customValues: Map<String, String?> = emptyMap()
)

/**
 * Pluggable codec interface for decoding additional remote option sections in future phases.
 */
interface RemotePrefsSectionCodec<S> {
    val defaultSnapshot: S
    fun decode(rawOptions: Map<String, String?>): S
}

/**
 * Default Phase 1 placeholder codec for [ThbCustomPrefsSnapshot] keeping all restricted
 * ratings hidden until Phase 2 maps THBWiki custom preference keys.
 */
object DefaultThbCustomPrefsCodec : RemotePrefsSectionCodec<ThbCustomPrefsSnapshot> {
    override val defaultSnapshot: ThbCustomPrefsSnapshot = ThbCustomPrefsSnapshot()

    override fun decode(rawOptions: Map<String, String?>): ThbCustomPrefsSnapshot =
        defaultSnapshot
}

/**
 * Read-only domain projection of reading display defaults consumed by `ArticleScreen`.
 */
@Immutable
data class ReadingDisplayDefaultsSnapshot(
    val showHiddenCategories: Boolean = WikiOptionCatalog.SHOW_HIDDEN_CATS.defaultValue,
    val contentRating: ContentRatingPolicy = ContentRatingPolicy()
) {
    companion object {
        fun fromRawOptions(
            rawOptions: Map<String, String?>,
            customPrefs: ThbCustomPrefsSnapshot = ThbCustomPrefsSnapshot()
        ): ReadingDisplayDefaultsSnapshot = ReadingDisplayDefaultsSnapshot(
            showHiddenCategories = WikiOptionCatalog.SHOW_HIDDEN_CATS.decodeFrom(rawOptions),
            contentRating = customPrefs.contentRating
        )
    }
}

/**
 * Lifecycle synchronization state for the active THBWiki account's remote preferences.
 */
@Immutable
sealed interface AccountSettingsSyncState {
    @Immutable
    data object LoggedOut : AccountSettingsSyncState

    @Immutable
    data class Syncing(
        val userId: Int,
        val isSaving: Boolean = false
    ) : AccountSettingsSyncState

    @Immutable
    data class Synced(
        val userId: Int,
        val syncedAtMs: Long
    ) : AccountSettingsSyncState

    @Immutable
    data class Error(
        val userId: Int,
        val message: String,
        val isWriteFailure: Boolean = false
    ) : AccountSettingsSyncState
}

/**
 * Transient sync error event emitted by [UserSettingsCoordinator.syncErrors] for Snackbar feedback.
 */
@Immutable
data class SettingsSyncErrorEvent(
    val message: String,
    val canRetry: Boolean = true,
    val failedKeys: Set<String> = emptySet(),
    val isWriteFailure: Boolean = true,
    val timestampMs: Long = System.currentTimeMillis()
)
