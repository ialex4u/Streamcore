package com.streamcore.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val OledBackground = Color(0xFF101117)
val GlassSurface = Color(0xFF1D1E25)
val GlassSurfaceElevated = Color(0xFF262835)
val PrimaryAccent = Color(0xFFE9CC88)
val PrimaryAccentDark = Color(0xFFF1C573)
val CyanHighlight = Color(0xFF35EFFF)
val CyanBadge = Color(0xFF21CAFF)
val GoldRating = Color(0xFFFFD77A)
val TextPrimary = Color(0xFFF4F5FA)
val TextSecondary = Color(0xFF9EA3B5)
val OutlineColor = Color(0xFF2C2C40)
val SuccessGreen = Color(0xFF35D07F)
val WarningAmber = Color(0xFFFFB74D)
val ErrorRed = Color(0xFFFF5C7A)

private val OledColorScheme = darkColorScheme(
    primary = PrimaryAccent,
    onPrimary = Color(0xFF101117),
    primaryContainer = Color(0xFF3A3320),
    onPrimaryContainer = Color(0xFFE4E2FF),
    secondary = CyanHighlight,
    onSecondary = Color(0xFF00252B),
    secondaryContainer = Color(0xFF00363F),
    onSecondaryContainer = Color(0xFFB8F4FF),
    tertiary = Color(0xFFB39DFF),
    onTertiary = Color(0xFF1E0B4B),
    background = OledBackground,
    onBackground = TextPrimary,
    surface = GlassSurface,
    onSurface = TextPrimary,
    surfaceVariant = GlassSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = OutlineColor,
    outlineVariant = OutlineColor.copy(alpha = 0.6f),
    error = ErrorRed,
    onError = Color.White,
    scrim = Color.Black,
)

private val StreamCoreTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

private val StreamCoreShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

fun parseHexColor(hex: String, fallback: Color = Color.White): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

@Composable
fun StreamCoreTheme(content: @Composable () -> Unit) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
    }

    MaterialTheme(
        colorScheme = OledColorScheme,
        typography = StreamCoreTypography,
        shapes = StreamCoreShapes,
        content = content,
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
