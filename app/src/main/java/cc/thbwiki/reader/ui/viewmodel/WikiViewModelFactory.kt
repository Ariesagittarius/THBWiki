package cc.thbwiki.reader.ui.viewmodel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/**
 * Provides an isolated per-overlay-entry [SavedStateHandle] inside [ReaderOverlayStackLayer].
 * Returns null inside standard Navigation routes where [createSavedStateHandle] directly binds
 * to `NavBackStackEntry`'s SavedStateRegistry.
 */
val LocalOverlaySavedStateHandle = staticCompositionLocalOf<SavedStateHandle?> { null }

/**
 * Obtains a [VM] scoped to the current [LocalViewModelStoreOwner] without an external dependency.
 */
@Composable
inline fun <reified VM : ViewModel> wikiViewModel(
    key: String? = null,
    crossinline create: (savedStateHandle: SavedStateHandle) -> VM
): VM {
    val owner = checkNotNull(LocalViewModelStoreOwner.current) {
        "No ViewModelStoreOwner was provided via LocalViewModelStoreOwner"
    }
    val overlayHandle = LocalOverlaySavedStateHandle.current
    return viewModel(
        modelClass = VM::class.java,
        viewModelStoreOwner = owner,
        key = key,
        factory = viewModelFactory {
            initializer {
                create(overlayHandle ?: createSavedStateHandle())
            }
        }
    )
}

/**
 * Obtains a [VM] scoped to the current [LocalViewModelStoreOwner] with a single explicit dependency
 * (e.g. `WikiRepository`) and automatic [SavedStateHandle] injection.
 */
@Composable
inline fun <reified VM : ViewModel, D> wikiViewModel(
    dependency: D,
    key: String? = null,
    crossinline create: (dependency: D, savedStateHandle: SavedStateHandle) -> VM
): VM {
    val owner = checkNotNull(LocalViewModelStoreOwner.current) {
        "No ViewModelStoreOwner was provided via LocalViewModelStoreOwner"
    }
    val overlayHandle = LocalOverlaySavedStateHandle.current
    return viewModel(
        modelClass = VM::class.java,
        viewModelStoreOwner = owner,
        key = key,
        factory = viewModelFactory {
            initializer {
                create(dependency, overlayHandle ?: createSavedStateHandle())
            }
        }
    )
}

/**
 * Convenience composable helper delegating to [thbScreenViewModel] for gateway-injected
 * feature ViewModels.
 */
@Composable
inline fun <reified VM : ViewModelBaseAlias, G> gatewayViewModel(
    gateway: G,
    key: String? = null,
    crossinline create: (gateway: G, savedStateHandle: SavedStateHandle) -> VM
): VM = thbScreenViewModel(key = key) { handle ->
    create(gateway, handle)
}

typealias ViewModelBaseAlias = androidx.lifecycle.ViewModel
