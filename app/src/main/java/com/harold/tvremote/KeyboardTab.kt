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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun KeyboardTab(vm: RemoteViewModel) {
    var text by remember { mutableStateOf("") }
    var liveTyping by remember { mutableStateOf(false) }
    val isBluetooth = vm.connectionMode == ConnectionMode.BLUETOOTH
    val cardShape = RoundedCornerShape(24.dp)

    val shiftOn = (vm.activeModifierBits and HidKeyMap.SHIFT) != 0
    val ctrlOn = (vm.activeModifierBits and HidKeyMap.CTRL) != 0
    val altOn = (vm.activeModifierBits and HidKeyMap.ALT) != 0
    val winOn = (vm.activeModifierBits and HidKeyMap.META) != 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // ----- Text input panel (existing live-typing feature) -----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel, cardShape)
                .border(1.dp, BorderSubtle, cardShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (isBluetooth) {
                    "Type directly to your paired PC, laptop, or TV. Turn on Live typing to send each keystroke immediately."
                } else {
                    "Open a search box on the TV so its keyboard shows, then type here and send."
                },
                color = TextDim,
                fontSize = 13.sp
            )
            OutlinedTextField(
                value = text,
                onValueChange = { next ->
                    if (isBluetooth && liveTyping) {
                        if (next.length > text.length && next.startsWith(text)) {
                            val added = next.substring(text.length)
                            if (added.isNotEmpty()) vm.sendText(added)
                        } else if (next.length + 1 == text.length && text.startsWith(next)) {
                            vm.sendPcKey(PcKey.BACKSPACE)
                        }
                    }
                    text = next
                },
                label = { Text(if (isBluetooth) "Text for PC / laptop / TV" else "Text for the TV") },
                modifier = Modifier.fillMaxWidth()
            )
            if (isBluetooth) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Live typing (send each character as you type)",
                        color = TextDim,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = liveTyping, onCheckedChange = { liveTyping = it })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Key3D("Send text", Modifier.weight(1f), base = Accent) {
                    if (text.isNotEmpty()) vm.sendText(text)
                }
                Key3D("Clear", Modifier.weight(1f)) { text = "" }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Key3D("Enter", Modifier.weight(1f)) { vm.key(RemoteKey.ENTER) }
                Key3D("Back", Modifier.weight(1f)) { vm.key(RemoteKey.BACK) }
            }
        }

        if (isBluetooth) {
            // ----- Modifier toggles (latching) -----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, cardShape)
                    .border(1.dp, BorderSubtle, cardShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Modifier keys (tap to hold / latch)", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    modifierKey("Shift", HidKeyMap.SHIFT, shiftOn) { vm.toggleModifier(PcKey.SHIFT) }
                    modifierKey("Ctrl", HidKeyMap.CTRL, ctrlOn) { vm.toggleModifier(PcKey.CTRL) }
                    modifierKey("Alt", HidKeyMap.ALT, altOn) { vm.toggleModifier(PcKey.ALT) }
                    modifierKey("Win", HidKeyMap.META, winOn) { vm.toggleModifier(PcKey.WIN) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key3D("Release All", Modifier.weight(1f), base = Danger, faceHeight = 42.dp, fontSize = 13.sp) {
                        vm.releaseAllModifiers()
                    }
                    Text(
                        "Latched modifiers stay held until toggled off or Release All is tapped.",
                        color = TextDim,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f).align(Alignment.CenterVertically)
                    )
                }
            }

            // ----- QWERTY keyboard -----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, cardShape)
                    .border(1.dp, BorderSubtle, cardShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("QWERTY keyboard", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                keyRow(listOf("`", "1", "2", "3", "4", "5", "6", "7", "8", "9", "0", "-", "=", "⌫")) { key ->
                    when (key) {
                        "⌫" -> vm.sendPcKey(PcKey.BACKSPACE)
                        else -> vm.sendChar(key.first())
                    }
                }
                keyRow(listOf("⇥", "Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P", "[", "]", "\\")) { key ->
                    when (key) {
                        "⇥" -> vm.sendPcKey(PcKey.TAB)
                        else -> vm.sendChar(if (shiftOn) key.first() else key.lowercase().first())
                    }
                }
                keyRow(listOf("A", "S", "D", "F", "G", "H", "J", "K", "L", ";", "'", "↵")) { key ->
                    when (key) {
                        "↵" -> vm.key(RemoteKey.ENTER)
                        else -> vm.sendChar(if (shiftOn) key.first() else key.lowercase().first())
                    }
                }
                keyRow(listOf("⇧", "Z", "X", "C", "V", "B", "N", "M", ",", ".", "/", "⇧")) { key ->
                    when (key) {
                        "⇧" -> vm.toggleModifier(PcKey.SHIFT)
                        else -> vm.sendChar(if (shiftOn) key.first() else key.lowercase().first())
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

            // ----- Function keys -----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, cardShape)
                    .border(1.dp, BorderSubtle, cardShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Function keys", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..12).forEach { f ->
                        Key3D("F$f", Modifier.weight(1f), faceHeight = 40.dp, fontSize = 12.sp) {
                            vm.sendPcKey(PcKey.valueOf("F$f"))
                        }
                    }
                }
            }

            // ----- Navigation & editing -----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, cardShape)
                    .border(1.dp, BorderSubtle, cardShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Navigation", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key3D("Esc", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 13.sp) {
                        vm.sendPcKey(PcKey.ESCAPE)
                    }
                    Key3D("Tab", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 13.sp) {
                        vm.sendPcKey(PcKey.TAB)
                    }
                    Key3D("Del", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 13.sp) {
                        vm.sendPcKey(PcKey.DELETE)
                    }
                    Key3D("Enter", Modifier.weight(2f), base = Accent, faceHeight = 42.dp, fontSize = 13.sp) {
                        vm.key(RemoteKey.ENTER)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key3D("↑", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 16.sp) {
                        vm.key(RemoteKey.UP)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key3D("←", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 16.sp) {
                        vm.key(RemoteKey.LEFT)
                    }
                    Key3D("↓", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 16.sp) {
                        vm.key(RemoteKey.DOWN)
                    }
                    Key3D("→", Modifier.weight(1f), faceHeight = 42.dp, fontSize = 16.sp) {
                        vm.key(RemoteKey.RIGHT)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Key3D("Space", Modifier.weight(3f), faceHeight = 42.dp, fontSize = 13.sp) {
                        vm.sendChar(' ')
                    }
                }
            }

            // ----- Shortcuts grid -----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Panel, cardShape)
                    .border(1.dp, BorderSubtle, cardShape)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Keyboard shortcuts", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                shortcutRow(vm, listOf(PcKey.CTRL_C, PcKey.CTRL_V, PcKey.CTRL_X, PcKey.CTRL_A))
                shortcutRow(vm, listOf(PcKey.CTRL_Z, PcKey.CTRL_S, PcKey.CTRL_P, PcKey.CTRL_F))
                shortcutRow(vm, listOf(PcKey.ALT_TAB, PcKey.WIN_D, PcKey.WIN_L, PcKey.WIN_E))
                shortcutRow(vm, listOf(PcKey.WIN_SHIFT_S, PcKey.PAGE_UP, PcKey.PAGE_DOWN, PcKey.ESCAPE))
            }
        }

        // ----- Number pad (existing) -----
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel, cardShape)
                .border(1.dp, BorderSubtle, cardShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Number pad", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            val rows = listOf(
                listOf("1", "2", "3"),
                listOf("4", "5", "6"),
                listOf("7", "8", "9"),
                listOf("", "0", "")
            )
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { digit ->
                        if (digit.isEmpty()) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            Key3D(digit, Modifier.weight(1f), faceHeight = 46.dp, fontSize = 20.sp) {
                                vm.key(RemoteKey.valueOf("DIGIT_$digit"))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A latch-style modifier key that shows an accented tone when active. */
@Composable
private fun modifierKey(
    label: String,
    modifierBit: Int,
    isOn: Boolean,
    onClick: () -> Unit
) {
    val base = if (isOn) Accent else KeyBase
    Key3D(
        label,
        Modifier.weight(1f),
        base = base,
        faceHeight = 42.dp,
        fontSize = 13.sp,
        onClick = onClick
    )
}

/** A row of QWERTY keys, each with equal weight. */
@Composable
private fun keyRow(
    keys: List<String>,
    onKey: (String) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        keys.forEachIndexed { index, key ->
            val keyWeight = if (key == "Space") 3f else 1f
            Key3D(
                key,
                Modifier.weight(keyWeight),
                faceHeight = 42.dp,
                fontSize = 13.sp,
                onClick = { onKey(key) }
            )
        }
    }
}

/** A row of shortcut keys styled as accent actions. */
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
