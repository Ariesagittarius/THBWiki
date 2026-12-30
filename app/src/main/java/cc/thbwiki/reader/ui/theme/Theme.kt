package cc.thbwiki.reader.ui.theme

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.RateReview
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.AndroidFont
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontLoadingStrategy
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.core.content.res.ResourcesCompat
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.thbwiki.reader.R

object ThbColors {
    val PureWhite = Color(0xFFFFFFFF)
    val HeimuMask = Color(0xFF262325)
    val HeimuMaskDark = Color(0xFF3E3A44)
    val RedLink = Color(0xFFB3261E)
    val RedLinkDark = Color(0xFFFF8A80)
}

/**
 * Provides the effective dark-theme state resolved from the user's in-app preference
 * (Follow System / Light / Dark) so every child surface, glass pill, and template renderer stays in sync.
 */
val LocalThbDarkTheme = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Mirrors the system "Remove animations" / Animator Duration Scale accessibility setting
 * so article-body MD3E springs gracefully degrade to instant snaps when requested.
 */
val LocalThbReduceMotion = androidx.compose.runtime.staticCompositionLocalOf { false }

/**
 * Pure swatch seeds (no labels/names required).
 * Index 0..5 = curated pure-white-friendly M3 tonal palettes; 6 = Android 12+ Dynamic Color.
 */
val ThemeSwatchColors: List<Color> = listOf(
    Color(0xFFC93B52), // 0: Crimson
    Color(0xFF1A73E8), // 1: Google Blue
    Color(0xFF1F7A68), // 2: Jade Teal
    Color(0xFF6750A4), // 3: Iris Violet
    Color(0xFFB56B00), // 4: Warm Amber
    Color(0xFF455A64)  // 5: Slate Graphite
)

private fun buildLightScheme(
    primary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondary: Color,
    secondaryContainer: Color,
    onSecondaryContainer: Color,
    tertiary: Color,
    tertiaryContainer: Color,
    onTertiaryContainer: Color,
    surfaceLow: Color,
    surfaceMid: Color,
    surfaceHigh: Color,
    surfaceHighest: Color,
    outline: Color,
    outlineVariant: Color
): ColorScheme = lightColorScheme(
    primary = primary,
    onPrimary = Color.White,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = secondary,
    onSecondary = Color.White,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = onSecondaryContainer,
    tertiary = tertiary,
    onTertiary = Color.White,
    tertiaryContainer = tertiaryContainer,
    onTertiaryContainer = onTertiaryContainer,
    background = ThbColors.PureWhite,
    onBackground = Color(0xFF1C1B1E),
    surface = ThbColors.PureWhite,
    onSurface = Color(0xFF1C1B1E),
    surfaceVariant = surfaceMid,
    onSurfaceVariant = Color(0xFF565359),
    surfaceContainerLowest = ThbColors.PureWhite,
    surfaceContainerLow = surfaceLow,
    surfaceContainer = surfaceMid,
    surfaceContainerHigh = surfaceHigh,
    surfaceContainerHighest = surfaceHighest,
    outline = outline,
    outlineVariant = outlineVariant,
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private fun lightSchemeForSeed(index: Int): ColorScheme = when (index) {
    1 -> buildLightScheme(
        primary = Color(0xFF1A73E8),
        primaryContainer = Color(0xFFE3F0FF),
        onPrimaryContainer = Color(0xFF002B66),
        secondary = Color(0xFF4E607A),
        secondaryContainer = Color(0xFFE9F0FA),
        onSecondaryContainer = Color(0xFF152942),
        tertiary = Color(0xFF2B7A69),
        tertiaryContainer = Color(0xFFDDF5EE),
        onTertiaryContainer = Color(0xFF0A382E),
        surfaceLow = Color(0xFFF7F9FC),
        surfaceMid = Color(0xFFF1F4F9),
        surfaceHigh = Color(0xFFE9EEF6),
        surfaceHighest = Color(0xFFE1E8F2),
        outline = Color(0xFFC4CEDB),
        outlineVariant = Color(0xFFE1E7F0)
    )
    2 -> buildLightScheme(
        primary = Color(0xFF1F7A68),
        primaryContainer = Color(0xFFDDF5EE),
        onPrimaryContainer = Color(0xFF06382E),
        secondary = Color(0xFF4C635D),
        secondaryContainer = Color(0xFFE6F2EE),
        onSecondaryContainer = Color(0xFF132D27),
        tertiary = Color(0xFF3E638C),
        tertiaryContainer = Color(0xFFE3F0FF),
        onTertiaryContainer = Color(0xFF0A2A4D),
        surfaceLow = Color(0xFFF6FAF8),
        surfaceMid = Color(0xFFEFF5F3),
        surfaceHigh = Color(0xFFE7EFEC),
        surfaceHighest = Color(0xFFDFE9E5),
        outline = Color(0xFFBFD0CB),
        outlineVariant = Color(0xFFDCE8E4)
    )
    3 -> buildLightScheme(
        primary = Color(0xFF6750A4),
        primaryContainer = Color(0xFFEFE8FF),
        onPrimaryContainer = Color(0xFF240E5C),
        secondary = Color(0xFF625B71),
        secondaryContainer = Color(0xFFEEEAF7),
        onSecondaryContainer = Color(0xFF1F192B),
        tertiary = Color(0xFF8C4A68),
        tertiaryContainer = Color(0xFFFFE6F0),
        onTertiaryContainer = Color(0xFF3B0C22),
        surfaceLow = Color(0xFFF9F7FC),
        surfaceMid = Color(0xFFF3EFF8),
        surfaceHigh = Color(0xFFECE7F4),
        surfaceHighest = Color(0xFFE5DFEF),
        outline = Color(0xFFC9C2D6),
        outlineVariant = Color(0xFFE4DFEE)
    )
    4 -> buildLightScheme(
        primary = Color(0xFFB56B00),
        primaryContainer = Color(0xFFFFEED6),
        onPrimaryContainer = Color(0xFF422300),
        secondary = Color(0xFF725B42),
        secondaryContainer = Color(0xFFF8EFE4),
        onSecondaryContainer = Color(0xFF2C1D0D),
        tertiary = Color(0xFF4B6B4D),
        tertiaryContainer = Color(0xFFE3F2E4),
        onTertiaryContainer = Color(0xFF102E14),
        surfaceLow = Color(0xFFFCF9F5),
        surfaceMid = Color(0xFFF7F2EB),
        surfaceHigh = Color(0xFFF1EAE0),
        surfaceHighest = Color(0xFFEBE2D6),
        outline = Color(0xFFD5C9BA),
        outlineVariant = Color(0xFFECE3D8)
    )
    5 -> buildLightScheme(
        primary = Color(0xFF455A64),
        primaryContainer = Color(0xFFE8EFF2),
        onPrimaryContainer = Color(0xFF16242B),
        secondary = Color(0xFF5A656B),
        secondaryContainer = Color(0xFFEEF2F4),
        onSecondaryContainer = Color(0xFF1E272C),
        tertiary = Color(0xFF5D5689),
        tertiaryContainer = Color(0xFFEEEBFF),
        onTertiaryContainer = Color(0xFF221C47),
        surfaceLow = Color(0xFFF8F9FA),
        surfaceMid = Color(0xFFF2F4F6),
        surfaceHigh = Color(0xFFEBEEF1),
        surfaceHighest = Color(0xFFE3E7EB),
        outline = Color(0xFFC6CDD3),
        outlineVariant = Color(0xFFE1E5E9)
    )
    else -> buildLightScheme(
        primary = Color(0xFFC93B52),
        primaryContainer = Color(0xFFFFE9ED),
        onPrimaryContainer = Color(0xFF5E0D1E),
        secondary = Color(0xFF8C4A58),
        secondaryContainer = Color(0xFFFFDCE2),
        onSecondaryContainer = Color(0xFF3E0A16),
        tertiary = Color(0xFF2C7A68),
        tertiaryContainer = Color(0xFFDDF5EE),
        onTertiaryContainer = Color(0xFF0A382E),
        surfaceLow = Color(0xFFFBF7F9),
        surfaceMid = Color(0xFFF6F0F3),
        surfaceHigh = Color(0xFFF0E8EC),
        surfaceHighest = Color(0xFFEAE0E5),
        outline = Color(0xFFD0C2C9),
        outlineVariant = Color(0xFFE7DCE1)
    )
}

private fun darkSchemeForSeed(index: Int): ColorScheme {
    val accent = when (index) {
        1 -> Triple(Color(0xFFA8C7FA), Color(0xFF0842A0), Color(0xFFD3E3FD))
        2 -> Triple(Color(0xFF8CD6C3), Color(0xFF0E5142), Color(0xFFAFF2DF))
        3 -> Triple(Color(0xFFD0BCFF), Color(0xFF4F378B), Color(0xFFEADDFF))
        4 -> Triple(Color(0xFFFFB969), Color(0xFF6B3D00), Color(0xFFFFDDB7))
        5 -> Triple(Color(0xFFB0C6D0), Color(0xFF2E434D), Color(0xFFD2E4EC))
        else -> Triple(Color(0xFFFFB2BC), Color(0xFF8C1D35), Color(0xFFFFD9DE))
    }
    val secondaryTriple = when (index) {
        1 -> Triple(Color(0xFFB5C7E0), Color(0xFF2B3F5C), Color(0xFFDCE7F7))
        2 -> Triple(Color(0xFFA8C9BF), Color(0xFF22423A), Color(0xFFD5EDE6))
        3 -> Triple(Color(0xFFCCC2DC), Color(0xFF4A4458), Color(0xFFE8DEF8))
        4 -> Triple(Color(0xFFE2C3A3), Color(0xFF563E26), Color(0xFFFFE2C4))
        5 -> Triple(Color(0xFFBDC8CE), Color(0xFF39464D), Color(0xFFDCE6EB))
        else -> Triple(Color(0xFFE5B8C0), Color(0xFF5B2834), Color(0xFFFFD9DF))
    }
    return darkColorScheme(
        primary = accent.first,
        onPrimary = Color(0xFF141113),
        primaryContainer = accent.second,
        onPrimaryContainer = accent.third,
        secondary = secondaryTriple.first,
        onSecondary = Color(0xFF221519),
        secondaryContainer = secondaryTriple.second,
        onSecondaryContainer = secondaryTriple.third,
        tertiary = Color(0xFF93D6C3),
        onTertiary = Color(0xFF00382D),
        tertiaryContainer = Color(0xFF0E5142),
        onTertiaryContainer = Color(0xFFAFF2DF),
        background = Color(0xFF121214),
        onBackground = Color(0xFFECEAEF),
        surface = Color(0xFF121214),
        onSurface = Color(0xFFECEAEF),
        surfaceVariant = Color(0xFF252428),
        onSurfaceVariant = Color(0xFFC9C5CE),
        surfaceContainerLowest = Color(0xFF0D0D0F),
        surfaceContainerLow = Color(0xFF1A191D),
        surfaceContainer = Color(0xFF201F24),
        surfaceContainerHigh = Color(0xFF2A292E),
        surfaceContainerHighest = Color(0xFF35343A),
        outline = Color(0xFF54515A),
        outlineVariant = Color(0xFF36343B),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6)
    )
}

private val ThbShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/**
 * Latin-only Google Sans custom [AndroidFont] that preserves the device's native system
 * `"sans-serif"` CJK fallback chain (e.g., HyperOS MiSans VF / NotoSansCJK) at the exact
 * requested [FontWeight] (100..900) and [FontStyle].
 */
private class GoogleSansLatinFallbackFont(
    val resId: Int,
    override val weight: FontWeight,
    override val style: FontStyle,
    val mappedWeight: Int = weight.weight
) : AndroidFont(
    loadingStrategy = FontLoadingStrategy.Blocking,
    typefaceLoader = GoogleSansTypefaceLoader,
    variationSettings = FontVariation.Settings()
) {
    fun buildNativeTypeface(context: Context): android.graphics.Typeface {
        val targetWeight = mappedWeight.coerceIn(100, 900)
        val isItalic = style == FontStyle.Italic
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val targetSlant = if (isItalic) {
                android.graphics.fonts.FontStyle.FONT_SLANT_ITALIC
            } else {
                android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT
            }
            val latinFont = android.graphics.fonts.Font.Builder(context.resources, resId)
                .setWeight(targetWeight)
                .setSlant(android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT)
                .build()
            val latinFamily = android.graphics.fonts.FontFamily.Builder(latinFont).build()
            android.graphics.Typeface.CustomFallbackBuilder(latinFamily)
                .setStyle(android.graphics.fonts.FontStyle(targetWeight, targetSlant))
                .setSystemFallback("sans-serif")
                .build()
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val base = ResourcesCompat.getFont(context, resId)
                ?: android.graphics.Typeface.SANS_SERIF
            android.graphics.Typeface.create(base, targetWeight, isItalic)
        } else {
            val base = ResourcesCompat.getFont(context, resId)
                ?: android.graphics.Typeface.SANS_SERIF
            val legacyStyle = when {
                targetWeight >= 600 && isItalic -> android.graphics.Typeface.BOLD_ITALIC
                targetWeight >= 600 -> android.graphics.Typeface.BOLD
                isItalic -> android.graphics.Typeface.ITALIC
                else -> android.graphics.Typeface.NORMAL
            }
            android.graphics.Typeface.create(base, legacyStyle)
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GoogleSansLatinFallbackFont) return false
        return resId == other.resId &&
            weight == other.weight &&
            style == other.style &&
            mappedWeight == other.mappedWeight
    }

    override fun hashCode(): Int {
        var result = resId
        result = 31 * result + weight.hashCode()
        result = 31 * result + style.hashCode()
        result = 31 * result + mappedWeight
        return result
    }
}

private object GoogleSansTypefaceLoader : AndroidFont.TypefaceLoader {
    private val cache = ConcurrentHashMap<Long, android.graphics.Typeface>()

    override fun loadBlocking(context: Context, font: AndroidFont): android.graphics.Typeface? {
        val gsFont = font as? GoogleSansLatinFallbackFont ?: return null
        val key = (gsFont.resId.toLong() shl 16) or
            (gsFont.mappedWeight.toLong() shl 2) or
            (if (gsFont.style == FontStyle.Italic) 1L else 0L)
        return cache.computeIfAbsent(key) { gsFont.buildNativeTypeface(context.applicationContext) }
    }

    override suspend fun awaitLoad(context: Context, font: AndroidFont): android.graphics.Typeface? {
        return loadBlocking(context, font)
    }
}

private val AllStandardFontWeights = listOf(
    FontWeight.Thin,
    FontWeight.ExtraLight,
    FontWeight.Light,
    FontWeight.Normal,
    FontWeight.Medium,
    FontWeight.SemiBold,
    FontWeight.Bold,
    FontWeight.ExtraBold,
    FontWeight.Black
)

private fun googleSansResForWeight(weightValue: Int): Int = when {
    weightValue >= 650 -> R.font.google_sans_bold
    weightValue >= 450 -> R.font.google_sans_medium
    else -> R.font.google_sans_regular
}

private fun mapFontWeightValue(
    baseWeight: Int,
    headingOffset: Int,
    bodyOffset: Int
): Int {
    return if (baseWeight >= 600) {
        (baseWeight + headingOffset.coerceIn(-2, 1) * 100).coerceIn(300, 900)
    } else {
        when (bodyOffset.coerceIn(-1, 1)) {
            -1 -> (baseWeight - 100).coerceAtLeast(200)
            1 -> (baseWeight + 80).coerceAtMost(600)
            else -> baseWeight
        }
    }
}

fun buildGoogleSansFontFamily(
    headingWeightOffset: Int = 0,
    bodyWeightOffset: Int = 0
): FontFamily = FontFamily(
    fonts = buildList {
        for (w in AllStandardFontWeights) {
            val mapped = mapFontWeightValue(w.weight, headingWeightOffset, bodyWeightOffset)
            val resId = googleSansResForWeight(mapped)
            add(GoogleSansLatinFallbackFont(resId = resId, weight = w, style = FontStyle.Normal, mappedWeight = mapped))
            add(GoogleSansLatinFallbackFont(resId = resId, weight = w, style = FontStyle.Italic, mappedWeight = mapped))
        }
    }
)

/**
 * Global typography family: official Google Sans for Latin/numerals,
 * falling back per-glyph to the device's native system `"sans-serif"` CJK font
 * with exact weight fidelity (100..900).
 */
val GoogleSansFontFamily: FontFamily = buildGoogleSansFontFamily()

private val DefaultM3Typography = Typography()

private val PerLineReadingStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
    mode = LineHeightStyle.Mode.PerLine
)

private fun buildThbTypography(fontFamily: FontFamily): Typography = Typography(
    displayLarge = DefaultM3Typography.displayLarge.copy(fontFamily = fontFamily),
    displayMedium = DefaultM3Typography.displayMedium.copy(fontFamily = fontFamily),
    displaySmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineLarge = DefaultM3Typography.headlineLarge.copy(fontFamily = fontFamily),
    headlineMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 26.sp,
        lineHeight = 33.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 16.5.sp,
        lineHeight = 23.sp,
        letterSpacing = (-0.1).sp,
        lineHeightStyle = PerLineReadingStyle
    ),
    titleSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 14.5.sp,
        lineHeight = 20.sp,
        lineHeightStyle = PerLineReadingStyle
    ),
    bodyLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.5.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.1.sp,
        lineHeightStyle = PerLineReadingStyle
    ),
    bodyMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 22.5.sp,
        letterSpacing = 0.1.sp,
        lineHeightStyle = PerLineReadingStyle
    ),
    bodySmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        lineHeightStyle = PerLineReadingStyle
    ),
    labelLarge = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = fontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 15.sp
    )
)

@Composable
fun ThbWikiTheme(
    themeSeedIndex: Int = 0,
    headingWeightOffset: Int = 0,
    bodyWeightOffset: Int = 0,
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val typography = androidx.compose.runtime.remember(headingWeightOffset, bodyWeightOffset) {
        buildThbTypography(buildGoogleSansFontFamily(headingWeightOffset, bodyWeightOffset))
    }
    val colorScheme = when {
        themeSeedIndex == 6 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) {
                dynamicDarkColorScheme(context)
            } else {
                dynamicLightColorScheme(context).copy(
                    background = ThbColors.PureWhite,
                    surface = ThbColors.PureWhite,
                    surfaceContainerLowest = ThbColors.PureWhite
                )
            }
        }
        darkTheme -> darkSchemeForSeed(themeSeedIndex)
        else -> lightSchemeForSeed(themeSeedIndex)
    }

    val reduceMotion = androidx.compose.runtime.remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalThbDarkTheme provides darkTheme,
        LocalThbReduceMotion provides reduceMotion
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = ThbShapes,
            typography = typography,
            content = content
        )
    }
}

/**
 * Extracts a vivid, harmonious dominant accent color from an article hero bitmap.
 */
fun extractDominantAccentColor(bitmap: android.graphics.Bitmap): Color? {
    val scaled = try {
        android.graphics.Bitmap.createScaledBitmap(bitmap, 24, 24, true)
    } catch (_: Throwable) {
        return null
    }
    val hueBuckets = FloatArray(36)
    val satSum = FloatArray(36)
    val valSum = FloatArray(36)
    val weightSum = FloatArray(36)
    val hsv = FloatArray(3)

    for (y in 0 until scaled.height) {
        for (x in 0 until scaled.width) {
            val px = scaled.getPixel(x, y)
            if (android.graphics.Color.alpha(px) < 160) continue
            android.graphics.Color.colorToHSV(px, hsv)
            val s = hsv[1]
            val v = hsv[2]
            if (s < 0.16f || v < 0.15f || v > 0.96f) continue
            val bucket = ((hsv[0] / 10f).toInt()).coerceIn(0, 35)
            val score = s * (1f - kotlin.math.abs(v - 0.56f)) + 0.05f
            hueBuckets[bucket] += score
            satSum[bucket] += s * score
            valSum[bucket] += v * score
            weightSum[bucket] += score
        }
    }
    if (scaled !== bitmap) scaled.recycle()

    var bestIdx = -1
    var bestScore = 0f
    for (i in 0 until 36) {
        if (hueBuckets[i] > bestScore) {
            bestScore = hueBuckets[i]
            bestIdx = i
        }
    }
    if (bestIdx < 0 || weightSum[bestIdx] <= 0f) return null
    val hue = bestIdx * 10f + 5f
    val avgSat = (satSum[bestIdx] / weightSum[bestIdx]).coerceIn(0.45f, 0.78f)
    val avgVal = (valSum[bestIdx] / weightSum[bestIdx]).coerceIn(0.46f, 0.72f)
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, avgSat, avgVal)))
}

private fun hsvColor(h: Float, s: Float, v: Float): Color {
    val normH = ((h % 360f) + 360f) % 360f
    return Color(android.graphics.Color.HSVToColor(floatArrayOf(normH, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))
}

private fun buildDynamicSchemeFromHeroSeed(seed: Color, darkTheme: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(
        android.graphics.Color.rgb(
            (seed.red * 255).toInt(),
            (seed.green * 255).toInt(),
            (seed.blue * 255).toInt()
        ),
        hsv
    )
    val h = hsv[0]
    val s = hsv[1].coerceIn(0.42f, 0.76f)
    val tertH = (h + 150f) % 360f

    return if (darkTheme) {
        darkColorScheme(
            primary = hsvColor(h, (s * 0.65f).coerceIn(0.32f, 0.58f), 0.92f),
            onPrimary = Color(0xFF141113),
            primaryContainer = hsvColor(h, (s * 0.85f).coerceIn(0.42f, 0.72f), 0.42f),
            onPrimaryContainer = hsvColor(h, 0.22f, 0.96f),
            secondary = hsvColor(h, 0.28f, 0.86f),
            onSecondary = Color(0xFF1B191E),
            secondaryContainer = hsvColor(h, 0.34f, 0.32f),
            onSecondaryContainer = hsvColor(h, 0.18f, 0.94f),
            tertiary = hsvColor(tertH, 0.42f, 0.86f),
            onTertiary = Color(0xFF141816),
            tertiaryContainer = hsvColor(tertH, 0.52f, 0.34f),
            onTertiaryContainer = hsvColor(tertH, 0.22f, 0.94f),
            background = Color(0xFF121214),
            onBackground = Color(0xFFECEAEF),
            surface = Color(0xFF121214),
            onSurface = Color(0xFFECEAEF),
            surfaceVariant = Color(0xFF252428),
            onSurfaceVariant = Color(0xFFC9C5CE),
            surfaceContainerLowest = Color(0xFF0D0D0F),
            surfaceContainerLow = Color(0xFF1A191D),
            surfaceContainer = Color(0xFF201F24),
            surfaceContainerHigh = Color(0xFF2A292E),
            surfaceContainerHighest = Color(0xFF35343A),
            outline = Color(0xFF54515A),
            outlineVariant = Color(0xFF36343B),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6)
        )
    } else {
        buildLightScheme(
            primary = hsvColor(h, s, 0.68f),
            primaryContainer = hsvColor(h, 0.16f, 0.98f),
            onPrimaryContainer = hsvColor(h, (s * 0.95f).coerceAtMost(0.85f), 0.30f),
            secondary = hsvColor(h, 0.36f, 0.52f),
            secondaryContainer = hsvColor(h, 0.14f, 0.96f),
            onSecondaryContainer = hsvColor(h, 0.50f, 0.26f),
            tertiary = hsvColor(tertH, 0.55f, 0.54f),
            tertiaryContainer = hsvColor(tertH, 0.14f, 0.96f),
            onTertiaryContainer = hsvColor(tertH, 0.62f, 0.26f),
            surfaceLow = hsvColor(h, 0.03f, 0.985f),
            surfaceMid = hsvColor(h, 0.045f, 0.965f),
            surfaceHigh = hsvColor(h, 0.06f, 0.945f),
            surfaceHighest = hsvColor(h, 0.075f, 0.92f),
            outline = hsvColor(h, 0.10f, 0.80f),
            outlineVariant = hsvColor(h, 0.08f, 0.90f)
        )
    }
}

/**
 * Wraps an article screen with a dynamic ColorScheme derived from its hero artwork when
 * Immersive Mode is enabled and a hero image is present; smoothly animates all palette tokens
 * without tearing down or recreating the child composable subtree.
 */
@Composable
fun ThbImmersiveArticleTheme(
    seedColor: Color?,
    darkTheme: Boolean = LocalThbDarkTheme.current,
    content: @Composable () -> Unit
) {
    val baseScheme = MaterialTheme.colorScheme
    val targetScheme = androidx.compose.runtime.remember(seedColor, darkTheme, baseScheme) {
        if (seedColor == null) baseScheme else buildDynamicSchemeFromHeroSeed(seedColor, darkTheme)
    }
    val spec = tween<Color>(durationMillis = 520, easing = FastOutSlowInEasing)

    val primary = animateColorAsState(targetScheme.primary, spec, label = "imm_primary").value
    val onPrimary = animateColorAsState(targetScheme.onPrimary, spec, label = "imm_onPrimary").value
    val primaryContainer = animateColorAsState(targetScheme.primaryContainer, spec, label = "imm_primaryCont").value
    val onPrimaryContainer = animateColorAsState(targetScheme.onPrimaryContainer, spec, label = "imm_onPrimaryCont").value
    val secondary = animateColorAsState(targetScheme.secondary, spec, label = "imm_secondary").value
    val onSecondary = animateColorAsState(targetScheme.onSecondary, spec, label = "imm_onSecondary").value
    val secondaryContainer = animateColorAsState(targetScheme.secondaryContainer, spec, label = "imm_secondaryCont").value
    val onSecondaryContainer = animateColorAsState(targetScheme.onSecondaryContainer, spec, label = "imm_onSecondaryCont").value
    val tertiary = animateColorAsState(targetScheme.tertiary, spec, label = "imm_tertiary").value
    val onTertiary = animateColorAsState(targetScheme.onTertiary, spec, label = "imm_onTertiary").value
    val tertiaryContainer = animateColorAsState(targetScheme.tertiaryContainer, spec, label = "imm_tertiaryCont").value
    val onTertiaryContainer = animateColorAsState(targetScheme.onTertiaryContainer, spec, label = "imm_onTertiaryCont").value
    val surfaceVariant = animateColorAsState(targetScheme.surfaceVariant, spec, label = "imm_surfVar").value
    val surfaceContainerLow = animateColorAsState(targetScheme.surfaceContainerLow, spec, label = "imm_surfLow").value
    val surfaceContainer = animateColorAsState(targetScheme.surfaceContainer, spec, label = "imm_surfMid").value
    val surfaceContainerHigh = animateColorAsState(targetScheme.surfaceContainerHigh, spec, label = "imm_surfHigh").value
    val surfaceContainerHighest = animateColorAsState(targetScheme.surfaceContainerHighest, spec, label = "imm_surfHighest").value
    val outline = animateColorAsState(targetScheme.outline, spec, label = "imm_outline").value
    val outlineVariant = animateColorAsState(targetScheme.outlineVariant, spec, label = "imm_outlineVar").value

    val animatedScheme = targetScheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        onSecondary = onSecondary,
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onSecondaryContainer,
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onTertiaryContainer,
        surfaceVariant = surfaceVariant,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = outline,
        outlineVariant = outlineVariant
    )

    MaterialExpressiveTheme(
        colorScheme = animatedScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = ThbShapes,
        typography = MaterialTheme.typography,
        content = content
    )
}

/**
 * Clean 3-option appearance selector (Follow System / Light / Dark) in Material 3 Expressive style.
 * Mode values: 0 = Follow System, 1 = Light, 2 = Dark.
 */
@Composable
fun ThemeModeSelectorCard(
    selectedMode: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        Triple(0, "跟随系统", Icons.Rounded.BrightnessAuto),
        Triple(1, "浅色", Icons.Rounded.LightMode),
        Triple(2, "深色", Icons.Rounded.DarkMode)
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (mode, label, icon) ->
                val isSelected = selectedMode.coerceIn(0, 2) == mode
                Surface(
                    onClick = { onSelect(mode) },
                    shape = RoundedCornerShape(13.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = if (isSelected) {
                        null
                    } else {
                        BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        androidx.compose.material3.Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact 3-option predictive back / page transition selector using Material 3 SingleChoiceSegmentedButtonRow.
 * Mode values: 1 = CrossActivity (Android 14/15 opaque rounded-card predictive back),
 * 0 = SharedAxisX (Material 3 Shared Axis X), 2 = Crossfade (minimal fade).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun PageTransitionSelectorCard(
    selectedMode: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        1 to "CrossActivity",
        0 to "SharedAxisX",
        2 to "Crossfade"
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            androidx.compose.material3.Text(
                text = "预测性返回手势",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth()
            ) {
                options.forEachIndexed { idx, (mode, label) ->
                    SegmentedButton(
                        selected = selectedMode.coerceIn(0, 2) == mode,
                        onClick = { onSelect(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = idx,
                            count = options.size
                        ),
                        icon = {}
                    ) {
                        androidx.compose.material3.Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * 2-option article link open behavior selector (New Page stack vs Same-Level In-Place replace).
 * Mode values: 0 = 新页面打开 (stack push), 1 = 原页面打开 (same-level replace).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun LinkOpenModeSelectorCard(
    selectedMode: Int,
    onSelect: (Int) -> Unit,
    fabEnabled: Boolean = false,
    onFabEnabledChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val options = listOf(
        Triple(0, "新页面打开", Icons.Rounded.Layers),
        Triple(1, "原页面打开", Icons.Rounded.SwapHoriz)
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            androidx.compose.material3.Text(
                text = "词条链接打开方式",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier.fillMaxWidth()
            ) {
                options.forEachIndexed { idx, (mode, label, icon) ->
                    val isSelected = selectedMode.coerceIn(0, 1) == mode
                    SegmentedButton(
                        selected = isSelected,
                        onClick = { onSelect(mode) },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = idx,
                            count = options.size
                        ),
                        icon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    ) {
                        androidx.compose.material3.Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (onFabEnabledChange != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    androidx.compose.foundation.layout.Column(
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        androidx.compose.material3.Text(
                            text = "悬浮切换按钮",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        androidx.compose.material3.Text(
                            text = "转为可拖动悬浮小按钮，长按按钮可随时归位",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = fabEnabled,
                        onCheckedChange = onFabEnabledChange
                    )
                }
            }
        }
    }
}

/**
 * Clean 3-step segmented font-weight mapping control for Headings and Body text.
 */
@Composable
fun FontWeightMappingCard(
    headingOffset: Int,
    bodyOffset: Int,
    onHeadingOffsetChange: (Int) -> Unit,
    onBodyOffsetChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val headingOptions = listOf(-2 to "纤细", -1 to "偏细", 0 to "标准", 1 to "偏粗")
    val bodyOptions = listOf(-1 to "偏细", 0 to "标准", 1 to "偏粗")
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FontWeightPresetRow(
                label = "标题字重",
                selected = headingOffset.coerceIn(-2, 1),
                options = headingOptions,
                onSelect = onHeadingOffsetChange
            )
            FontWeightPresetRow(
                label = "正文字重",
                selected = bodyOffset.coerceIn(-1, 1),
                options = bodyOptions,
                onSelect = onBodyOffsetChange
            )
        }
    }
}

@Composable
private fun FontWeightPresetRow(
    label: String,
    selected: Int,
    options: List<Pair<Int, String>>,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        androidx.compose.material3.Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(68.dp)
        )
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (value, text) ->
                val isSelected = selected == value
                Surface(
                    onClick = { onSelect(value) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = if (isSelected) {
                        null
                    } else {
                        BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Text(
                            text = text,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Additional switch row inside the Theme Picker sheet to toggle Immersive Mode.
 */
@Composable
fun ImmersiveThemeToggleRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = { onToggle(!enabled) },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                androidx.compose.material3.Text(
                    text = "沉浸模式",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                androidx.compose.material3.Text(
                    text = "有头图时自动提取头图主色作为词条主题色",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            androidx.compose.material3.Switch(
                checked = enabled,
                onCheckedChange = onToggle
            )
        }
    }
}

/**
 * Restrained MD3E Settings row for Android 12+ "Open by default" domain link handling
 * (`thwiki.cc`) and browser Share-to-App switching.
 */
@Composable
fun DefaultLinkHandlingRow(
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var linkHandlingEnabled by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(
            cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter.isThbWikiLinkHandlingEnabled(context)
        )
    }

    androidx.compose.runtime.DisposableEffect(lifecycleOwner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                linkHandlingEnabled = cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter
                    .isThbWikiLinkHandlingEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isEnabled = linkHandlingEnabled == true
    val hostLabel = cc.thbwiki.reader.data.network.ThbWikiSiteConfig.PRIMARY_HOST
    val subtitle = when (linkHandlingEnabled) {
        true -> "已接管 $hostLabel，浏览器内可点「分享」直达"
        false -> "勾选 $hostLabel 即可自动打开，浏览器内也可「分享」直达"
        null -> "点击外部链接或浏览器「分享」均可直达词条"
    }
    val badgeText = when (linkHandlingEnabled) {
        true -> "已开启"
        false -> "去设置"
        null -> "设置"
    }

    Surface(
        onClick = { cc.thbwiki.reader.ui.navigation.ThbWikiLinkRouter.openAppLinkSettings(context) },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = null,
                tint = if (isEnabled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                androidx.compose.material3.Text(
                    text = "接管网页链接",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                androidx.compose.material3.Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = CircleShape,
                color = if (isEnabled) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                }
            ) {
                androidx.compose.material3.Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (isEnabled) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/**
 * Concise toggle row for PostHog lightweight anonymous event analytics.
 */
@Composable
fun AnalyticsToggleRow(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = { onToggle(!enabled) },
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Insights,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(22.dp)
            )
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                androidx.compose.material3.Text(
                    text = "体验分析",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                androidx.compose.material3.Text(
                    text = "PostHog 轻量匿名统计",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            androidx.compose.material3.Switch(
                checked = enabled,
                onCheckedChange = onToggle
            )
        }
    }
}

/**
 * Minimalist, elevated MD3E feedback box in Settings powered by PostHog.
 * Copy is kept deliberately restrained and direct.
 */
@Composable
fun DeveloperFeedbackCard(
    modifier: Modifier = Modifier
) {
    val categories = androidx.compose.runtime.remember { listOf("建议", "问题", "其他") }
    var selectedCategory by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(categories.first()) }
    var message by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var sent by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(sent) {
        if (sent) {
            kotlinx.coroutines.delay(2400L)
            sent = false
        }
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RateReview,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    androidx.compose.material3.Text(
                        text = "反馈",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { cat ->
                        val active = selectedCategory == cat
                        Surface(
                            onClick = { selectedCategory = cat },
                            shape = CircleShape,
                            color = if (active) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
                            }
                        ) {
                            androidx.compose.material3.Text(
                                text = cat,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (active) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = message,
                onValueChange = {
                    message = it.take(500)
                    if (sent) sent = false
                },
                placeholder = {
                    androidx.compose.material3.Text(
                        text = "写给开发者…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                    focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                ),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                val canSend = message.isNotBlank()
                Button(
                    onClick = {
                        if (cc.thbwiki.reader.analytics.AnalyticsBridge.sendFeedback(message, selectedCategory)) {
                            message = ""
                            sent = true
                        }
                    },
                    enabled = canSend || sent,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (sent) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        contentColor = if (sent) {
                            MaterialTheme.colorScheme.onTertiary
                        } else {
                            MaterialTheme.colorScheme.onPrimary
                        }
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 16.dp,
                        vertical = 8.dp
                    )
                ) {
                    Icon(
                        imageVector = if (sent) Icons.Rounded.Check else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    androidx.compose.material3.Text(
                        text = if (sent) "已发送" else "发送",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

/**
 * Refined cultural-app author signature card inside Settings sheet.
 */
@Composable
fun DeveloperAboutCard(
    onOpenAuthorProfile: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "已复制$label：$value", Toast.LENGTH_SHORT).show()
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier.fillMaxWidth()
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .then(
                        if (onOpenAuthorProfile != null) {
                            Modifier.clickable(onClick = onOpenAuthorProfile)
                        } else {
                            Modifier
                        }
                    )
                    .padding(vertical = 2.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.author_avatar),
                    contentDescription = "Ariesagittarius",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                            CircleShape
                        )
                )
                androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                    androidx.compose.material3.Text(
                        text = "Ariesagittarius",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    androidx.compose.material3.Text(
                        text = "关于作者",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (onOpenAuthorProfile != null) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Surface(
                onClick = {
                    copyText("邮箱", "ariesagittarius233@gmail.com")
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:ariesagittarius233@gmail.com"))
                        )
                    }
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Email,
                        contentDescription = "邮箱",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    androidx.compose.material3.Text(
                        text = "ariesagittarius233@gmail.com",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Pure circular color swatch picker (no text labels / names).
 */
@Composable
fun ThemeColorSwatchRow(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ThemeSwatchColors.forEachIndexed { idx, color ->
            val selected = selectedIndex == idx
            Surface(
                shape = CircleShape,
                color = color,
                border = if (selected) BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface) else null,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(idx) }
            ) {
                if (selected) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
        if (supportsDynamic) {
            val selected = selectedIndex == 6
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.sweepGradient(
                            listOf(
                                Color(0xFFEA4335),
                                Color(0xFFFBBC05),
                                Color(0xFF34A853),
                                Color(0xFF4285F4),
                                Color(0xFFEA4335)
                            )
                        )
                    )
                    .clickable { onSelect(6) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(if (selected) 26.dp else 28.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
