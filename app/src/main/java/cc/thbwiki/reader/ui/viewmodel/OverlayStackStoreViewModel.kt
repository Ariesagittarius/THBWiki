package cc.thbwiki.reader.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStoreOwner
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class PersistedEntryHandleState(
    val strings: Map<String, String> = emptyMap(),
    val ints: Map<String, Int> = emptyMap(),
    val longs: Map<String, Long> = emptyMap(),
    val floats: Map<String, Float> = emptyMap(),
    val doubles: Map<String, Double> = emptyMap(),
    val booleans: Map<String, Boolean> = emptyMap()
)

/**
 * Activity-scoped coordinator [ViewModel] wrapping [OverlayViewModelStoreManager] to own
 * isolated [OverlayEntryOwner] instances (each with its own [androidx.lifecycle.ViewModelStore],
 * [androidx.savedstate.SavedStateRegistry], and [androidx.lifecycle.Lifecycle]) and isolated
 * [SavedStateHandle]s for every entry in the reader overlay stack and active editor overlay.
 */
class OverlayStackStoreViewModel(
    val rootSavedStateHandle: SavedStateHandle
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }
    private val storeManager = OverlayViewModelStoreManager(
        parentSavedStateHandle = rootSavedStateHandle
    )
    private val entryHandles = linkedMapOf<String, SavedStateHandle>()

    init {
        restoreEntryHandlesFromRoot()
        rootSavedStateHandle.setSavedStateProvider(KEY_ENTRY_HANDLES_JSON) {
            android.os.Bundle().apply {
                putString(KEY_ENTRY_HANDLES_JSON, serializeEntryHandles())
            }
        }
    }

    fun ownerFor(entryKey: String): OverlayEntryOwner = storeManager.ownerFor(entryKey)

    fun viewModelStoreOwnerFor(entryKey: String): ViewModelStoreOwner = storeManager.ownerFor(entryKey)

    fun savedStateHandleFor(entryKey: String): SavedStateHandle =
        entryHandles.getOrPut(entryKey) { SavedStateHandle() }

    fun retainActiveKeys(activeKeys: Set<String>) {
        storeManager.retainOnly(activeKeys)
        val staleHandles = entryHandles.keys.filter { it !in activeKeys }
        staleHandles.forEach { entryHandles.remove(it) }
    }

    fun evict(entryKey: String) {
        storeManager.evict(entryKey)
        entryHandles.remove(entryKey)
    }

    fun activeKeyCount(): Int = storeManager.activeKeyCount()

    fun hasActiveKey(entryKey: String): Boolean = storeManager.hasActiveKey(entryKey)

    fun exportSavedStateHandlesJson(): String = serializeEntryHandles()

    override fun onCleared() {
        rootSavedStateHandle.clearSavedStateProvider(KEY_ENTRY_HANDLES_JSON)
        storeManager.clearAll()
        entryHandles.clear()
        super.onCleared()
    }

    private fun restoreEntryHandlesFromRoot() {
        val raw = rootSavedStateHandle.get<String>(KEY_ENTRY_HANDLES_JSON) ?: return
        val decoded = runCatching {
            json.decodeFromString<Map<String, PersistedEntryHandleState>>(raw)
        }.getOrNull() ?: return
        decoded.forEach { (key, snap) ->
            val initial = LinkedHashMap<String, Any?>()
            initial.putAll(snap.strings)
            initial.putAll(snap.ints)
            initial.putAll(snap.longs)
            initial.putAll(snap.floats)
            initial.putAll(snap.doubles)
            initial.putAll(snap.booleans)
            entryHandles[key] = SavedStateHandle(initial)
        }
    }

    private fun serializeEntryHandles(): String {
        val out = LinkedHashMap<String, PersistedEntryHandleState>(entryHandles.size)
        entryHandles.forEach { (entryKey, handle) ->
            val strings = LinkedHashMap<String, String>()
            val ints = LinkedHashMap<String, Int>()
            val longs = LinkedHashMap<String, Long>()
            val floats = LinkedHashMap<String, Float>()
            val doubles = LinkedHashMap<String, Double>()
            val booleans = LinkedHashMap<String, Boolean>()
            handle.keys().forEach { k ->
                when (val v = handle.get<Any?>(k)) {
                    is String -> strings[k] = v
                    is Int -> ints[k] = v
                    is Long -> longs[k] = v
                    is Float -> floats[k] = v
                    is Double -> doubles[k] = v
                    is Boolean -> booleans[k] = v
                }
            }
            out[entryKey] = PersistedEntryHandleState(
                strings = strings,
                ints = ints,
                longs = longs,
                floats = floats,
                doubles = doubles,
                booleans = booleans
            )
        }
        return json.encodeToString(out)
    }

    companion object {
        const val KEY_OVERLAY_STACK_SNAPSHOT_JSON = "overlay_stack_snapshot_json"
        const val KEY_ACTIVE_EDITOR_SNAPSHOT_JSON = "overlay_active_editor_snapshot_json"
        const val KEY_ACTIVE_EDITOR_SESSION_ID = "overlay_active_editor_session_id"
        private const val KEY_ENTRY_HANDLES_JSON = "overlay_entry_handles_json"
    }
}
