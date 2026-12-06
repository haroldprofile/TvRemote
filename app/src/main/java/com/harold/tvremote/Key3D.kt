package com.harold.tvremote

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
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
    base: Color = KeyBase,
    faceHeight: Dp = 54.dp,
    shape: Shape = RoundedCornerShape(16.dp),
    fontSize: TextUnit = 16.sp,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val depth = 6.dp
    val travel by animateDpAsState(if (pressed) depth else 0.dp, label = "keyTravel")
    val haptic = LocalHapticFeedback.current

    val faceTop = lerp(base, Color.White, 0.22f)
    val sideColor = lerp(base, Color.Black, 0.5f)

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
                .background(Brush.verticalGradient(listOf(faceTop, base)), shape)
                .border(1.dp, Color.White.copy(alpha = 0.14f), shape)
                .clickable(interactionSource = interaction, indication = null) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = Color.White,
                fontSize = fontSize,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
