package com.harold.tvremote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Full-screen landscape virtual keyboard for PC Remote (v1.7.0). */
@Composable
fun KeyboardTabFullScreen(vm: RemoteViewModel) {
    val isBluetooth = vm.connectionMode == ConnectionMode.BLUETOOTH
    val cardShape = RoundedCornerShape(20.dp)

    val shiftOn = (vm.activeModifierBits and HidKeyMap.SHIFT) != 0
    val ctrlOn = (vm.activeModifierBits and HidKeyMap.CTRL) != 0
    val altOn = (vm.activeModifierBits and HidKeyMap.ALT) != 0
    val winOn = (vm.activeModifierBits and HidKeyMap.META) != 0
    val fnOn = vm.fnLayer

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // ----- Modifier latches -----
        if (isBluetooth) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, cardShape)
                    .border(1.dp, BorderSubtle, cardShape)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Modifier keys (tap to latch)", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    latchKey("Shift", shiftOn) { vm.toggleModifier(PcKey.SHIFT) }
                    latchKey("Ctrl", ctrlOn) { vm.toggleModifier(PcKey.CTRL) }
                    latchKey("Alt", altOn) { vm.toggleModifier(PcKey.ALT) }
                    latchKey("Win", winOn) { vm.toggleModifier(PcKey.WIN) }
                    latchKey("Fn", fnOn) { vm.toggleFnLayer() }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key3D("Release All", Modifier.weight(1f), base = Danger, faceHeight = 42.dp, fontSize = 13.sp) {
                        vm.releaseAllModifiers()
                        vm.toggleFnLayer()
                    }
                    Text(
                        "Latched modifiers stay held until toggled off. Fn switches to F-key layer.",
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                    )
                }
            }
        }

        // ----- QWERTY keyboard -----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel, cardShape)
                .border(1.dp, BorderSubtle, cardShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("QWERTY keyboard", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)

            if (fnOn) {
                // Fn layer: F-keys and media
                fnKeyRow(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "⌫")) { key ->
                    when (key) {
                        "⌫" -> vm.sendPcKey(PcKey.BACKSPACE)
                        else -> {
                            val n = key.toIntOrNull() ?: 1
                            val fKey = when {
                                n == 0 -> PcKey.F10
                                n in 1..9 -> PcKey.valueOf("F$n")
                                else -> PcKey.F1
                            }
                            vm.sendPcKey(fKey)
                        }
                    }
                }
                fnKeyRow(listOf("⇥", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "[", "]", "\\")) { key ->
                    when (key) {
                        "⇥" -> vm.sendPcKey(PcKey.TAB)
                        else -> vm.sendPcKey(PcKey.valueOf(key))
                    }
                }
                fnKeyRow(listOf("F11", "F12", "A", "S", "D", "F", "G", "H", "J", "K", "L", ";", "'", "↵")) { key ->
                    when (key) {
                        "↵" -> vm.key(RemoteKey.ENTER)
                        else -> vm.sendPcKey(PcKey.valueOf(key))
                    }
                }
                fnKeyRow(listOf("Ctrl", "Win", "Alt", "Space")) { key ->
                    when (key) {
                        "Ctrl" -> vm.toggleModifier(PcKey.CTRL)
                        "Win" -> vm.toggleModifier(PcKey.WIN)
                        "Alt" -> vm.toggleModifier(PcKey.ALT)
                        "Space" -> vm.sendChar(' ')
                    }
                }
            } else {
                // Standard QWERTY layer
                keyRow(listOf("`", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=", "⌫")) { key ->
                    when (key) {
                        "⌫" -> vm.sendPcKey(PcKey.BACKSPACE)
                        else -> vm.sendChar(key.first().toChar())
                    }
                }
                keyRow(listOf("⇥", "Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "[", "]", "\\")) { key ->
                    when (key) {
                        "⇥" -> vm.sendPcKey(PcKey.TAB)
                        else -> vm.sendChar(if (shiftOn) key else key.lowercase().first().toChar())
                    }
                }
                keyRow(listOf("A", "S", "D", "F", "G", "H", "J", "K", "L", ";", "'", "↵")) { key ->
                    when (key) {
                        "↵" -> vm.key(RemoteKey.ENTER)
                        else -> vm.sendChar(if (shiftOn) key else key.lowercase().first().toChar())
                    }
                }
                keyRow(listOf("⇧", "Z", "X", "C", "V", "B", "N", "M", ",", ".", "/", "⇧")) { key ->
                    when (key) {
                        "⇧" -> vm.toggleModifier(PcKey.SHIFT)
                        else -> vm.sendChar(if (shiftOn) key else key.lowercase().first().toChar())
                    }
                }
                keyRow(listOf("Ctrl", "Win", "Alt", "Space")) { key ->
                    when (key) {
                        "Ctrl" -> vm.toggleModifier(PcKey.CTRL)
                        "Win" -> vm.toggleModifier(PcKey.WIN)
                        "Alt" -> vm.toggleModifier(PcKey.ALT)
                        "Space" -> vm.sendChar(' ')
                    }
                }
            }
        }

        // ----- Navigation cluster -----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel, cardShape)
                .border(1.dp, BorderSubtle, cardShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Navigation", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                navKey("Esc") { vm.sendPcKey(PcKey.ESCAPE) }
                navKey("Tab") { vm.sendPcKey(PcKey.TAB) }
                navKey("Del") { vm.sendPcKey(PcKey.DELETE) }
                navKey("Enter", base = Accent) { vm.key(RemoteKey.ENTER) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(modifier = Modifier.weight(1f))
                navKey("↑") { vm.key(RemoteKey.UP) }
                Spacer(modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                navKey("←") { vm.key(RemoteKey.LEFT) }
                navKey("↓") { vm.key(RemoteKey.DOWN) }
                navKey("→") { vm.key(RemoteKey.RIGHT) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Spacer(modifier = Modifier.weight(1f))
                navKey("Space", weight = 3f) { vm.sendChar(' ') }
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        // ----- Productivity shortcuts -----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel, cardShape)
                .border(1.dp, BorderSubtle, cardShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Keyboard shortcuts", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            shortcutRow(vm, listOf(PcKey.CTRL_C, PcKey.CTRL_V, PcKey.CTRL_X, PcKey.CTRL_A))
            shortcutRow(vm, listOf(PcKey.CTRL_Z, PcKey.CTRL_S, PcKey.CTRL_P, PcKey.CTRL_F))
            shortcutRow(vm, listOf(PcKey.ALT_TAB, PcKey.WIN_D, PcKey.WIN_L, PcKey.WIN_E))
            shortcutRow(vm, listOf(PcKey.WIN_SHIFT_S, PcKey.PAGE_UP, PcKey.PAGE_DOWN, PcKey.ESCAPE))
        }
    }
}

/** Latching modifier key: accented when active. */
@Composable
private fun latchKey(label: String, isOn: Boolean, onClick: () -> Unit) {
    val base = if (isOn) Accent else KeyBase
    Key3D(
        label,
        Modifier.weight(1f),
        base = base,
        faceHeight = 44.dp,
        fontSize = 13.sp,
        onClick = onClick
    )
}

/** Standard QWERTY row with equal-weight keys. */
@Composable
private fun keyRow(keys: List<String>, onKey: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEachIndexed { index, key ->
            val weight = if (key == "Space") 3f else 1f
            Key3D(
                key,
                Modifier.weight(weight),
                faceHeight = 46.dp,
                fontSize = 14.sp,
                onClick = { onKey(key) }
            )
        }
    }
}

/** Fn-layer row (F-keys / media). */
@Composable
private fun fnKeyRow(keys: List<String>, onKey: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEach { key ->
            val weight = if (key == "Space") 3f else 1f
            Key3D(
                key,
                Modifier.weight(weight),
                base = Accent,
                faceHeight = 46.dp,
                fontSize = 12.sp,
                onClick = { onKey(key) }
            )
        }
    }
}

/** Navigation cluster key. */
@Composable
private fun navKey(label: String, base: Color = KeyBase, weight: Float = 1f, onClick: () -> Unit) {
    Key3D(
        label,
        Modifier.weight(weight),
        base = base,
        faceHeight = 44.dp,
        fontSize = 14.sp,
        onClick = onClick
    )
}

/** Shortcut row (accent-styled). */
@Composable
private fun shortcutRow(vm: RemoteViewModel, keys: List<PcKey>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.forEach { k ->
            Key3D(
                k.label,
                Modifier.weight(1f),
                base = Accent,
                faceHeight = 40.dp,
                fontSize = 12.sp,
                onClick = { vm.sendPcKey(k) }
            )
        }
    }
}
