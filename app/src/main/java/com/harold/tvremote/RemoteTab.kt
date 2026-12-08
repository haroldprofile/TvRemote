package com.harold.tvremote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun RemoteTab(vm: RemoteViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        vm.updateInfo?.let { info ->
            Card3D(
                cornerRadius = 16.dp,
                elevated = true,
                accentBorder = Accent,
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Version ${info.version} is ready",
                        color = TextMain,
                        modifier = Modifier.weight(1f)
                    )
                    Key3D(
                        if (vm.busy) "Updating..." else "Update",
                        Modifier.width(110.dp),
                        base = Accent,
                        faceHeight = 40.dp,
                        fontSize = 14.sp
                    ) { if (!vm.busy) vm.installUpdate() }
                }
                AnimatedVisibility(visible = vm.busy) {
                    UpdateProgressIndicator(vm.updateText)
                }
            }
        }

        if (vm.connectionMode == ConnectionMode.IR) {
            IrHeaderCard(vm)
        }

        val activeCustomRemote = if (vm.connectionMode == ConnectionMode.IR) vm.selectedCustomIrRemote else null
        if (activeCustomRemote != null) {
            CustomIrRemoteGrid(vm, activeCustomRemote)
        } else if (vm.connectionMode == ConnectionMode.IR && vm.irCategory != ApplianceCategory.TV) {
            IrAppliancePanel(vm)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Key3D("Power", Modifier.weight(1f), base = Danger) { vm.key(RemoteKey.POWER) }
                Key3D("Home", Modifier.weight(1f)) { vm.key(RemoteKey.HOME) }
                Key3D("Back", Modifier.weight(1f)) { vm.key(RemoteKey.BACK) }
            }

            DPad(vm)

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Rocker("Volume", Modifier.weight(1f), { vm.key(RemoteKey.VOL_UP) }, { vm.key(RemoteKey.VOL_DOWN) })
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Key3D("Mute", Modifier.fillMaxWidth(), faceHeight = 46.dp, fontSize = 14.sp) {
                        vm.key(RemoteKey.MUTE)
                    }
                    Key3D("Menu", Modifier.fillMaxWidth(), faceHeight = 46.dp, fontSize = 14.sp) {
                        vm.key(RemoteKey.MENU)
                    }
                    Key3D("Source", Modifier.fillMaxWidth(), faceHeight = 46.dp, fontSize = 14.sp) {
                        vm.key(RemoteKey.SOURCE)
                    }
                }
                Rocker("Channel", Modifier.weight(1f), { vm.key(RemoteKey.CH_UP) }, { vm.key(RemoteKey.CH_DOWN) })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Key3D("<<", Modifier.weight(1f), faceHeight = 46.dp) { vm.key(RemoteKey.REWIND) }
                Key3D("Play", Modifier.weight(1f), faceHeight = 46.dp, fontSize = 14.sp) {
                    vm.key(RemoteKey.PLAY)
                }
                Key3D("Pause", Modifier.weight(1f), faceHeight = 46.dp, fontSize = 14.sp) {
                    vm.key(RemoteKey.PAUSE)
                }
                Key3D(">>", Modifier.weight(1f), faceHeight = 46.dp) { vm.key(RemoteKey.FAST_FORWARD) }
            }

            AdvancedControlsCard(vm)

            if (vm.connectionMode != ConnectionMode.IR) {
                Text("My apps", color = TextDim, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                if (vm.apps.isEmpty()) {
                    Text("No apps yet. Add one in Settings.", color = TextDim, fontSize = 13.sp)
                }
                vm.apps.toList().chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { app ->
                            Key3D(app.name, Modifier.weight(1f), base = Accent) { vm.launch(app) }
                        }
                        if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun IrHeaderCard(vm: RemoteViewModel) {
    var showBuilder by remember { mutableStateOf(false) }
    val activeCustom = vm.selectedCustomIrRemote

    if (showBuilder) {
        IrReplicateDialog(
            vm = vm,
            onDismiss = { showBuilder = false },
            initialRemote = activeCustom
        )
    }

    Card3D(
        cornerRadius = 20.dp,
        elevated = true,
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Badge3D(
                    text = if (activeCustom != null) "Custom IR" else vm.irCategory.label,
                    tone = Accent
                )
                Text(
                    text = if (activeCustom != null) {
                        activeCustom.name
                    } else {
                        vm.irProfile.brand
                    },
                    color = TextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (activeCustom != null) {
                        "${activeCustom.applianceType} · ${activeCustom.buttons.size} custom buttons"
                    } else {
                        vm.irProfile.description
                    },
                    color = TextDim,
                    fontSize = 12.sp
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Key3D(
                    label = if (activeCustom != null) "Setup" else "Switch template",
                    modifier = Modifier.width(120.dp),
                    base = Accent,
                    faceHeight = 36.dp,
                    fontSize = 12.sp
                ) { vm.openIrSetup(if (activeCustom != null) null else vm.irCategory) }
                Key3D(
                    label = "Replicate IR",
                    modifier = Modifier.width(120.dp),
                    faceHeight = 34.dp,
                    fontSize = 12.sp
                ) { showBuilder = true }
            }
        }
        if (activeCustom != null) {
            Key3D(
                label = "Switch back to standard IR profiles",
                modifier = Modifier.fillMaxWidth(),
                faceHeight = 36.dp,
                fontSize = 12.sp
            ) { vm.selectCustomIrRemote(null) }
        } else {
            ApplianceCategory.values().toList().chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { category ->
                        Key3D(
                            label = category.label,
                            modifier = Modifier.weight(1f),
                            base = if (vm.irCategory == category) Accent else KeyBase,
                            faceHeight = 36.dp,
                            fontSize = 12.sp
                        ) { vm.selectIrCategory(category) }
                    }
                    repeat(3 - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomIrRemoteGrid(vm: RemoteViewModel, remote: CustomIrRemote) {
    val cols = remote.columns.coerceIn(1, 4)
    Card3D(
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (remote.buttons.isEmpty()) {
            Text("No buttons configured yet. Tap Replicate IR to add buttons.", color = TextDim, fontSize = 13.sp)
        } else {
            remote.buttons.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { button ->
                        Key3D(
                            label = button.label,
                            modifier = Modifier.weight(1f),
                            base = if (button.role == CustomIrButtonRole.POWER) Danger else KeyBase,
                            faceHeight = 50.dp,
                            fontSize = 13.sp
                        ) { vm.sendCustomIrButton(button) }
                    }
                    repeat(cols - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun DPad(vm: RemoteViewModel) {
    Card3D(
        cornerRadius = 32.dp,
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(modifier = Modifier.weight(1f))
            Key3D("▲", Modifier.weight(1f), faceHeight = 62.dp, fontSize = 22.sp) {
                vm.key(RemoteKey.UP)
            }
            Spacer(modifier = Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Key3D("◀", Modifier.weight(1f), faceHeight = 62.dp, fontSize = 22.sp) {
                vm.key(RemoteKey.LEFT)
            }
            Key3D(
                "OK",
                Modifier.weight(1f),
                base = Accent,
                faceHeight = 62.dp,
                shape = RoundedCornerShape(31.dp),
                fontSize = 20.sp
            ) { vm.key(RemoteKey.OK) }
            Key3D("▶", Modifier.weight(1f), faceHeight = 62.dp, fontSize = 22.sp) {
                vm.key(RemoteKey.RIGHT)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Spacer(modifier = Modifier.weight(1f))
            Key3D("▼", Modifier.weight(1f), faceHeight = 62.dp, fontSize = 22.sp) {
                vm.key(RemoteKey.DOWN)
            }
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun Rocker(title: String, modifier: Modifier, onUp: () -> Unit, onDown: () -> Unit) {
    Card3D(
        modifier = modifier,
        cornerRadius = 24.dp,
        contentPadding = PaddingValues(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Key3D("+", Modifier.fillMaxWidth(), faceHeight = 52.dp, fontSize = 24.sp, onClick = onUp)
        Text(
            text = title,
            color = TextDim,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Key3D("−", Modifier.fillMaxWidth(), faceHeight = 52.dp, fontSize = 24.sp, onClick = onDown)
    }
}

@Composable
private fun AdvancedControlsCard(vm: RemoteViewModel) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    SectionCardPublic("Advanced controls") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Settings, Wi-Fi, Bluetooth, Info, Guide, Captions & more",
                color = TextDim,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (expanded) "Hide" else "Show",
                color = Accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
        if (expanded) {
            TvShortcut.values().toList().chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { shortcut ->
                        Key3D(
                            label = shortcut.label,
                            modifier = Modifier.weight(1f),
                            faceHeight = 42.dp,
                            fontSize = 12.sp
                        ) { vm.sendShortcut(shortcut) }
                    }
                    repeat(3 - row.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
