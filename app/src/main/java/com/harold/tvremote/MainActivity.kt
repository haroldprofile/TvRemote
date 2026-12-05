package com.harold.tvremote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.isSystemInDarkTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
    colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
) {
    Surface(modifier = Modifier.fillMaxSize()) { RemoteScreen() }
            } 
        }
    }
}

@Composable
fun RemoteScreen() {
    var ip by remember { mutableStateOf("192.168.1.100") }
    var status by remember { mutableStateOf("Not connected") }
    var tv by remember { mutableStateOf<SamsungTvClient?>(null) }

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = ip,
            onValueChange = { ip = it },
            label = { Text("TV IP address") },
            singleLine = true
        )
        Button(onClick = {
            tv?.disconnect()
            val c = SamsungTvClient(ip)
            c.onStatus = { status = it }
            c.connect()
            tv = c
        }) { Text("Connect") }
        Text(status)

        Button(onClick = { tv?.sendKey("KEY_POWER") }) { Text("Power") }
        Button(onClick = { tv?.sendKey("KEY_UP") }) { Text("Up") }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { tv?.sendKey("KEY_LEFT") }) { Text("Left") }
            Button(onClick = { tv?.sendKey("KEY_ENTER") }) { Text("OK") }
            Button(onClick = { tv?.sendKey("KEY_RIGHT") }) { Text("Right") }
        }
        Button(onClick = { tv?.sendKey("KEY_DOWN") }) { Text("Down") }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { tv?.sendKey("KEY_RETURN") }) { Text("Back") }
            Button(onClick = { tv?.sendKey("KEY_HOME") }) { Text("Home") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { tv?.sendKey("KEY_VOLDOWN") }) { Text("Vol -") }
            Button(onClick = { tv?.sendKey("KEY_MUTE") }) { Text("Mute") }
            Button(onClick = { tv?.sendKey("KEY_VOLUP") }) { Text("Vol +") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = { tv?.sendKey("KEY_CHDOWN") }) { Text("Ch -") }
            Button(onClick = { tv?.sendKey("KEY_CHUP") }) { Text("Ch +") }
        }
        Button(onClick = { tv?.launchApp("111299001912") }) {
            Text("Open YouTube")
        }
    }
}
