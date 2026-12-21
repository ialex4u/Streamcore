package com.streamcore.app.ui.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/**
 * User-selectable accent themes. Each accent is a restrained, editorial color
 * paired with the same obsidian surface system. No neon gradients.
 */
enum class AccentTheme(
    val id: String,
    val label: String,
    val color: Color,
    val onColor: Color = TextOnAccent
) {
    CINEMATIC_GOLD("gold", "Cinematic Gold", Color(0xFFD9B36C)),
    OBSIDIAN_CRIMSON("crimson", "Obsidian Crimson", Color(0xFFD95863)),
    NEON_EMERALD("emerald", "Neon Emerald", Color(0xFF3DBE8B)),
    COBALT_BLUE("cobalt", "Cobalt Blue", Color(0xFF5A86F7));

    companion object {
        fun fromId(id: String?): AccentTheme = entries.firstOrNull { it.id == id } ?: CINEMATIC_GOLD
    }
}

val LocalStreamAccent = staticCompositionLocalOf { AccentTheme.CINEMATIC_GOLD }

/**
 * Lightweight persistent holder for the StreamCore accent theme.
 * Screens read [LocalStreamAccent] so a change recolors the whole app at once.
 */
object StreamUiPrefs {
    private const val PREFS = "streamcore_ui_prefs"
    private const val KEY_ACCENT = "accent_theme"

    var accent by mutableStateOf<AccentTheme?>(null)
        private set

    fun load(context: Context): AccentTheme {
        val ctx = context.applicationContext
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ACCENT, AccentTheme.CINEMATIC_GOLD.id)
        val theme = AccentTheme.fromId(saved)
        accent = theme
        return theme
    }

    fun setAccent(context: Context, theme: AccentTheme) {
        accent = theme
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_ACCENT, theme.id).apply()
    }
}

private fun streamColorScheme(accent: AccentTheme) = darkColorScheme(
    primary = accent.color,
    onPrimary = accent.onColor,
    primaryContainer = ObsidianInteractive,
    onPrimaryContainer = accent.color,
    secondary = ObsidianInteractive,
    onSecondary = TextPrimary,
    tertiary = TextSecondary,
    onTertiary = ObsidianBase,
    background = ObsidianBase,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianInteractive,
    onSurfaceVariant = TextSecondary,
    surfaceContainer = ObsidianSurface,
    surfaceContainerHigh = ObsidianInteractive,
    surfaceContainerHighest = ObsidianInteractive,
    outline = HairlineStrong,
    outlineVariant = Hairline,
    error = Color(0xFFE57373),
    onError = Color(0xFF1A0909)
)

@Composable
fun StreamCoreTheme(
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val accent = StreamUiPrefs.accent ?: StreamUiPrefs.load(context)
    val colorScheme = streamColorScheme(accent)

    CompositionLocalProvider(LocalStreamAccent provides accent) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    // StreamCore always uses the dark obsidian identity.
    StreamCoreTheme(content = content)
}

// Kept for compatibility with code that references the old schemes.
@Suppress("unused")
private val DarkColorScheme = darkColorScheme(
    primary = CinematicGold,
    onPrimary = TextOnAccent,
    secondary = ObsidianSurface,
    onSecondary = TextPrimary,
    background = ObsidianBase,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    tertiary = TextSecondary,
    surfaceVariant = ObsidianInteractive,
    onSurfaceVariant = TextSecondary
)

@Suppress("unused")
private val LightColorScheme = lightColorScheme(
    primary = CinematicGold,
    onPrimary = TextOnAccent,
    secondary = ObsidianSurface,
    onSecondary = TextPrimary,
    background = ObsidianBase,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    tertiary = TextSecondary,
    surfaceVariant = ObsidianInteractive,
    onSurfaceVariant = TextSecondary
)
