package com.streamcore.app.ui.theme

import androidx.compose.ui.graphics.Color

// ─────────────────────────────────────────────────────────────────────────────
// StreamCore Obsidian surface system
// Deep OLED surfaces with hairline borders and editorial contrast.
// ─────────────────────────────────────────────────────────────────────────────
val ObsidianBase = Color(0xFF08090C)
val ObsidianDark = ObsidianBase
val ObsidianSurface = Color(0xFF11131A)
val ObsidianCard = ObsidianSurface
val ObsidianInteractive = Color(0xFF191C26)
val Hairline = Color(0x14FFFFFF) // White at 8% alpha
val HairlineStrong = Color(0x24FFFFFF)

// Legacy accent names are kept so existing engine screens pick up the new palette.
val CinematicGold = Color(0xFFD9B36C)
val CinematicRed = CinematicGold
val CrimsonRed = Color(0xFFB5484F)
val AccentAmber = CinematicGold

val TextPrimary = Color(0xFFF2F3F5)
val TextSecondary = Color(0xFF9AA0AD)
val TextTertiary = Color(0xFF6B7180)
val TextOnAccent = Color(0xFF101114)

val SuccessGreen = Color(0xFF3DBE8B)
val WarningAmber = Color(0xFFE0A84F)

// Legacy compatibility
val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)
val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)
