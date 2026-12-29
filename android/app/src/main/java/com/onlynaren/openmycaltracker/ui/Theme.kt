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
 *   --macro-protein/fat/carbs  macroProtein / macroFat / macroCarbs
 *   --radius-card 20px      shapes.large (20.dp)
 *   --radius-control 12px   shapes.small (12.dp)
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

    // Spacing rhythm (4dp grid).
    val space1 = 4.dp
    val space2 = 8.dp
    val space3 = 12.dp
    val space4 = 16.dp
    val space5 = 20.dp
    val space6 = 24.dp

    // Motion, in milliseconds.
    const val durFast = 120
    const val durStandard = 180
    const val durSlow = 260
}

private val CalShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

private val CalTypography = Typography(
    displayMedium = TextStyle(
        fontSize = 34.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-1).sp
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp
    ),
    titleMedium = TextStyle(
        fontSize = 17.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp
    )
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

    val scheme = if (isDark) {
        darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF17140F),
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
            onPrimary = Color.White,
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

    MaterialTheme(
        colorScheme = scheme,
        shapes = CalShapes,
        typography = CalTypography,
        content = content
    )
}
