package com.harold.tvremote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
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
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun TouchpadTab(vm: RemoteViewModel) {
    var cursorMode by remember { mutableStateOf(true) }
    val isBluetooth = vm.connectionMode == ConnectionMode.BLUETOOTH
    val padShape = RoundedCornerShape(28.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D(
                if (isBluetooth) "PC Mouse / Pad" else "Cursor",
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

        if (isBluetooth) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, RoundedCornerShape(20.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(20.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("DPI sensitivity", color = TextMain, fontSize = 14.sp)
                    Slider(
                        value = vm.dpi,
                        onValueChange = { vm.dpi = it },
                        valueRange = 0.5f..3.0f,
                        onValueChangeFinished = { },
                        modifier = Modifier.weight(1f)
                    )
                    Text("${(vm.dpi * 100).roundToInt()}%", color = TextDim, fontSize = 13.sp, modifier = Modifier.width(32.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Drag lock (hold left button while moving)", color = TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Switch(checked = vm.dragLock, onCheckedChange = { vm.toggleDragLock() })
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .height(420.dp)
                .background(Brush.verticalGradient(listOf(PanelElevated, Panel)), padShape)
                .border(1.dp, BorderSubtle, padShape)
                .pointerInput(cursorMode, isBluetooth) {
                    val keyStep = 28.dp.toPx()
                    val scrollStep = 18.dp.toPx()
                    val touchSlop = 6.dp.toPx()
                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downTime = System.currentTimeMillis()
                        val startPos = firstDown.position
                        var moved = false
                        var accX = 0f
                        var accY = 0f
                        var scrollAcc = 0f
                        var maxPointers = 1
                        var dragStarted = false

                        if (cursorMode && isBluetooth && vm.dragLock) {
                            vm.mouseDown(HidKeyMap.MOUSE_LEFT)
                            dragStarted = true
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size > maxPointers) maxPointers = pressed.size

                            if (pressed.size >= 2 && cursorMode && isBluetooth) {
                                moved = true
                                val avgDy = pressed.map { it.position.y - it.previousPosition.y }.average().toFloat()
                                pressed.forEach { it.consume() }
                                scrollAcc += avgDy
                                while (scrollAcc > scrollStep) {
                                    vm.mouseScroll(1)
                                    scrollAcc -= scrollStep
                                }
                                while (scrollAcc < -scrollStep) {
                                    vm.mouseScroll(-1)
                                    scrollAcc += scrollStep
                                }
                            } else {
                                val primary = pressed.first()
                                val dx = primary.position.x - primary.previousPosition.x
                                val dy = primary.position.y - primary.previousPosition.y
                                if (!moved &&
                                    (abs(primary.position.x - startPos.x) > touchSlop ||
                                        abs(primary.position.y - startPos.y) > touchSlop)
                                ) {
                                    moved = true
                                }
                                if (moved && (dx != 0f || dy != 0f)) {
                                    primary.consume()
                                    if (cursorMode) {
                                        val ix = (dx * 1.5f).roundToInt()
                                        val iy = (dy * 1.5f).roundToInt()
                                        if (ix != 0 || iy != 0) {
                                            if (vm.dragLock) {
                                                vm.mouseDrag(HidKeyMap.MOUSE_LEFT, ix, iy)
                                            } else {
                                                vm.moveCursor(ix, iy)
                                            }
                                        }
                                    } else {
                                        accX += dx
                                        accY += dy
                                        while (accX > keyStep) { vm.key(RemoteKey.RIGHT); accX -= keyStep }
                                        while (accX < -keyStep) { vm.key(RemoteKey.LEFT); accX += keyStep }
                                        while (accY > keyStep) { vm.key(RemoteKey.DOWN); accY -= keyStep }
                                        while (accY < -keyStep) { vm.key(RemoteKey.UP); accY += keyStep }
                                    }
                                }
                            }
                        }

                        if (dragStarted) {
                            vm.mouseUp()
                        } else if (!moved && maxPointers == 1) {
                            val elapsed = System.currentTimeMillis() - downTime
                            if (cursorMode && isBluetooth) {
                                if (elapsed >= 450L) {
                                    vm.mouseClick(HidKeyMap.MOUSE_RIGHT)
                                } else {
                                    vm.mouseClick(HidKeyMap.MOUSE_LEFT)
                                }
                            } else {
                                vm.key(if (elapsed >= 450L) RemoteKey.BACK else RemoteKey.OK)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when {
                    cursorMode && isBluetooth ->
                        "1 finger: move cursor · 2 fingers: scroll\nTap: Left click · Hold: Right click"
                    cursorMode ->
                        "Slide to move the cursor\nTap for OK, hold for Back"
                    else ->
                        "Swipe to move the highlight\nTap for OK, hold for Back"
                },
                color = TextDim,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        }

        if (cursorMode && isBluetooth) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key3D("Left click", Modifier.weight(1.2f), faceHeight = 44.dp, fontSize = 13.sp) {
                    vm.mouseClick(HidKeyMap.MOUSE_LEFT)
                }
                Key3D("Middle", Modifier.weight(0.8f), faceHeight = 44.dp, fontSize = 13.sp) {
                    vm.mouseClick(HidKeyMap.MOUSE_MIDDLE)
                }
                Key3D("Right click", Modifier.weight(1.2f), faceHeight = 44.dp, fontSize = 13.sp) {
                    vm.mouseClick(HidKeyMap.MOUSE_RIGHT)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Key3D("Scroll ▲", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 13.sp) {
                    vm.mouseScroll(2)
                }
                Key3D("Scroll ▼", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 13.sp) {
                    vm.mouseScroll(-2)
                }
            }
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
