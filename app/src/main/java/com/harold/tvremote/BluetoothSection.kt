package com.harold.tvremote

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Row

/** Pairing screen for Bluetooth keyboard mode: permission, discoverable, paired devices, connect. */
@SuppressLint("MissingPermission")
@Composable
fun BluetoothSection(vm: RemoteViewModel) {
    val ctx = LocalContext.current
    var refresh by remember { mutableStateOf(0) }
    val problem = remember(refresh) { BluetoothSupport.problem(ctx) }
    val devices = remember(refresh, problem) { BluetoothSupport.pairedDevices(ctx) }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        refresh++
    }
    val discoverable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refresh++
    }

    SectionCardPublic("Bluetooth keyboard & PC mouse") {
        Text(
            "Acts as a wireless Bluetooth keyboard and trackpad for Windows PCs, macOS, Linux, and TVs. " +
                "For TVs, Wi-Fi stays the main mode (Bluetooth cannot launch apps by ID).",
            color = TextDim,
            fontSize = 13.sp
        )
        if (!BluetoothSupport.hidAvailable) {
            Text("This needs Android 9 or newer.", color = Danger, fontSize = 13.sp)
            return@SectionCardPublic
        }
        val missing = BluetoothSupport.missingPermissions(ctx)
        if (missing.isNotEmpty()) {
            Key3D("Allow Bluetooth permission", Modifier.fillMaxWidth(), base = Accent) {
                permissions.launch(missing.toTypedArray())
            }
        } else if (problem != null) {
            Text(problem, color = Warn, fontSize = 13.sp)
            Key3D("Check again", Modifier.fillMaxWidth()) { refresh++ }
        }
        Text(vm.status, color = TextDim, fontSize = 13.sp)
    }

    SectionCardPublic("Pair with PC, laptop, or TV") {
        Text(
            "1. On Windows/Mac: Bluetooth settings -> Add device (or on TCL TV: Remotes & accessories -> Pair accessory).\n" +
                "2. Tap Make phone discoverable below.\n" +
                "3. Choose this phone on your PC or TV and accept the pairing.\n" +
                "4. Come back, tap Refresh, then Connect next to the device.",
            color = TextMain,
            fontSize = 14.sp
        )
        Key3D("Make phone discoverable", Modifier.fillMaxWidth(), base = Accent) {
            if (problem == null) {
                discoverable.launch(
                    Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                        .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
                )
            } else refresh++
        }
        Key3D("Refresh paired devices", Modifier.fillMaxWidth()) { refresh++ }
    }

    SectionCardPublic("Paired devices") {
        if (devices.isEmpty()) {
            Text("No paired devices to show yet.", color = TextDim, fontSize = 13.sp)
        }
        devices.forEach { d ->
            val selected = d.address == vm.btAddress
            val rowShape = RoundedCornerShape(16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PanelElevated, rowShape)
                    .border(1.dp, BorderSubtle, rowShape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(d.name ?: d.address, color = TextMain, fontWeight = FontWeight.SemiBold)
                    Text(d.address, color = TextDim, fontSize = 12.sp)
                }
                Key3D(
                    if (selected && vm.connected) "Connected" else "Connect",
                    Modifier.padding(start = 8.dp).weight(1f),
                    base = if (selected) Accent else KeyBase,
                    faceHeight = 38.dp,
                    fontSize = 13.sp
                ) {
                    vm.selectBluetoothDevice(d.address)
                    vm.connect()
                }
            }
        }
        if (vm.btAddress.isNotBlank()) {
            Key3D("Disconnect", Modifier.fillMaxWidth()) { vm.disconnect() }
        }
    }

    SectionCardPublic("PC / Laptop mouse & trackpad") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Enable cursor, Left/Right click, and two-finger scroll on the Touchpad tab. On by default. Reconnect after changing.",
                color = TextDim,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = vm.btMouse, onCheckedChange = { vm.setBluetoothMouse(it) })
        }
    }
}

@Composable
fun SectionCardPublic(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val cardShape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, cardShape)
            .border(1.dp, BorderSubtle, cardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        content()
    }
}
