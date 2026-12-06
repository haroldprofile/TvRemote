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
    var name by remember { mutableStateOf("") }
    var id by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SectionCard("TV connection") {
            OutlinedTextField(
                value = vm.ip,
                onValueChange = { vm.updateIp(it) },
                label = { Text("TV IP address") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Key3D("Connect", Modifier.weight(1f), base = Accent) { vm.connect() }
                Key3D("Disconnect", Modifier.weight(1f)) { vm.disconnect() }
            }
            Text(vm.status, color = TextDim, fontSize = 13.sp)
            Text(
                "The first time, the TV shows a pop-up. Choose Allow.",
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
                label = { Text("App ID") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Key3D("Add app", Modifier.fillMaxWidth(), base = Accent) {
                vm.addApp(name, id)
                name = ""
                id = ""
            }
        }

        SectionCard("Apps installed on the TV") {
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
