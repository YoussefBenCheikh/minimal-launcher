package dev.minimal.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * The launcher's colours. Every screen reads them through [LocalTheme], usually via the
 * [Ink], [Dim], [Tile], [Accent] and [Paper] shortcuts below.
 */
data class LauncherTheme(
    /** Saved by id, so ids must not change. */
    val id: String,
    val name: String,
    /** Main text and the clock. */
    val ink: Color,
    /** Secondary text. */
    val dim: Color,
    /** Widget and search-bar tiles, see-through over the wallpaper. */
    val tile: Color,
    /** Highlights: selection borders, toggles, the tinted icon glyphs. */
    val accent: Color,
    /** Full-screen sheets (settings, pickers) and the app drawer. */
    val paper: Color,
    /** Tint laid over the whole wallpaper on the home screen. */
    val scrim: Color,
    /** Light themes need dark status-bar icons. */
    val light: Boolean = false,
) {
    /** Rows and previews on [paper]: the tile colour, unless it would vanish into a light sheet. */
    val card: Color get() = if (light) ink.copy(alpha = 0.07f) else tile
}

object Themes {
    val MIDNIGHT = LauncherTheme(
        "midnight", "Midnight",
        ink = Color.White, dim = Color(0xFFAAAAAA), tile = Color(0xB3141414),
        accent = Color.White, paper = Color.Black, scrim = Color(0x26000000),
    )

    val all = listOf(
        MIDNIGHT,
        LauncherTheme(
            "amoled", "AMOLED",
            ink = Color.White, dim = Color(0xFF8C8C8C), tile = Color(0xF2000000),
            accent = Color(0xFFE0E0E0), paper = Color.Black, scrim = Color(0x66000000),
        ),
        LauncherTheme(
            "nord", "Nord",
            ink = Color(0xFFECEFF4), dim = Color(0xFF9AA5B8), tile = Color(0xBF2E3440),
            accent = Color(0xFF88C0D0), paper = Color(0xFF242933), scrim = Color(0x262E3440),
        ),
        LauncherTheme(
            "forest", "Forest",
            ink = Color(0xFFE8F0EA), dim = Color(0xFF9DB3A5), tile = Color(0xBF17251D),
            accent = Color(0xFF7FD1A0), paper = Color(0xFF101A14), scrim = Color(0x2617251D),
        ),
        LauncherTheme(
            "ocean", "Ocean",
            ink = Color(0xFFE6F1FA), dim = Color(0xFF93AFC6), tile = Color(0xBF0E2235),
            accent = Color(0xFF5CB8FF), paper = Color(0xFF0A1826), scrim = Color(0x260E2235),
        ),
        LauncherTheme(
            "rose", "Rose",
            ink = Color(0xFFFBEFF2), dim = Color(0xFFC9A5AF), tile = Color(0xBF2A1A20),
            accent = Color(0xFFF2A0B5), paper = Color(0xFF1E1216), scrim = Color(0x262A1A20),
        ),
        LauncherTheme(
            "ember", "Ember",
            ink = Color(0xFFFFF1E6), dim = Color(0xFFC4A58F), tile = Color(0xBF2B1A10),
            accent = Color(0xFFFF9F5A), paper = Color(0xFF1C110A), scrim = Color(0x262B1A10),
        ),
        LauncherTheme(
            "sand", "Sand (light)",
            ink = Color(0xFF2B2620), dim = Color(0xFF7A6F62), tile = Color(0xD9F3ECE0),
            accent = Color(0xFFB8682C), paper = Color(0xFFF3ECE0), scrim = Color(0x1AF3ECE0),
            light = true,
        ),
    )

    fun of(id: String?) = all.firstOrNull { it.id == id } ?: MIDNIGHT
}

val LocalTheme = staticCompositionLocalOf { Themes.MIDNIGHT }

val Ink: Color @Composable @ReadOnlyComposable get() = LocalTheme.current.ink
val Dim: Color @Composable @ReadOnlyComposable get() = LocalTheme.current.dim
val Tile: Color @Composable @ReadOnlyComposable get() = LocalTheme.current.tile
val Accent: Color @Composable @ReadOnlyComposable get() = LocalTheme.current.accent
val Card: Color @Composable @ReadOnlyComposable get() = LocalTheme.current.card
val Paper: Color @Composable @ReadOnlyComposable get() = LocalTheme.current.paper
