package cc.thbwiki.reader.ui.components.templates

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.noties.jlatexmath.JLatexMathDrawable

/**
 * Mature native LaTeX rendering engine backed by JLaTeXMath-Android (`ru.noties:jlatexmath-android`),
 * rendering real TeX Computer Modern glyphs directly onto Android Canvas bitmaps with LRU caching
 * and zero WebView overhead.
 */
object LatexMathEngine {

    data class RenderedMath(
        val bitmap: ImageBitmap,
        val widthPx: Int,
        val heightPx: Int
    )

    private val cache = LruCache<String, RenderedMath>(160)

    /**
     * Returns true for multi-line or complex environments that should render as a dedicated
     * horizontally scrollable display-math card rather than inline text.
     */
    fun isDisplayFormula(latex: String): Boolean {
        val t = latex.trim()
        return t.contains("\\begin{align") ||
            t.contains("\\begin{equation") ||
            t.contains("\\begin{gather") ||
            t.contains("\\begin{cases") ||
            t.contains("\\begin{matrix") ||
            t.contains("\\begin{pmatrix") ||
            t.contains("\\begin{bmatrix") ||
            t.contains("\\\\") ||
            t.length > 90
    }

    /**
     * Normalizes minor MathJax/MediaWiki TeX dialects so JLaTeXMath parses them cleanly.
     */
    private fun normalizeForJLatexMath(raw: String): String {
        return raw.trim()
            .replace("\\begin{align*}", "\\begin{aligned}")
            .replace("\\end{align*}", "\\end{aligned}")
            .replace("\\begin{align}", "\\begin{aligned}")
            .replace("\\end{align}", "\\end{aligned}")
            .replace("\\begin{eqnarray*}", "\\begin{aligned}")
            .replace("\\end{eqnarray*}", "\\end{aligned}")
            .replace("\\begin{eqnarray}", "\\begin{aligned}")
            .replace("\\end{eqnarray}", "\\end{aligned}")
            .replace("\\iff", "\\Leftrightarrow")
            .replace("\\implies", "\\Rightarrow")
    }

    fun render(
        latex: String,
        textSizePx: Float,
        colorArgb: Int,
        paddingPx: Int = 2
    ): RenderedMath? {
        val normalized = normalizeForJLatexMath(latex)
        if (normalized.isBlank()) return null
        val sizeKey = textSizePx.toInt().coerceAtLeast(12)
        val key = "$sizeKey|$colorArgb|$paddingPx|$normalized"
        synchronized(cache) {
            cache.get(key)?.let { return it }
        }

        val rendered = runCatching {
            val drawable = JLatexMathDrawable.builder(normalized)
                .textSize(textSizePx)
                .color(colorArgb)
                .padding(paddingPx)
                .build()
            val w = drawable.intrinsicWidth.coerceIn(1, 3200)
            val h = drawable.intrinsicHeight.coerceIn(1, 1800)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, w, h)
            drawable.draw(canvas)
            RenderedMath(
                bitmap = bmp.asImageBitmap(),
                widthPx = w,
                heightPx = h
            )
        }.getOrNull()

        if (rendered != null) {
            synchronized(cache) {
                cache.put(key, rendered)
            }
        }
        return rendered
    }
}

/**
 * Full-width horizontally scrollable Material 3 Expressive display-math card for multi-line
 * or complex LaTeX formulas (`\begin{align}...\end{align}`, matrices, long equations).
 */
@Composable
fun LatexDisplayMathCard(
    latex: String,
    fallbackText: String,
    fontScale: Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textColor = MaterialTheme.colorScheme.onSurface
    val textColorArgb = textColor.toArgb()
    val textSizePx = with(density) { (17.5f * fontScale).sp.toPx() }
    val padPx = with(density) { 4.dp.roundToPx() }

    val rendered = remember(latex, textSizePx, textColorArgb) {
        LatexMathEngine.render(
            latex = latex,
            textSizePx = textSizePx,
            colorArgb = textColorArgb,
            paddingPx = padPx
        )
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (rendered != null) {
                val widthDp = with(density) { rendered.widthPx.toDp() }
                val heightDp = with(density) { rendered.heightPx.toDp() }
                Image(
                    bitmap = rendered.bitmap,
                    contentDescription = fallbackText,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .width(widthDp)
                        .height(heightDp)
                )
            } else {
                Text(
                    text = fallbackText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Serif,
                        fontStyle = FontStyle.Italic,
                        fontSize = (14.5f * fontScale).sp
                    ),
                    color = textColor
                )
            }
        }
    }
}
