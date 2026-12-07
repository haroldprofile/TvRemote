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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun KeyboardTab(vm: RemoteViewModel) {
    var text by remember { mutableStateOf("") }
    val cardShape = RoundedCornerShape(24.dp)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel, cardShape)
                .border(1.dp, BorderSubtle, cardShape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "Open a search box on the TV so its keyboard shows, then type here and send.",
                color = TextDim,
                fontSize = 13.sp
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Text for the TV") },
                modifier = Modifier.fillMaxWidth()
            )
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
