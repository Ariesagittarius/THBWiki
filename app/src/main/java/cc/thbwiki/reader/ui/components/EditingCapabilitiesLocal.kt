package cc.thbwiki.reader.ui.components

import androidx.compose.runtime.compositionLocalOf
import cc.thbwiki.reader.data.editor.EditingCapabilities

/**
 * Ambient device-local switch controlling whether all editing facilities are enabled.
 * Defaults to `true` for compatibility with existing users.
 */
val LocalEditingFeaturesEnabled = compositionLocalOf { true }

/**
 * Derived pure capability view corresponding to [LocalEditingFeaturesEnabled].
 */
val LocalEditingCapabilities = compositionLocalOf { EditingCapabilities.ENABLED }
