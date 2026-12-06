package com.harold.tvremote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Accent.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Version ${info.version} is ready",
                    color = TextMain,
                    modifier = Modifier.weight(1f)
                )
                Key3D(
                    "Update",
                    Modifier.width(110.dp),
                    base = Accent,
                    faceHeight = 40.dp,
                    fontSize = 14.sp
                ) { vm.installUpdate() }
            }
        }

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
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun DPad(vm: RemoteViewModel) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(32.dp))
            .padding(14.dp),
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
    Column(
        modifier = modifier
            .background(Panel, RoundedCornerShape(24.dp))
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Key3D("+", Modifier.fillMaxWidth(), faceHeight = 52.dp, fontSize = 24.sp, onClick = onUp)
        Text(title, color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Key3D("−", Modifier.fillMaxWidth(), faceHeight = 52.dp, fontSize = 24.sp, onClick = onDown)
    }
}
