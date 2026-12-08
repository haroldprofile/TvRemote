package com.harold.tvremote

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A raised key: a dark base underneath and a lighter face on top.
 * Pressing it pushes the face down into the base and gives a small vibration.
 */
@Composable
fun Key3D(
    label: String,
    modifier: Modifier = Modifier,
    base: Color = Color.Unspecified,
    faceHeight: Dp = 54.dp,
    shape: Shape = RoundedCornerShape(16.dp),
    fontSize: TextUnit = 16.sp,
    onClick: () -> Unit
) {
    val resolvedBase = if (base == Color.Unspecified) KeyBase else base
    val isDark = LocalTvPalette.current.isDark
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth = 6.dp
    val travel by animateDpAsState(if (pressed) depth else 0.dp, label = "keyTravel")
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current

    val faceTop = lerp(resolvedBase, Color.White, if (isDark) 0.22f else 0.35f)
    val sideColor = lerp(resolvedBase, Color.Black, if (isDark) 0.50f else 0.28f)
    val labelColor = if (resolvedBase.luminance() > 0.45f) Color(0xFF172033) else Color.White
    val borderColor = if (resolvedBase.luminance() > 0.45f) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.16f)

    Box(modifier = modifier.height(faceHeight + depth)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(faceHeight)
                .offset(y = depth)
                .background(sideColor, shape)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(faceHeight)
                .offset(y = travel)
                .background(Brush.verticalGradient(listOf(faceTop, resolvedBase)), shape)
                .border(1.dp, borderColor, shape)
                .clickable(interactionSource = interaction, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    Haptics.vibrateTap(context)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = labelColor,
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

/**
 * Elevated 3D panel surface with a subtle top-rim highlight, vertical surface gradient,
 * and crisp bottom depth rim for cohesive modern 3D card styling.
 */
@Composable
fun Card3D(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    elevated: Boolean = false,
    accentBorder: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(10.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val isDark = LocalTvPalette.current.isDark
    val topColor = if (elevated) {
        lerp(PanelElevated, Color.White, if (isDark) 0.06f else 0.35f)
    } else {
        lerp(Panel, Color.White, if (isDark) 0.04f else 0.20f)
    }
    val bottomColor = if (elevated) Panel else lerp(Panel, DepthShadow, if (isDark) 0.22f else 0.08f)
    val rimBrush = Brush.verticalGradient(
        listOf(
            accentBorder ?: RimHighlight,
            accentBorder?.copy(alpha = 0.45f) ?: BorderSubtle
        )
    )
    val ledgeColor = lerp(bottomColor, Color.Black, if (isDark) 0.42f else 0.16f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(ledgeColor, shape)
            .padding(bottom = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(topColor, bottomColor)), shape)
                .border(1.dp, rimBrush, shape)
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

/**
 * Compact tactile 3D status/count badge pill.
 */
@Composable
fun Badge3D(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color = Accent,
    textColor: Color? = null
) {
    val isDark = LocalTvPalette.current.isDark
    val pillShape = RoundedCornerShape(50)
    val bgTop = lerp(tone.copy(alpha = if (isDark) 0.26f else 0.16f), Color.White, 0.06f)
    val bgBottom = tone.copy(alpha = if (isDark) 0.16f else 0.10f)
    val resolvedTextColor = textColor ?: if (isDark) lerp(tone, Color.White, 0.45f) else lerp(tone, Color.Black, 0.20f)

    Box(
        modifier = modifier
            .background(Brush.verticalGradient(listOf(bgTop, bgBottom)), pillShape)
            .border(1.dp, tone.copy(alpha = 0.45f), pillShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = resolvedTextColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
