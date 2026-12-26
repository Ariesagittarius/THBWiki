package cc.thbwiki.reader.data.editor

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Immutable
@Serializable
data class EditorDraftRecord(
    val title: String,
    val section: String? = null,
    val sectionTitle: String? = null,
    val wikitext: String,
    val summary: String = "",
    val minor: Boolean = false,
    val baseTimestamp: String? = null,
    val savedAtMs: Long = System.currentTimeMillis()
) {
    val draftKey: String
        get() = buildDraftKey(title, section)

    companion object {
        const val FULL_PAGE_SECTION_SENTINEL = "__FULL__"

        fun buildDraftKey(title: String, section: String?): String {
            val normalizedTitle = title.trim().replace(' ', '_')
            val normalizedSection = section?.trim()?.takeIf { it.isNotEmpty() } ?: FULL_PAGE_SECTION_SENTINEL
            return "$normalizedTitle|$normalizedSection"
        }
    }
}

/**
 * Storage contract for per-page / per-section editor drafts so unit tests can run on pure JVM
 * without Android Context while production uses an isolated DataStore (`thbwiki_editor_drafts`).
 */
interface EditorDraftStore {
    suspend fun loadDraft(title: String, section: String?): EditorDraftRecord?
    suspend fun saveDraft(record: EditorDraftRecord)
    suspend fun deleteDraft(title: String, section: String?)
    suspend fun listDrafts(): List<EditorDraftRecord>
}

private val Context.editorDraftsDataStore by preferencesDataStore(name = "thbwiki_editor_drafts")

class DataStoreEditorDraftStore(
    private val context: Context,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
) : EditorDraftStore {

    companion object {
        private val DRAFTS_MAP_KEY = stringPreferencesKey("editor_drafts_v1_json")
        private const val MAX_STORED_DRAFTS = 32
    }

    override suspend fun loadDraft(title: String, section: String?): EditorDraftRecord? {
        val key = EditorDraftRecord.buildDraftKey(title, section)
        val map = readAllDrafts()
        return map[key]
    }

    override suspend fun saveDraft(record: EditorDraftRecord) {
        val key = record.draftKey
        context.editorDraftsDataStore.edit { prefs ->
            val current = decodeMap(prefs[DRAFTS_MAP_KEY]).toMutableMap()
            current[key] = record
            val pruned = if (current.size > MAX_STORED_DRAFTS) {
                current.entries
                    .sortedByDescending { it.value.savedAtMs }
                    .take(MAX_STORED_DRAFTS)
                    .associate { it.key to it.value }
            } else {
                current
            }
            prefs[DRAFTS_MAP_KEY] = json.encodeToString(pruned)
        }
    }

    override suspend fun deleteDraft(title: String, section: String?) {
        val key = EditorDraftRecord.buildDraftKey(title, section)
        context.editorDraftsDataStore.edit { prefs ->
            val current = decodeMap(prefs[DRAFTS_MAP_KEY]).toMutableMap()
            if (current.remove(key) != null) {
                prefs[DRAFTS_MAP_KEY] = json.encodeToString(current)
            }
        }
    }

    override suspend fun listDrafts(): List<EditorDraftRecord> =
        readAllDrafts().values.sortedByDescending { it.savedAtMs }

    private suspend fun readAllDrafts(): Map<String, EditorDraftRecord> {
        val raw = context.editorDraftsDataStore.data.first()[DRAFTS_MAP_KEY]
        return decodeMap(raw)
    }

    private fun decodeMap(raw: String?): Map<String, EditorDraftRecord> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            json.decodeFromString<Map<String, EditorDraftRecord>>(raw)
        }.getOrDefault(emptyMap())
    }
}

class InMemoryEditorDraftStore : EditorDraftStore {
    private val map = LinkedHashMap<String, EditorDraftRecord>()

    override suspend fun loadDraft(title: String, section: String?): EditorDraftRecord? =
        synchronized(map) { map[EditorDraftRecord.buildDraftKey(title, section)] }

    override suspend fun saveDraft(record: EditorDraftRecord) {
        synchronized(map) {
            map[record.draftKey] = record
        }
    }

    override suspend fun deleteDraft(title: String, section: String?) {
        synchronized(map) {
            map.remove(EditorDraftRecord.buildDraftKey(title, section))
        }
    }

    override suspend fun listDrafts(): List<EditorDraftRecord> =
        synchronized(map) { map.values.sortedByDescending { it.savedAtMs } }
}
