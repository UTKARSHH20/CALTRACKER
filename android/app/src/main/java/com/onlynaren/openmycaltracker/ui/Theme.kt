package com.onlynaren.openmycaltracker.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun Modifier.minTouchTarget(): Modifier =
    this.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)

fun performActionHaptic(view: View, isDestructive: Boolean = false) {
    val constant = when {
        isDestructive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
            HapticFeedbackConstants.REJECT
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
            HapticFeedbackConstants.CONFIRM
        else -> HapticFeedbackConstants.VIRTUAL_KEY
    }
    view.performHapticFeedback(constant)
}

/**
 * Design tokens mirrored from the web build (src/index.css).
 *
 * The web app owns the canonical values; this object repeats them so a colour,
 * corner radius or type size means the same thing on both platforms. When a
 * token changes on the web, change it here in the same commit.
 *
 *   web                     android
 *   --bg                    background
 *   --surface               surface
 *   --surface-raised        surfaceVariant
 *   --surface-sunken        surfaceSunken
 *   --text-secondary        onSurfaceVariant
 *   --text-muted            CalExtras.textMuted
 *   --border                CalExtras.border
 *   --accent-soft           CalExtras.accentSoft
 *   --radius-card 20px      shapes.large (20.dp)
 *   --radius-control 12px   shapes.small (12.dp)
 *   --radius-sheet 24px     shapes.extraLarge (24.dp)
 *   --macro-protein/fat/carbs  macroProtein / macroFat / macroCarbs
 */
object CalTokens {
    // Macro series colours. Deliberately not the accent: fat used to sit a shade
    // away from amber, so the two bars read as one series.
    val macroProtein = Color(0xFFD08B8B)
    val macroFat = Color(0xFFC9A86B)
    val macroCarbs = Color(0xFF87AB85)
    val macroFiber = Color(0xFF9B958B)

    val surfaceSunken = Color(0xFF0E0E0C)
    val warning = Color(0xFFCF8552)
    val danger = Color(0xFFD2685E)
    val positive = Color(0xFF6AA87D)

    // Spacing rhythm (4dp grid).
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space5 = 20.dp
    val space6 = 24.dp

    // Shape.
    val radiusControl = 12.dp
    val radiusCard = 20.dp
    val radiusSheet = 24.dp

    // The floating add button and the room the content leaves for it. Scaffold keeps the button
    // 16dp above the navigation bar, so a 48dp button ends 64dp up. The screens' own list padding
    // (32dp) plus [fabClearance] puts the last card 76dp up: 12dp of air above the button instead
    // of a band sized for the button with padding on both sides.
    val fabSize = 48.dp
    val fabRadius = 16.dp
    val fabClearance = 44.dp

    // Motion, in milliseconds.
    const val durFast = 120
    const val durStandard = 180
    const val durSlow = 260
}

/**
 * Colours the Material scheme has no slot for. Screens read them through [Cal]
 * instead of hard-coding hex values, so light and dark stay in step.
 */
@Immutable
data class CalExtras(
    val isDark: Boolean,
    val sunken: Color,
    val border: Color,
    val borderStrong: Color,
    val accentSoft: Color,
    val accentLine: Color,
    val highlight: Color,
    val textMuted: Color,
    val positive: Color,
    val scrim: Color,
    val accentInk: Color
)

private val DarkExtras = CalExtras(
    isDark = true,
    sunken = Color(0xFF0E0E0C),
    border = Color(0x17ECEAE4),
    borderStrong = Color(0x2EECEAE4),
    accentSoft = Color(0x24D98B3A),
    accentLine = Color(0x73D98B3A),
    highlight = Color(0x0EFFFFFF),
    textMuted = Color(0xFF948F86),
    positive = Color(0xFF6AA87D),
    scrim = Color(0xB8080807),
    accentInk = Color(0xFF17140F)
)

private val LightExtras = CalExtras(
    isDark = false,
    sunken = Color(0xFFECEAE2),
    border = Color(0x1A181816),
    borderStrong = Color(0x33181816),
    accentSoft = Color(0x29B86C1F),
    accentLine = Color(0x6BB86C1F),
    highlight = Color(0xE6FFFFFF),
    textMuted = Color(0xFF6B6860),
    positive = Color(0xFF3D7A51),
    scrim = Color(0x61181816),
    accentInk = Color(0xFFFFFFFF)
)

val LocalCalExtras = staticCompositionLocalOf { DarkExtras }

/** Short read for the tokens a screen needs: `Cal.extras.sunken`, `Cal.accent`. */
object Cal {
    val extras: CalExtras
        @Composable get() = LocalCalExtras.current

    val accent: Color
        @Composable get() = MaterialTheme.colorScheme.primary

    val text: Color
        @Composable get() = MaterialTheme.colorScheme.onSurface

    val secondaryText: Color
        @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
}

/**
 * Type scale, the same steps as `.t-display` … `.eyebrow` on the web. Numbers use
 * tabular figures so a value does not jitter while it changes.
 */
object CalType {
    private const val TNUM = "tnum"

    val display = TextStyle(
        fontSize = 34.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-1).sp,
        fontFeatureSettings = TNUM
    )
    val title = TextStyle(
        fontSize = 22.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp
    )
    val headline = TextStyle(
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    )
    val body = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = TNUM
    )
    val sub = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
        fontFeatureSettings = TNUM
    )
    val caption = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        fontFeatureSettings = TNUM
    )
    val eyebrow = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp
    )
    val stat = TextStyle(
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = TNUM
    )
}

private val CalShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(CalTokens.radiusControl),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(CalTokens.radiusCard),
    extraLarge = RoundedCornerShape(CalTokens.radiusSheet)
)

private val CalTypography = Typography(
    displayMedium = CalType.display,
    displayLarge = CalType.display.copy(fontSize = 40.sp, lineHeight = 42.sp),
    headlineSmall = CalType.title,
    titleLarge = CalType.title,
    titleMedium = CalType.headline,
    titleSmall = CalType.headline.copy(fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = CalType.body,
    bodyMedium = CalType.sub,
    bodySmall = CalType.sub,
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = CalType.caption,
    labelSmall = CalType.eyebrow
)

@Composable
fun OpenMyCalTrackerTheme(
    themeMode: String,
    accentColor: String,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    val accent = when (accentColor) {
        "sage" -> if (isDark) Color(0xFF4E9F76) else Color(0xFF367B58)
        "copper" -> if (isDark) Color(0xFFC86D4B) else Color(0xFFA85233)
        "slate" -> if (isDark) Color(0xFF6894C8) else Color(0xFF3C699E)
        else -> if (isDark) Color(0xFFD98B3A) else Color(0xFFB86C1F)
    }
    val accentInk = if (isDark) Color(0xFF17140F) else Color.White

    val scheme = if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = accentInk,
            background = Color(0xFF121210),
            onBackground = Color(0xFFF3F1EA),
            surface = Color(0xFF1B1B18),
            onSurface = Color(0xFFF3F1EA),
            surfaceVariant = Color(0xFF242420),
            onSurfaceVariant = Color(0xFFB7B2A9),
            outline = Color(0x2EECEAE4),
            outlineVariant = Color(0x18ECEAE4),
            error = CalTokens.danger
        )
    } else {
        lightColorScheme(
            primary = accent,
            onPrimary = accentInk,
            background = Color(0xFFF7F6F2),
            onBackground = Color(0xFF1A1A17),
            surface = Color.White,
            onSurface = Color(0xFF1A1A17),
            surfaceVariant = Color(0xFFEFECE4),
            onSurfaceVariant = Color(0xFF54524C),
            outline = Color(0x33181816),
            outlineVariant = Color(0x1A181816),
            error = CalTokens.danger
        )
    }

    val base = if (isDark) DarkExtras else LightExtras
    val extras = base.copy(
        accentSoft = accent.copy(alpha = if (isDark) 0.14f else 0.16f),
        accentLine = accent.copy(alpha = 0.45f),
        accentInk = accentInk
    )

    androidx.compose.runtime.CompositionLocalProvider(LocalCalExtras provides extras) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = CalShapes,
            typography = CalTypography,
            content = content
        )
    }
}
