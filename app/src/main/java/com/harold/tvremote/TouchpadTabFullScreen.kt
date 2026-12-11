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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

/** Full-screen virtual mouse / trackpad for PC Remote (v1.7.0). */
@Composable
fun TouchpadTabFullScreen(vm: RemoteViewModel) {
    val isBluetooth = vm.connectionMode == ConnectionMode.BLUETOOTH
    val padShape = RoundedCornerShape(28.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ----- DPI + Drag Lock controls -----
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
                    Text("DPI sensitivity", color = TextMain, fontSize = 15.sp)
                    Slider(
                        value = vm.dpi,
                        onValueChange = { vm.dpi = it },
                        valueRange = 0.5f..3.0f,
                        modifier = Modifier
                    )
                    Text("${(vm.dpi * 100).roundToInt()}%", color = TextDim, fontSize = 14.sp, modifier = Modifier.width(40.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Drag lock (hold left button while moving)", color = TextDim, fontSize = 14.sp, modifier = Modifier)
                    Switch(checked = vm.dragLock, onCheckedChange = { vm.toggleDragLock() })
                }
            }
        }

        // ----- Trackpad -----
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(450.dp)
                .background(Brush.verticalGradient(listOf(PanelElevated, Panel)), padShape)
                .border(1.dp, BorderSubtle, padShape)
                .pointerInput(true, isBluetooth) {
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

                        if (isBluetooth && vm.dragLock) {
                            vm.mouseDown(HidKeyMap.MOUSE_LEFT)
                            dragStarted = true
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size > maxPointers) maxPointers = pressed.size

                            if (pressed.size >= 2 && isBluetooth) {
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
                                    val ix = (dx * 1.5f).roundToInt()
                                    val iy = (dy * 1.5f).roundToInt()
                                    if (ix != 0 || iy != 0) {
                                        if (vm.dragLock) {
                                            vm.mouseDrag(HidKeyMap.MOUSE_LEFT, ix, iy)
                                        } else {
                                            vm.moveCursor(ix, iy)
                                        }
                                    }
                                }
                            }
                        }

                        if (dragStarted) {
                            vm.mouseUp()
                        } else if (!moved && maxPointers == 1) {
                            val elapsed = System.currentTimeMillis() - downTime
                            if (elapsed >= 450L) {
                                vm.mouseClick(HidKeyMap.MOUSE_RIGHT)
                            } else {
                                vm.mouseClick(HidKeyMap.MOUSE_LEFT)
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "1 finger: move cursor · 2 fingers: scroll\nTap: Left click · Hold: Right click",
                color = TextDim,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
        }

        // ----- Mouse buttons -----
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            mouseBtn("Left click", HidKeyMap.MOUSE_LEFT) {
                vm.mouseClick(HidKeyMap.MOUSE_LEFT)
            }
            mouseBtn("Middle", HidKeyMap.MOUSE_MIDDLE) {
                vm.mouseClick(HidKeyMap.MOUSE_MIDDLE)
            }
            mouseBtn("Right click", HidKeyMap.MOUSE_RIGHT) {
                vm.mouseClick(HidKeyMap.MOUSE_RIGHT)
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            scrollBtn("Scroll ▲") { vm.mouseScroll(2) }
            scrollBtn("Scroll ▼") { vm.mouseScroll(-2) }
        }

        // ----- Media / volume -----
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            mediaKey("Vol −") { vm.key(RemoteKey.VOL_DOWN) }
            mediaKey("Mute") { vm.key(RemoteKey.MUTE) }
            mediaKey("Vol +") { vm.key(RemoteKey.VOL_UP) }
        }
    }
}

/** Mouse button key. */
@Composable
private fun mouseBtn(label: String, buttonMask: Int, onClick: () -> Unit) {
    Key3D(
        label,
        Modifier,
        faceHeight = 46.dp,
        fontSize = 13.sp,
        onClick = onClick
    )
}

/** Scroll button key. */
@Composable
private fun scrollBtn(label: String, onClick: () -> Unit) {
    Key3D(
        label,
        Modifier,
        faceHeight = 44.dp,
        fontSize = 13.sp,
        onClick = onClick
    )
}

/** Media / volume key. */
@Composable
private fun mediaKey(label: String, onClick: () -> Unit) {
    Key3D(
        label,
        Modifier,
        faceHeight = 46.dp,
        fontSize = 14.sp,
        onClick = onClick
    )
}
