package cc.thbwiki.reader.data.local

import android.content.Context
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
    entities = [HistoryEntity::class, FavoriteEntity::class, SearchHistoryEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun wikiDao(): WikiLocalDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "thbwiki_native.db")
                .fallbackToDestructiveMigration()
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
    private val dismissedUpdateIdKey = androidx.datastore.preferences.core.stringPreferencesKey("dismissed_update_notice_id")
    private val pageTransitionModeKey = intPreferencesKey("page_transition_mode")
    private val linkOpenModeKey = intPreferencesKey("link_open_mode")
    private val linkModeFabEnabledKey = androidx.datastore.preferences.core.booleanPreferencesKey("link_mode_fab_enabled")
    private val linkModeFabSnapRightKey = androidx.datastore.preferences.core.booleanPreferencesKey("link_mode_fab_snap_right")
    private val linkModeFabXFractionKey = floatPreferencesKey("link_mode_fab_x_fraction")
    private val linkModeFabYFractionKey = floatPreferencesKey("link_mode_fab_y_fraction")
    private val savedSmwPresetsKey = androidx.datastore.preferences.core.stringPreferencesKey("saved_smw_presets_json")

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
        (prefs[headingWeightOffsetKey] ?: 0).coerceIn(-1, 1)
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

    val dismissedUpdateId: Flow<String> = context.readerDataStore.data.map { prefs ->
        prefs[dismissedUpdateIdKey].orEmpty()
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
            prefs[headingWeightOffsetKey] = offset.coerceIn(-1, 1)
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

    suspend fun setDismissedUpdateId(id: String) {
        context.readerDataStore.edit { prefs ->
            prefs[dismissedUpdateIdKey] = id
        }
    }
}
