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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import cc.thbwiki.reader.analytics.AnalyticsBridge
import cc.thbwiki.reader.ui.navigation.ThbWikiNavRoot
import cc.thbwiki.reader.ui.theme.ThbWikiTheme
import java.net.URLDecoder

class MainActivity : ComponentActivity() {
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
        val deepLinkTitle = extractTitleFromIntent(intent)

        setContent {
            val themeSeedIndex by app.repository.preferences.themeSeedIndex.collectAsState(initial = 0)
            val themeMode by app.repository.preferences.themeMode.collectAsState(initial = 0)
            val headingWeightOffset by app.repository.preferences.headingWeightOffset.collectAsState(initial = 0)
            val bodyWeightOffset by app.repository.preferences.bodyWeightOffset.collectAsState(initial = 0)
            val analyticsEnabled by app.repository.preferences.analyticsEnabled.collectAsState(initial = null)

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
                ThbWikiNavRoot(
                    repository = app.repository,
                    initialArticleTitle = deepLinkTitle
                )
            }
        }
    }

    private fun extractTitleFromIntent(intent: Intent?): String? {
        val data = intent?.data ?: return null
        if (data.host != "thwiki.cc") return null
        val path = data.path?.removePrefix("/")?.trim().orEmpty()
        if (path.isBlank() || path == "首页") return null
        return runCatching {
            URLDecoder.decode(path, "UTF-8").replace("_", " ")
        }.getOrNull()
    }
}
