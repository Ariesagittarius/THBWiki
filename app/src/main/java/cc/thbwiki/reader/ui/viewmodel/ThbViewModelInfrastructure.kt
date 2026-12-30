package cc.thbwiki.reader.ui.viewmodel

import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.SavedStateViewModelFactory
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.enableSavedStateHandles
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * Shared JSON codec for lightweight [SavedStateHandle] snapshots.
 * Stores small serializable business metadata (route targets, filters, draft keys)
 * without keeping large AST/HTML/Wikitext payloads in Binder transaction buffers.
 */
object ThbSavedStateJson {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun <T> decode(raw: String?, serializer: KSerializer<T>): T? {
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString(serializer, raw) }.getOrNull()
    }

    fun <T> encode(value: T, serializer: KSerializer<T>): String =
        json.encodeToString(serializer, value)
}

fun <T> SavedStateHandle.getJson(key: String, serializer: KSerializer<T>): T? =
    ThbSavedStateJson.decode(get<String>(key), serializer)

fun <T> SavedStateHandle.setJson(key: String, value: T?, serializer: KSerializer<T>) {
    if (value == null) {
        remove<String>(key)
    } else {
        set(key, ThbSavedStateJson.encode(value, serializer))
    }
}

/**
 * Reusable single-shot UI event channel wrapper for ViewModels.
 * Guarantees snackbars, toasts, clipboard triggers, and navigation requests
 * are consumed once and never replayed across configuration changes.
 */
class ThbEventChannel<E> {
    private val channel = Channel<E>(Channel.BUFFERED)
    val events: Flow<E> = channel.receiveAsFlow()

    fun trySend(event: E) {
        channel.trySend(event)
    }

    suspend fun send(event: E) {
        channel.send(event)
    }
}

/**
 * Lightweight, zero-DI ViewModel factory builder backed by AndroidX [viewModelFactory]
 * and [createSavedStateHandle]. Works uniformly for `NavBackStackEntry` and [OverlayEntryOwner].
 */
inline fun <reified VM : ViewModel> thbViewModelFactory(
    crossinline creator: (SavedStateHandle) -> VM
): ViewModelProvider.Factory = viewModelFactory {
    initializer {
        creator(createSavedStateHandle())
    }
}

/**
 * Obtains a [VM] scoped to the nearest [LocalViewModelStoreOwner] (either a `NavBackStackEntry`
 * or an isolated [OverlayEntryOwner]) with automatic [SavedStateHandle] restoration.
 */
@Composable
inline fun <reified VM : ViewModel> thbScreenViewModel(
    key: String? = null,
    crossinline create: (SavedStateHandle) -> VM
): VM {
    val owner = checkNotNull(LocalViewModelStoreOwner.current) {
        "No ViewModelStoreOwner was provided via LocalViewModelStoreOwner"
    }
    return viewModel(
        modelClass = VM::class.java,
        viewModelStoreOwner = owner,
        key = key,
        factory = thbViewModelFactory { handle -> create(handle) }
    )
}

/**
 * Isolated [ViewModelStoreOwner] + [SavedStateRegistryOwner] for a single overlay stack
 * entry (e.g. a stacked [cc.thbwiki.reader.ui.screens.ArticleScreen] or the full-screen
 * [cc.thbwiki.reader.ui.screens.ArticleEditorScreen]).
 *
 * - Survives configuration changes inside [OverlayViewModelStoreManager] (which lives in an
 *   Activity-scoped [ViewModel]).
 * - Participates in Process Death state saving via its own [SavedStateRegistryController]
 *   bound to the parent [SavedStateHandle].
 * - Syncs its [Lifecycle] with the host so `collectAsStateWithLifecycle()` operates properly.
 * - Clears its [ViewModelStore] and removes its saved-state provider immediately when
 *   popped from the overlay stack, preventing memory leaks across long reading sessions.
 */
class OverlayEntryOwner(
    restoredState: Bundle?
) : ViewModelStoreOwner, SavedStateRegistryOwner, HasDefaultViewModelProviderFactory {

    private val _viewModelStore = ViewModelStore()
    private val lifecycleRegistry = LifecycleRegistry.createUnsafe(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val defaultFactory by lazy(LazyThreadSafetyMode.NONE) {
        SavedStateViewModelFactory(null, this, null)
    }

    init {
        savedStateController.performAttach()
        savedStateController.performRestore(restoredState)
        enableSavedStateHandles()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
    }

    override val viewModelStore: ViewModelStore
        get() = _viewModelStore

    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = defaultFactory

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras().apply {
            set(SAVED_STATE_REGISTRY_OWNER_KEY, this@OverlayEntryOwner)
            set(VIEW_MODEL_STORE_OWNER_KEY, this@OverlayEntryOwner)
        }

    fun syncLifecycleState(hostState: Lifecycle.State, isTop: Boolean) {
        if (lifecycleRegistry.currentState == Lifecycle.State.DESTROYED) return
        val maxEntryState = if (isTop) Lifecycle.State.RESUMED else Lifecycle.State.STARTED
        val target = if (hostState.isAtLeast(maxEntryState)) {
            maxEntryState
        } else if (hostState.isAtLeast(Lifecycle.State.CREATED)) {
            hostState
        } else {
            Lifecycle.State.CREATED
        }
        if (lifecycleRegistry.currentState != target) {
            lifecycleRegistry.currentState = target
        }
    }

    fun saveState(): Bundle = Bundle().also { savedStateController.performSave(it) }

    fun clear() {
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        }
        _viewModelStore.clear()
    }
}

/**
 * Coordinates per-key [OverlayEntryOwner] lifecycles inside a parent [ViewModel]
 * backed by [parentSavedStateHandle].
 */
class OverlayViewModelStoreManager(
    private val parentSavedStateHandle: SavedStateHandle,
    private val stateKeyPrefix: String = "overlay_entry_state_"
) {
    private val owners = linkedMapOf<String, OverlayEntryOwner>()

    fun ownerFor(key: String): OverlayEntryOwner {
        owners[key]?.let { return it }
        val providerKey = "$stateKeyPrefix$key"
        val restored = parentSavedStateHandle.get<Bundle>(providerKey)
        val created = OverlayEntryOwner(restoredState = restored)
        parentSavedStateHandle.setSavedStateProvider(providerKey) {
            created.saveState()
        }
        owners[key] = created
        return created
    }

    fun retainOnly(activeKeys: Set<String>) {
        val staleKeys = owners.keys.filter { it !in activeKeys }
        staleKeys.forEach { evict(it) }
    }

    fun evict(key: String) {
        owners.remove(key)?.clear()
        parentSavedStateHandle.clearSavedStateProvider("$stateKeyPrefix$key")
        parentSavedStateHandle.remove<Bundle>("$stateKeyPrefix$key")
    }

    fun activeKeyCount(): Int = owners.size

    fun hasActiveKey(key: String): Boolean = key in owners

    fun clearAll() {
        owners.values.forEach { it.clear() }
        owners.clear()
    }
}
