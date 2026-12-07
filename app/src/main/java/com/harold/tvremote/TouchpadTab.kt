package com.harold.tvremote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun TouchpadTab(vm: RemoteViewModel) {
    var cursorMode by remember { mutableStateOf(true) }
    val padShape = RoundedCornerShape(28.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D(
                "Cursor",
                Modifier.weight(1f),
                base = if (cursorMode) Accent else KeyBase,
                faceHeight = 44.dp,
                fontSize = 14.sp
            ) { cursorMode = true }
            Key3D(
                "Swipe keys",
                Modifier.weight(1f),
                base = if (cursorMode) KeyBase else Accent,
                faceHeight = 44.dp,
                fontSize = 14.sp
            ) { cursorMode = false }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(PanelElevated, Panel)), padShape)
                .border(1.dp, BorderSubtle, padShape)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { vm.key(RemoteKey.OK) },
                        onLongPress = { vm.key(RemoteKey.BACK) }
                    )
                }
                .pointerInput(cursorMode) {
                    val step = 28.dp.toPx()
                    var accX = 0f
                    var accY = 0f
                    detectDragGestures(
                        onDragStart = {
                            accX = 0f
                            accY = 0f
                        },
                        onDrag = { change, drag ->
                            change.consume()
                            if (cursorMode) {
                                vm.moveCursor(
                                    (drag.x * 1.5f).roundToInt(),
                                    (drag.y * 1.5f).roundToInt()
                                )
                            } else {
                                accX += drag.x
                                accY += drag.y
                                while (accX > step) { vm.key(RemoteKey.RIGHT); accX -= step }
                                while (accX < -step) { vm.key(RemoteKey.LEFT); accX += step }
                                while (accY > step) { vm.key(RemoteKey.DOWN); accY -= step }
                                while (accY < -step) { vm.key(RemoteKey.UP); accY += step }
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (cursorMode) {
                    "Slide to move the cursor\nTap for OK, hold for Back"
                } else {
                    "Swipe to move the highlight\nTap for OK, hold for Back"
                },
                color = TextDim,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Key3D("Vol −", Modifier.weight(1f), faceHeight = 46.dp, fontSize = 14.sp) {
                vm.key(RemoteKey.VOL_DOWN)
            }
            Key3D("Mute", Modifier.weight(1f), faceHeight = 46.dp, fontSize = 14.sp) {
                vm.key(RemoteKey.MUTE)
            }
            Key3D("Vol +", Modifier.weight(1f), faceHeight = 46.dp, fontSize = 14.sp) {
                vm.key(RemoteKey.VOL_UP)
            }
        }
    }
}
