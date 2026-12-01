package id.parentguard.admin.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import id.parentguard.admin.R
import id.parentguard.admin.data.local.ThemeMode

@Immutable
data class PgPalette(
    val isDark: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val sheet: Color,
    val line: Color,
    val inputBorder: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val onAccentSoft: Color,
    val selected: Color,
    val onSelected: Color,
    val warnBg: Color,
    val warnText: Color,
    val dangerBg: Color,
    val dangerText: Color,
    val neutralBg: Color,
    val neutralText: Color,
    val keyBg: Color,
    val heroTile: Color,
    val brandAdminText: Color,
    val scrim: Color,
)

val DarkPgPalette = PgPalette(
    isDark = true,
    bg = Color(0xFF0B1014),
    surface = Color(0xFF131A20),
    surfaceAlt = Color(0xFF131A20),
    sheet = Color(0xFF131A20),
    line = Color(0xFF222D36),
    inputBorder = Color(0xFF222D36),
    text = Color(0xFFEAF0F5),
    textMuted = Color(0xFF9AA7B4),
    accent = Color(0xFF3DD9A4),
    onAccent = Color(0xFF04231A),
    accentSoft = Color(0xFF0F2B23),
    onAccentSoft = Color(0xFF3DD9A4),
    selected = Color(0xFF0F2B23),
    onSelected = Color(0xFF3DD9A4),
    warnBg = Color(0xFF2E2410),
    warnText = Color(0xFFFEC84B),
    dangerBg = Color(0xFF2D1816),
    dangerText = Color(0xFFFF9A92),
    neutralBg = Color(0xFF1A232B),
    neutralText = Color(0xFF9AA7B4),
    keyBg = Color(0xFF1A232B),
    heroTile = Color(0x2404231A),
    brandAdminText = Color(0xFF3DD9A4),
    scrim = Color(0xB305080A),
)

val LightPgPalette = PgPalette(
    isDark = false,
    bg = Color(0xFFF5F6F8),
    surface = Color(0xFFFFFFFF),
    surfaceAlt = Color(0xFFFFFFFF),
    sheet = Color(0xFFFFFFFF),
    line = Color(0xFFE3E7ED),
    inputBorder = Color(0xFFE3E7ED),
    text = Color(0xFF0E1620),
    textMuted = Color(0xFF566170),
    accent = Color(0xFF08795A),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFE2F3EC),
    onAccentSoft = Color(0xFF08795A),
    selected = Color(0xFFE2F3EC),
    onSelected = Color(0xFF08795A),
    warnBg = Color(0xFFFEF0C7),
    warnText = Color(0xFF93370D),
    dangerBg = Color(0xFFFDECEA),
    dangerText = Color(0xFFB42318),
    neutralBg = Color(0xFFEEF1F5),
    neutralText = Color(0xFF566170),
    keyBg = Color(0xFFEEF1F5),
    heroTile = Color(0x29FFFFFF),
    brandAdminText = Color(0xFF08795A),
    scrim = Color(0x990E1620),
)

object PgRadius {
    val card = 24.dp
    val button = 16.dp
    val input = 14.dp
    val iconBox = 14.dp
    val segmentedTrack = 18.dp
    val sheetTop = 28.dp
    val cardShape = RoundedCornerShape(card)
    val buttonShape = RoundedCornerShape(button)
    val inputShape = RoundedCornerShape(input)
    val iconBoxShape = RoundedCornerShape(iconBox)
    val segmentedTrackShape = RoundedCornerShape(segmentedTrack)
    val pillShape = RoundedCornerShape(50)
    val sheetShape = RoundedCornerShape(topStart = sheetTop, topEnd = sheetTop)
}

@OptIn(ExperimentalTextApi::class)
val NewsreaderFamily = FontFamily(
    Font(
        resId = R.font.newsreader_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(500),
        ),
    ),
)

@OptIn(ExperimentalTextApi::class)
val InterFamily = FontFamily(
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(400),
        ),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(500),
        ),
    ),
    Font(
        resId = R.font.inter_variable,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(600),
        ),
    ),
)

private val PgTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = NewsreaderFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 30.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = NewsreaderFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = NewsreaderFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 19.sp,
        lineHeight = 24.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InterFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.72.sp,
    ),
)

val LocalPgPalette = staticCompositionLocalOf { DarkPgPalette }

object PgTheme {
    val colors: PgPalette
        @Composable
        get() = LocalPgPalette.current
}

private fun PgPalette.toMaterialColorScheme() = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentSoft,
        onPrimaryContainer = onAccentSoft,
        secondary = text,
        onSecondary = bg,
        background = bg,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surfaceAlt,
        onSurfaceVariant = textMuted,
        outline = line,
        outlineVariant = inputBorder,
        error = dangerText,
        onError = onAccent,
        errorContainer = dangerBg,
        onErrorContainer = dangerText,
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentSoft,
        onPrimaryContainer = onAccentSoft,
        secondary = text,
        onSecondary = surface,
        background = bg,
        onBackground = text,
        surface = surface,
        onSurface = text,
        surfaceVariant = surfaceAlt,
        onSurfaceVariant = textMuted,
        outline = line,
        outlineVariant = inputBorder,
        error = dangerText,
        onError = surface,
        errorContainer = dangerBg,
        onErrorContainer = dangerText,
    )
}

@Composable
fun ParentGuardAdminTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = if (isDark) DarkPgPalette else LightPgPalette
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !isDark
                controller.isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    CompositionLocalProvider(LocalPgPalette provides palette) {
        MaterialTheme(
            colorScheme = palette.toMaterialColorScheme(),
            typography = PgTypography,
            content = content,
        )
    }
}
