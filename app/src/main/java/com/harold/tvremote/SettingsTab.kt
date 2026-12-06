package com.harold.tvremote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SettingsTab(vm: RemoteViewModel) {

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SectionCard("Connection mode") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Key3D("Wi-Fi", Modifier.weight(1f), base = if (!vm.bluetoothMode) Accent else KeyBase) {
                    vm.selectMode(false)
                }
                Key3D("Bluetooth", Modifier.weight(1f), base = if (vm.bluetoothMode) Accent else KeyBase) {
                    vm.selectMode(true)
                }
            }
            Text(
                if (vm.bluetoothMode) "Backup mode for when the phone and TV share no Wi-Fi."
                else "Wi-Fi is the main mode and supports every feature.",
                color = TextDim,
                fontSize = 13.sp
            )
        }

        if (vm.bluetoothMode) BluetoothSection(vm) else WifiSections(vm)

        SectionCard("Updates") {
            Text("Installed version: ${vm.currentVersion()}", color = TextMain)
            Text(
                vm.updateText.ifEmpty { "Tap the button to look for a new release." },
                color = TextDim,
                fontSize = 13.sp
            )
            Key3D(
                if (vm.busy) "Please wait..." else "Check for updates",
                Modifier.fillMaxWidth()
            ) {
                if (!vm.busy) vm.checkUpdate()
            }
            vm.updateInfo?.let { info ->
                Key3D("Install version ${info.version}", Modifier.fillMaxWidth(), base = Accent) {
                    if (!vm.busy) vm.installUpdate()
                }
                if (info.notes.isNotBlank()) {
                    Text(info.notes.take(400), color = TextDim, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(title, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun WifiSections(vm: RemoteViewModel) {
    var name by remember { mutableStateOf("") }
    var id by remember { mutableStateOf("") }
        SectionCard("TV connection") {
            Text("TV brand", color = TextMain, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Brand.values().forEach { b ->
                    Key3D(
                        b.label,
                        Modifier.weight(1f),
                        base = if (vm.brand == b) Accent else KeyBase,
                        fontSize = 14.sp
                    ) { vm.selectBrand(b) }
                }
            }
            OutlinedTextField(
                value = vm.ip,
                onValueChange = { vm.updateIp(it) },
                label = { Text("TV IP address") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            Key3D(
                if (vm.scanning) "Scanning..." else "Scan network for TVs",
                Modifier.fillMaxWidth()
            ) { if (!vm.scanning) vm.scan() }
            if (vm.scanMessage.isNotEmpty()) {
                Text(vm.scanMessage, color = TextDim, fontSize = 13.sp)
            }
            vm.found.toList().forEach { tv ->
                Key3D("${tv.name}  ${tv.host}", Modifier.fillMaxWidth(), faceHeight = 44.dp, fontSize = 14.sp) {
                    vm.updateIp(tv.host)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Key3D("Connect", Modifier.weight(1f), base = Accent) { vm.connect() }
                Key3D("Disconnect", Modifier.weight(1f)) { vm.disconnect() }
            }
            Text(vm.status, color = TextDim, fontSize = 13.sp)
            Text(
                if (vm.brand == Brand.SAMSUNG) "The first time, the TV shows a pop-up. Choose Allow."
                else "The first time, the TV shows a code. Type it in the box that opens here.",
                color = TextDim,
                fontSize = 13.sp
            )
        }

        SectionCard("My apps") {
            if (vm.apps.isEmpty()) {
                Text("No apps registered yet.", color = TextDim, fontSize = 13.sp)
            }
            vm.apps.toList().forEach { app ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.name, color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text(app.id, color = TextDim, fontSize = 12.sp)
                    }
                    Key3D(
                        "Remove",
                        Modifier.width(100.dp),
                        base = Danger,
                        faceHeight = 38.dp,
                        fontSize = 13.sp
                    ) { vm.removeApp(app) }
                }
            }
            Text("Register an app", color = TextMain, fontWeight = FontWeight.SemiBold)
            if (vm.brand == Brand.TCL_GOOGLE_TV) {
                Text(
                    "Google TV does not share its app list. Type the package name (com.netflix.ninja) or an app link. Names are not checked against the TV.",
                    color = TextDim,
                    fontSize = 13.sp
                )
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name on the button") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = id,
                onValueChange = { id = it },
                label = { Text(vm.brand.appFieldLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Key3D("Add app", Modifier.fillMaxWidth(), base = Accent) {
                vm.addApp(name, id)
                name = ""
                id = ""
            }
        }

        if (vm.brand == Brand.SAMSUNG) SectionCard("Apps installed on the TV") {
            Text(
                "Connect first, then tap Find apps. Tap Add next to an app to put it on the Remote tab. This is the easiest way to get the TizenTube ID.",
                color = TextDim,
                fontSize = 13.sp
            )
            Key3D("Find apps", Modifier.fillMaxWidth()) { vm.listAppsOnTv() }
            if (vm.tvAppsMessage.isNotEmpty()) {
                Text(vm.tvAppsMessage, color = TextDim, fontSize = 13.sp)
            }
            vm.tvApps.forEach { app ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.name, color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text(app.id, color = TextDim, fontSize = 12.sp)
                    }
                    Key3D(
                        "Add",
                        Modifier.width(80.dp),
                        base = Accent,
                        faceHeight = 38.dp,
                        fontSize = 13.sp
                    ) { vm.addApp(app.name, app.id) }
                }
            }
        }
}
