package cc.thbwiki.reader

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import cc.thbwiki.reader.analytics.AnalyticsBridge
import cc.thbwiki.reader.data.editor.EditingCapabilities
import cc.thbwiki.reader.ui.components.LocalContentRatingPolicy
import cc.thbwiki.reader.ui.components.LocalEditingCapabilities
import cc.thbwiki.reader.ui.components.LocalEditingFeaturesEnabled
import cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
import cc.thbwiki.reader.ui.navigation.ThbWikiNavRoot
import cc.thbwiki.reader.ui.theme.ThbWikiTheme

class MainActivity : ComponentActivity() {
    private var incomingArticleRequest by mutableStateOf<Pair<Long, String>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        super.onCreate(savedInstanceState)

        val app = application as ThbWikiApp
        val deepLinkTitle = ThbWikiLinkRouter.extractTitleFromIntent(intent)

        setContent {
            val themeSeedIndex by app.repository.preferences.themeSeedIndex.collectAsState(initial = 0)
            val themeMode by app.repository.preferences.themeMode.collectAsState(initial = 0)
            val headingWeightOffset by app.repository.preferences.headingWeightOffset.collectAsState(initial = 0)
            val bodyWeightOffset by app.repository.preferences.bodyWeightOffset.collectAsState(initial = 0)
            val analyticsEnabled by app.repository.preferences.analyticsEnabled.collectAsState(initial = null)
            val editingFeaturesEnabled by app.repository.preferences.editingFeaturesEnabled.collectAsState(initial = true)
            val editingCapabilities = EditingCapabilities.fromPreference(editingFeaturesEnabled)
            val readingDisplayDefaults by app.repository.userSettings.readingDisplayDefaults.collectAsState()

            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }

            DisposableEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
                onDispose {}
            }

            LaunchedEffect(analyticsEnabled) {
                val enabled = analyticsEnabled ?: return@LaunchedEffect
                AnalyticsBridge.setOptIn(enabled)
            }

            ThbWikiTheme(
                themeSeedIndex = themeSeedIndex,
                headingWeightOffset = headingWeightOffset,
                bodyWeightOffset = bodyWeightOffset,
                darkTheme = darkTheme
            ) {
                val windowBgArgb = MaterialTheme.colorScheme.background.toArgb()
                DisposableEffect(windowBgArgb) {
                    window.decorView.setBackgroundColor(windowBgArgb)
                    window.setBackgroundDrawable(ColorDrawable(windowBgArgb))
                    onDispose {}
                }
                CompositionLocalProvider(
                    LocalContentRatingPolicy provides readingDisplayDefaults.contentRating,
                    LocalEditingFeaturesEnabled provides editingCapabilities.editingFeaturesEnabled,
                    LocalEditingCapabilities provides editingCapabilities
                ) {
                    ThbWikiNavRoot(
                        repository = app.repository,
                        initialArticleTitle = deepLinkTitle,
                        incomingArticleRequest = incomingArticleRequest
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val title = ThbWikiLinkRouter.extractTitleFromIntent(intent)
        if (!title.isNullOrBlank()) {
            incomingArticleRequest = System.nanoTime() to title
        }
    }
}
