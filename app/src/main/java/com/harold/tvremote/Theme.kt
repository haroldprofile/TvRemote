package com.harold.tvremote

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Slate body, lighter slate keys, one teal accent and a coral power key.
val BgTop = Color(0xFF262D40)
val BgBottom = Color(0xFF171C2A)
val Panel = Color(0xFF2E3650)
val KeyBase = Color(0xFF414D6E)
val Accent = Color(0xFF22A99A)
val Danger = Color(0xFFD9515D)
val Good = Color(0xFF4CD58A)
val Warn = Color(0xFFF2B04C)
val TextMain = Color(0xFFF1F3F8)
val TextDim = Color(0xFFA6AEC6)

@Composable
fun TvTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            background = BgBottom,
            onBackground = TextMain,
            surface = Panel,
            onSurface = TextMain,
            surfaceVariant = Panel,
            onSurfaceVariant = TextDim,
            outline = TextDim
        ),
        content = content
    )
}
