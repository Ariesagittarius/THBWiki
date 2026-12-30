package cc.thbwiki.reader.data.local

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString

@Entity(tableName = "reading_history")
data class HistoryEntity(
    @PrimaryKey val title: String,
    val displayTitle: String,
    val namespace: Int,
    val description: String,
    val thumbnailUrl: String?,
    val visitedAt: Long
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val title: String,
    val displayTitle: String,
    val namespace: Int,
    val description: String,
    val thumbnailUrl: String?,
    val savedAt: Long
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long
)

enum class OfflinePinMode {
    MANUAL,
    FAVORITE_AUTO;

    companion object {
        fun fromStored(raw: String?): OfflinePinMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MANUAL
    }
}

/**
 * Lightweight Room index for offline articles.
 * Heavy HTML/sections/SMW payloads are never stored as SQLite BLOBs (avoiding CursorWindow 2MB
 * row limits and SQLite bloat); instead they are Gzip-compressed and content-addressed on disk
 * at `filesDir/offline_snapshots/<contentSha256>.gz`.
 */
@Entity(tableName = "offline_articles")
data class OfflineArticleEntity(
    @PrimaryKey val normalizedTitle: String,
    val pageId: Int,
    val revId: Long,
    val displayTitle: String,
    val namespace: Int,
    val description: String = "",
    val thumbnailUrl: String? = null,
    val heroMediaHash: String? = null,
    val savedAt: Long,
    val lastAccessedAt: Long,
    val contentSha256: String,
    val compressedBytes: Long,
    val pinMode: String = OfflinePinMode.MANUAL.name,
    val readingStateJson: String = ""
)

@Immutable
data class OfflineArticleMetadata(
    val normalizedTitle: String,
    val pageId: Int,
    val revId: Long,
    val displayTitle: String,
    val namespace: Int,
    val description: String = "",
    val thumbnailUrl: String? = null,
    val heroMediaHash: String? = null,
    val savedAt: Long,
    val lastAccessedAt: Long,
    val contentSha256: String,
    val compressedBytes: Long,
    val pinMode: OfflinePinMode = OfflinePinMode.MANUAL,
    val hasReadingState: Boolean = false
) {
    val title: String get() = normalizedTitle
}

fun OfflineArticleEntity.toMetadata(): OfflineArticleMetadata = OfflineArticleMetadata(
    normalizedTitle = normalizedTitle,
    pageId = pageId,
    revId = revId,
    displayTitle = displayTitle,
    namespace = namespace,
    description = description,
    thumbnailUrl = thumbnailUrl,
    heroMediaHash = heroMediaHash,
    savedAt = savedAt,
    lastAccessedAt = lastAccessedAt,
    contentSha256 = contentSha256,
    compressedBytes = compressedBytes,
    pinMode = OfflinePinMode.fromStored(pinMode),
    hasReadingState = readingStateJson.isNotBlank()
)

@Dao
interface OfflineArticleDao {
    @Query("SELECT * FROM offline_articles ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<OfflineArticleEntity>>

    @Query("SELECT * FROM offline_articles WHERE normalizedTitle = :normalizedTitle LIMIT 1")
    fun observeByTitle(normalizedTitle: String): Flow<OfflineArticleEntity?>

    @Query("SELECT EXISTS(SELECT 1 FROM offline_articles WHERE normalizedTitle = :normalizedTitle)")
    fun observeExists(normalizedTitle: String): Flow<Boolean>

    @Query("SELECT * FROM offline_articles WHERE normalizedTitle = :normalizedTitle LIMIT 1")
    suspend fun getByTitle(normalizedTitle: String): OfflineArticleEntity?

    @Query("SELECT * FROM offline_articles ORDER BY savedAt DESC")
    suspend fun getAll(): List<OfflineArticleEntity>

    @Query("SELECT contentSha256 FROM offline_articles")
    suspend fun getAllContentSha256s(): List<String>

    @Query("SELECT heroMediaHash FROM offline_articles WHERE heroMediaHash IS NOT NULL AND heroMediaHash != ''")
    suspend fun getAllHeroMediaHashes(): List<String>

    @Query("SELECT EXISTS(SELECT 1 FROM offline_articles WHERE normalizedTitle = :normalizedTitle)")
    suspend fun exists(normalizedTitle: String): Boolean

    @Query("SELECT COALESCE(SUM(compressedBytes), 0) FROM offline_articles")
    fun observeTotalBytes(): Flow<Long>

    @Query("SELECT COALESCE(SUM(compressedBytes), 0) FROM offline_articles")
    suspend fun getTotalBytes(): Long

    @Query("SELECT COUNT(*) FROM offline_articles")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: OfflineArticleEntity)

    @Query("UPDATE offline_articles SET lastAccessedAt = :accessedAt WHERE normalizedTitle = :normalizedTitle")
    suspend fun touchLastAccessed(normalizedTitle: String, accessedAt: Long)

    @Query("UPDATE offline_articles SET readingStateJson = :readingStateJson, lastAccessedAt = :accessedAt WHERE normalizedTitle = :normalizedTitle")
    suspend fun updateReadingState(normalizedTitle: String, readingStateJson: String, accessedAt: Long)

    @Query("UPDATE offline_articles SET pinMode = :pinMode WHERE normalizedTitle = :normalizedTitle")
    suspend fun updatePinMode(normalizedTitle: String, pinMode: String)

    @Query("DELETE FROM offline_articles WHERE normalizedTitle = :normalizedTitle")
    suspend fun deleteByTitle(normalizedTitle: String)

    @Query("DELETE FROM offline_articles WHERE normalizedTitle IN (:normalizedTitles)")
    suspend fun deleteByTitles(normalizedTitles: List<String>)

    @Query("DELETE FROM offline_articles")
    suspend fun clearAll()
}

@Dao
interface WikiLocalDao {
    @Query("SELECT * FROM reading_history ORDER BY visitedAt DESC LIMIT 60")
    fun observeHistory(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(item: HistoryEntity)

    @Query("DELETE FROM reading_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM favorites ORDER BY savedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE title = :title)")
    fun observeIsFavorite(title: String): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavorite(item: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE title = :title")
    suspend fun deleteFavorite(title: String)

    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 15")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchQuery(item: SearchHistoryEntity)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()
}

@Database(
    entities = [
        HistoryEntity::class,
        FavoriteEntity::class,
        SearchHistoryEntity::class,
        OfflineArticleEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wikiDao(): WikiLocalDao
    abstract fun offlineArticleDao(): OfflineArticleDao

    companion object {
        const val CREATE_OFFLINE_INDEX_V3_SQL: String =
            "CREATE TABLE IF NOT EXISTS `offline_articles` (" +
                "`normalizedTitle` TEXT NOT NULL, " +
                "`pageId` INTEGER NOT NULL, " +
                "`revId` INTEGER NOT NULL, " +
                "`displayTitle` TEXT NOT NULL, " +
                "`namespace` INTEGER NOT NULL, " +
                "`description` TEXT NOT NULL, " +
                "`thumbnailUrl` TEXT, " +
                "`heroMediaHash` TEXT, " +
                "`savedAt` INTEGER NOT NULL, " +
                "`lastAccessedAt` INTEGER NOT NULL, " +
                "`contentSha256` TEXT NOT NULL, " +
                "`compressedBytes` INTEGER NOT NULL, " +
                "`pinMode` TEXT NOT NULL, " +
                "`readingStateJson` TEXT NOT NULL, " +
                "PRIMARY KEY(`normalizedTitle`)" +
                ")"

        val MIGRATION_1_3: Migration = object : Migration(1, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_OFFLINE_INDEX_V3_SQL)
            }
        }

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `offline_articles`")
                db.execSQL(CREATE_OFFLINE_INDEX_V3_SQL)
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "thbwiki_native.db")
                .addMigrations(MIGRATION_1_3, MIGRATION_2_3)
                .build()
    }
}

private val Context.readerDataStore by preferencesDataStore(name = "reader_prefs")

class ReaderPreferences(private val context: Context) {
    private val fontScaleKey = floatPreferencesKey("reader_font_scale")
    private val themeSeedKey = intPreferencesKey("reader_theme_seed")
    private val themeModeKey = intPreferencesKey("reader_theme_mode") // 0 = follow system, 1 = light, 2 = dark
    private val headingWeightOffsetKey = intPreferencesKey("reader_heading_weight_offset")
    private val bodyWeightOffsetKey = intPreferencesKey("reader_body_weight_offset")
    private val immersiveThemeKey = androidx.datastore.preferences.core.booleanPreferencesKey("reader_immersive_theme")
    private val analyticsEnabledKey = androidx.datastore.preferences.core.booleanPreferencesKey("analytics_clarity_enabled")
    private val editingFeaturesEnabledKey = androidx.datastore.preferences.core.booleanPreferencesKey("editing_features_enabled")
    private val dismissedUpdateIdKey = androidx.datastore.preferences.core.stringPreferencesKey("dismissed_update_notice_id")
    private val pageTransitionModeKey = intPreferencesKey("page_transition_mode")
    private val linkOpenModeKey = intPreferencesKey("link_open_mode")
    private val linkModeFabEnabledKey = androidx.datastore.preferences.core.booleanPreferencesKey("link_mode_fab_enabled")
    private val linkModeFabSnapRightKey = androidx.datastore.preferences.core.booleanPreferencesKey("link_mode_fab_snap_right")
    private val linkModeFabXFractionKey = floatPreferencesKey("link_mode_fab_x_fraction")
    private val linkModeFabYFractionKey = floatPreferencesKey("link_mode_fab_y_fraction")
    private val savedSmwPresetsKey = androidx.datastore.preferences.core.stringPreferencesKey("saved_smw_presets_json")

    // Device-local native Wikitext editor preferences
    private val editorShowLineNumbersKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_show_line_numbers")
    private val editorWordWrapKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_word_wrap")
    private val editorHighlightCurrentLineKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_highlight_current_line")
    private val editorShowInvisibleCharsKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_show_invisible_chars")
    private val editorAutoCloseKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_auto_close_brackets_tags")
    private val editorBracketMatchingKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_bracket_matching")
    private val editorHighlightSelectionMatchesKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_highlight_selection_matches")
    private val editorStickyScrollKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_sticky_scroll")
    private val editorShowIndentGuidesKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_show_indent_guides")
    private val editorEnableLocalLintKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_enable_local_lint")
    private val editorEnableColorPreviewKey = androidx.datastore.preferences.core.booleanPreferencesKey("editor_enable_color_preview")

    private val smwJson = kotlinx.serialization.json.Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val fontScale: Flow<Float> = context.readerDataStore.data.map { prefs ->
        prefs[fontScaleKey] ?: 1.0f
    }

    val themeSeedIndex: Flow<Int> = context.readerDataStore.data.map { prefs ->
        prefs[themeSeedKey] ?: 0
    }

    val themeMode: Flow<Int> = context.readerDataStore.data.map { prefs ->
        (prefs[themeModeKey] ?: 0).coerceIn(0, 2)
    }

    /** 0 = SharedAxisX, 1 = CrossActivity, 2 = Crossfade */
    val pageTransitionMode: Flow<Int> = context.readerDataStore.data.map { prefs ->
        (prefs[pageTransitionModeKey] ?: 1).coerceIn(0, 2)
    }

    /** 0 = 新页面打开 (stack push), 1 = 原页面打开 (same-level in-place replace) */
    val linkOpenMode: Flow<Int> = context.readerDataStore.data.map { prefs ->
        (prefs[linkOpenModeKey] ?: 0).coerceIn(0, 1)
    }

    val linkModeFabEnabled: Flow<Boolean> = context.readerDataStore.data.map { prefs ->
        prefs[linkModeFabEnabledKey] ?: false
    }

    val linkModeFabXFraction: Flow<Float> = context.readerDataStore.data.map { prefs ->
        val savedX = prefs[linkModeFabXFractionKey]
        if (savedX != null) {
            savedX.coerceIn(0f, 1f)
        } else {
            if (prefs[linkModeFabSnapRightKey] ?: true) 1f else 0f
        }
    }

    val linkModeFabYFraction: Flow<Float> = context.readerDataStore.data.map { prefs ->
        (prefs[linkModeFabYFractionKey] ?: 0.58f).coerceIn(0f, 1f)
    }

    val headingWeightOffset: Flow<Int> = context.readerDataStore.data.map { prefs ->
        (prefs[headingWeightOffsetKey] ?: 0).coerceIn(-2, 1)
    }

    val bodyWeightOffset: Flow<Int> = context.readerDataStore.data.map { prefs ->
        (prefs[bodyWeightOffsetKey] ?: 0).coerceIn(-1, 1)
    }

    val immersiveThemeEnabled: Flow<Boolean> = context.readerDataStore.data.map { prefs ->
        prefs[immersiveThemeKey] ?: false
    }

    val analyticsEnabled: Flow<Boolean> = context.readerDataStore.data.map { prefs ->
        prefs[analyticsEnabledKey] ?: true
    }

    /** Device-local master toggle for all editing, page-creation, and HotCat facilities. */
    val editingFeaturesEnabled: Flow<Boolean> = context.readerDataStore.data.map { prefs ->
        prefs[editingFeaturesEnabledKey] ?: true
    }

    val dismissedUpdateId: Flow<String> = context.readerDataStore.data.map { prefs ->
        prefs[dismissedUpdateIdKey].orEmpty()
    }

    val localEditorPreferences: Flow<cc.thbwiki.reader.data.editor.LocalEditorPreferences> =
        context.readerDataStore.data.map { prefs ->
            cc.thbwiki.reader.data.editor.LocalEditorPreferences(
                showLineNumbers = prefs[editorShowLineNumbersKey] ?: true,
                wordWrap = prefs[editorWordWrapKey] ?: true,
                highlightCurrentLine = prefs[editorHighlightCurrentLineKey] ?: true,
                showInvisibleChars = prefs[editorShowInvisibleCharsKey] ?: false,
                autoCloseBracketsAndTags = prefs[editorAutoCloseKey] ?: true,
                bracketMatching = prefs[editorBracketMatchingKey] ?: true,
                highlightSelectionMatches = prefs[editorHighlightSelectionMatchesKey] ?: true,
                stickyScroll = prefs[editorStickyScrollKey] ?: true,
                showIndentGuides = prefs[editorShowIndentGuidesKey] ?: true,
                enableLocalLint = prefs[editorEnableLocalLintKey] ?: true,
                enableColorPreview = prefs[editorEnableColorPreviewKey] ?: true
            )
        }

    val savedSmwPresets: Flow<List<cc.thbwiki.reader.data.model.SavedSmwPreset>> =
        context.readerDataStore.data.map { prefs ->
            val raw = prefs[savedSmwPresetsKey].orEmpty()
            if (raw.isBlank()) {
                emptyList()
            } else {
                runCatching {
                    smwJson.decodeFromString<List<cc.thbwiki.reader.data.model.SavedSmwPreset>>(raw)
                }.getOrDefault(emptyList())
            }
        }

    suspend fun setFontScale(scale: Float) {
        context.readerDataStore.edit { prefs ->
            prefs[fontScaleKey] = scale.coerceIn(0.85f, 1.35f)
        }
    }

    suspend fun setThemeSeedIndex(index: Int) {
        context.readerDataStore.edit { prefs ->
            prefs[themeSeedKey] = index.coerceIn(0, 6)
        }
    }

    suspend fun setThemeMode(mode: Int) {
        context.readerDataStore.edit { prefs ->
            prefs[themeModeKey] = mode.coerceIn(0, 2)
        }
    }

    suspend fun setPageTransitionMode(mode: Int) {
        context.readerDataStore.edit { prefs ->
            prefs[pageTransitionModeKey] = mode.coerceIn(0, 2)
        }
    }

    suspend fun setLinkOpenMode(mode: Int) {
        context.readerDataStore.edit { prefs ->
            prefs[linkOpenModeKey] = mode.coerceIn(0, 1)
        }
    }

    suspend fun setLinkModeFabEnabled(enabled: Boolean) {
        context.readerDataStore.edit { prefs ->
            prefs[linkModeFabEnabledKey] = enabled
        }
    }

    suspend fun setLinkModeFabPosition(xFraction: Float, yFraction: Float) {
        context.readerDataStore.edit { prefs ->
            prefs[linkModeFabXFractionKey] = xFraction.coerceIn(0f, 1f)
            prefs[linkModeFabYFractionKey] = yFraction.coerceIn(0f, 1f)
        }
    }

    suspend fun saveSmwPreset(preset: cc.thbwiki.reader.data.model.SavedSmwPreset) {
        context.readerDataStore.edit { prefs ->
            val existing = prefs[savedSmwPresetsKey].orEmpty().let { raw ->
                if (raw.isBlank()) emptyList()
                else runCatching {
                    smwJson.decodeFromString<List<cc.thbwiki.reader.data.model.SavedSmwPreset>>(raw)
                }.getOrDefault(emptyList())
            }
            val updated = (listOf(preset) + existing.filterNot { it.id == preset.id }).take(24)
            prefs[savedSmwPresetsKey] = smwJson.encodeToString(updated)
        }
    }

    suspend fun deleteSmwPreset(presetId: String) {
        context.readerDataStore.edit { prefs ->
            val existing = prefs[savedSmwPresetsKey].orEmpty().let { raw ->
                if (raw.isBlank()) emptyList()
                else runCatching {
                    smwJson.decodeFromString<List<cc.thbwiki.reader.data.model.SavedSmwPreset>>(raw)
                }.getOrDefault(emptyList())
            }
            val updated = existing.filterNot { it.id == presetId }
            prefs[savedSmwPresetsKey] = smwJson.encodeToString(updated)
        }
    }

    suspend fun setHeadingWeightOffset(offset: Int) {
        context.readerDataStore.edit { prefs ->
            prefs[headingWeightOffsetKey] = offset.coerceIn(-2, 1)
        }
    }

    suspend fun setBodyWeightOffset(offset: Int) {
        context.readerDataStore.edit { prefs ->
            prefs[bodyWeightOffsetKey] = offset.coerceIn(-1, 1)
        }
    }

    suspend fun setImmersiveThemeEnabled(enabled: Boolean) {
        context.readerDataStore.edit { prefs ->
            prefs[immersiveThemeKey] = enabled
        }
    }

    suspend fun setAnalyticsEnabled(enabled: Boolean) {
        context.readerDataStore.edit { prefs ->
            prefs[analyticsEnabledKey] = enabled
        }
    }

    suspend fun setEditingFeaturesEnabled(enabled: Boolean) {
        context.readerDataStore.edit { prefs ->
            prefs[editingFeaturesEnabledKey] = enabled
        }
    }

    suspend fun setDismissedUpdateId(id: String) {
        context.readerDataStore.edit { prefs ->
            prefs[dismissedUpdateIdKey] = id
        }
    }

    suspend fun updateLocalEditorPreferences(
        transform: (cc.thbwiki.reader.data.editor.LocalEditorPreferences) -> cc.thbwiki.reader.data.editor.LocalEditorPreferences
    ) {
        context.readerDataStore.edit { prefs ->
            val current = cc.thbwiki.reader.data.editor.LocalEditorPreferences(
                showLineNumbers = prefs[editorShowLineNumbersKey] ?: true,
                wordWrap = prefs[editorWordWrapKey] ?: true,
                highlightCurrentLine = prefs[editorHighlightCurrentLineKey] ?: true,
                showInvisibleChars = prefs[editorShowInvisibleCharsKey] ?: false,
                autoCloseBracketsAndTags = prefs[editorAutoCloseKey] ?: true,
                bracketMatching = prefs[editorBracketMatchingKey] ?: true,
                highlightSelectionMatches = prefs[editorHighlightSelectionMatchesKey] ?: true,
                stickyScroll = prefs[editorStickyScrollKey] ?: true,
                showIndentGuides = prefs[editorShowIndentGuidesKey] ?: true,
                enableLocalLint = prefs[editorEnableLocalLintKey] ?: true,
                enableColorPreview = prefs[editorEnableColorPreviewKey] ?: true
            )
            val next = transform(current)
            prefs[editorShowLineNumbersKey] = next.showLineNumbers
            prefs[editorWordWrapKey] = next.wordWrap
            prefs[editorHighlightCurrentLineKey] = next.highlightCurrentLine
            prefs[editorShowInvisibleCharsKey] = next.showInvisibleChars
            prefs[editorAutoCloseKey] = next.autoCloseBracketsAndTags
            prefs[editorBracketMatchingKey] = next.bracketMatching
            prefs[editorHighlightSelectionMatchesKey] = next.highlightSelectionMatches
            prefs[editorStickyScrollKey] = next.stickyScroll
            prefs[editorShowIndentGuidesKey] = next.showIndentGuides
            prefs[editorEnableLocalLintKey] = next.enableLocalLint
            prefs[editorEnableColorPreviewKey] = next.enableColorPreview
        }
    }
}
