package cc.thbwiki.reader.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import cc.thbwiki.reader.R

/**
 * Bundled Maple Mono code typeface for article code blocks, inline `<code>` pills,
 * parser function documentation, template inspector, and Sora Editor.
 */
val ThbCodeFontFamily: FontFamily = FontFamily(
    Font(R.font.maple_mono_regular, FontWeight.Light),
    Font(R.font.maple_mono_regular, FontWeight.Normal),
    Font(R.font.maple_mono_semibold, FontWeight.Medium),
    Font(R.font.maple_mono_semibold, FontWeight.SemiBold),
    Font(R.font.maple_mono_semibold, FontWeight.Bold)
)

@Volatile
private var cachedMapleMonoTypeface: Typeface? = null

/**
 * Loads and caches the native Android [Typeface] for Maple Mono (used by Sora Editor).
 */
fun loadMapleMonoTypeface(context: Context): Typeface {
    cachedMapleMonoTypeface?.let { return it }
    val loaded = runCatching {
        ResourcesCompat.getFont(context.applicationContext, R.font.maple_mono_regular)
    }.getOrNull() ?: Typeface.MONOSPACE
    cachedMapleMonoTypeface = loaded
    return loaded
}
