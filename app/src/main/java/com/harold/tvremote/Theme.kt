package com.harold.tvremote

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class TvPalette(
    val isDark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val panel: Color,
    val panelElevated: Color,
    val keyBase: Color,
    val accent: Color,
    val danger: Color,
    val good: Color,
    val warn: Color,
    val textMain: Color,
    val textDim: Color,
    val borderSubtle: Color
)

// Slate body, lighter slate keys, one teal accent and a coral power key.
val DarkTvPalette = TvPalette(
    isDark = true,
    bgTop = Color(0xFF262D40),
    bgBottom = Color(0xFF171C2A),
    panel = Color(0xFF2E3650),
    panelElevated = Color(0xFF36405E),
    keyBase = Color(0xFF414D6E),
    accent = Color(0xFF22A99A),
    danger = Color(0xFFD9515D),
    good = Color(0xFF4CD58A),
    warn = Color(0xFFF2B04C),
    textMain = Color(0xFFF1F3F8),
    textDim = Color(0xFFA6AEC6),
    borderSubtle = Color.White.copy(alpha = 0.10f)
)

val LightTvPalette = TvPalette(
    isDark = false,
    bgTop = Color(0xFFF0F4FA),
    bgBottom = Color(0xFFDFE6F2),
    panel = Color(0xFFFFFFFF),
    panelElevated = Color(0xFFE9EFF8),
    keyBase = Color(0xFFD2DBE9),
    accent = Color(0xFF1A9688),
    danger = Color(0xFFD14552),
    good = Color(0xFF23A460),
    warn = Color(0xFFC9851A),
    textMain = Color(0xFF172033),
    textDim = Color(0xFF56627C),
    borderSubtle = Color(0x14172033)
)

val LocalTvPalette = staticCompositionLocalOf { DarkTvPalette }

val BgTop: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.bgTop

val BgBottom: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.bgBottom

val Panel: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.panel

val PanelElevated: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.panelElevated

val KeyBase: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.keyBase

val Accent: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.accent

val Danger: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.danger

val Good: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.good

val Warn: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.warn

val TextMain: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.textMain

val TextDim: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.textDim

val BorderSubtle: Color
    @Composable @ReadOnlyComposable get() = LocalTvPalette.current.borderSubtle

val RimHighlight: Color
    @Composable @ReadOnlyComposable get() = if (LocalTvPalette.current.isDark) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.White.copy(alpha = 0.85f)
    }

val DepthShadow: Color
    @Composable @ReadOnlyComposable get() = if (LocalTvPalette.current.isDark) {
        Color(0xFF0E121D)
    } else {
        Color(0xFFBCC8DC)
    }

@Composable
fun TvTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkTvPalette else LightTvPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            background = palette.bgBottom,
            onBackground = palette.textMain,
            surface = palette.panel,
            onSurface = palette.textMain,
            surfaceVariant = palette.panelElevated,
            onSurfaceVariant = palette.textDim,
            outline = palette.textDim,
            error = palette.danger,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = Color.White,
            background = palette.bgBottom,
            onBackground = palette.textMain,
            surface = palette.panel,
            onSurface = palette.textMain,
            surfaceVariant = palette.panelElevated,
            onSurfaceVariant = palette.textDim,
            outline = palette.textDim,
            error = palette.danger,
            onError = Color.White
        )
    }

    CompositionLocalProvider(LocalTvPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
