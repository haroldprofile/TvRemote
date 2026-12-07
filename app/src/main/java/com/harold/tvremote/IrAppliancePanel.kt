package com.harold.tvremote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun IrAppliancePanel(vm: RemoteViewModel) {
    when (vm.irCategory) {
        ApplianceCategory.AIR_CONDITIONER -> AcIrPanel(vm)
        ApplianceCategory.FAN -> FanIrPanel(vm)
        ApplianceCategory.AUDIO -> AudioIrPanel(vm)
        ApplianceCategory.SET_TOP_BOX -> SetTopBoxIrPanel(vm)
        ApplianceCategory.TV -> Unit
    }
}

@Composable
private fun AcIrPanel(vm: RemoteViewModel) {
    val cardShape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, cardShape)
            .border(1.dp, BorderSubtle, cardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelElevated, RoundedCornerShape(18.dp))
                .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (vm.acPowerOn) "Running" else "Standby",
                    color = if (vm.acPowerOn) Good else TextDim,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Mode: ${vm.acMode.label}  ·  Fan: ${vm.acFanSpeed.label}",
                    color = TextMain,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                text = "${vm.acTempC}°C",
                color = Accent,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D(
                label = if (vm.acPowerOn) "Power (On)" else "Power (Off)",
                modifier = Modifier.weight(1f),
                base = if (vm.acPowerOn) Good else Danger
            ) { vm.toggleAcPower() }
            Key3D(
                label = "Mode: ${vm.acMode.label}",
                modifier = Modifier.weight(1f),
                base = Accent
            ) { vm.cycleAcMode() }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Key3D("Temp −", Modifier.weight(1f)) { vm.adjustAcTemp(-1) }
            Column(
                modifier = Modifier
                    .weight(0.8f)
                    .background(PanelElevated, RoundedCornerShape(16.dp))
                    .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                    .padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Target", color = TextDim, fontSize = 11.sp)
                Text("${vm.acTempC}°C", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
            Key3D("Temp +", Modifier.weight(1f)) { vm.adjustAcTemp(1) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D(
                label = "Fan: ${vm.acFanSpeed.label}",
                modifier = Modifier.weight(1f)
            ) { vm.cycleAcFanSpeed() }
            Key3D("Swing", Modifier.weight(1f)) { vm.sendIrAction(IrAction.AC_SWING) }
            Key3D("Timer", Modifier.weight(1f)) { vm.sendIrAction(IrAction.AC_TIMER) }
        }
    }
}

@Composable
private fun FanIrPanel(vm: RemoteViewModel) {
    val cardShape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, cardShape)
            .border(1.dp, BorderSubtle, cardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D("Power", Modifier.weight(1f), base = Danger) { vm.sendIrAction(IrAction.FAN_POWER) }
            Key3D("Speed", Modifier.weight(1f), base = Accent) { vm.sendIrAction(IrAction.FAN_SPEED) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D("Oscillate", Modifier.weight(1f)) { vm.sendIrAction(IrAction.FAN_OSCILLATE) }
            Key3D("Mode", Modifier.weight(1f)) { vm.sendIrAction(IrAction.FAN_MODE) }
            Key3D("Timer", Modifier.weight(1f)) { vm.sendIrAction(IrAction.FAN_TIMER) }
        }
    }
}

@Composable
private fun AudioIrPanel(vm: RemoteViewModel) {
    val cardShape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Panel, cardShape)
            .border(1.dp, BorderSubtle, cardShape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D("Power", Modifier.weight(1f), base = Danger) { vm.sendIrAction(IrAction.POWER) }
            Key3D("Mute", Modifier.weight(1f)) { vm.sendIrAction(IrAction.MUTE) }
            Key3D("Source", Modifier.weight(1f)) { vm.sendIrAction(IrAction.SOURCE) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D("Vol −", Modifier.weight(1f)) { vm.sendIrAction(IrAction.VOL_DOWN) }
            Key3D("Vol +", Modifier.weight(1f), base = Accent) { vm.sendIrAction(IrAction.VOL_UP) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Key3D("<<", Modifier.weight(1f), faceHeight = 46.dp) { vm.sendIrAction(IrAction.REWIND) }
            Key3D("Play", Modifier.weight(1f), faceHeight = 46.dp, fontSize = 14.sp) {
                vm.sendIrAction(IrAction.PLAY)
            }
            Key3D("Pause", Modifier.weight(1f), faceHeight = 46.dp, fontSize = 14.sp) {
                vm.sendIrAction(IrAction.PAUSE)
            }
            Key3D(">>", Modifier.weight(1f), faceHeight = 46.dp) { vm.sendIrAction(IrAction.FAST_FORWARD) }
        }
    }
}

@Composable
private fun SetTopBoxIrPanel(vm: RemoteViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Key3D("Power", Modifier.weight(1f), base = Danger) { vm.sendIrAction(IrAction.POWER) }
            Key3D("Mute", Modifier.weight(1f)) { vm.sendIrAction(IrAction.MUTE) }
            Key3D("Info", Modifier.weight(1f)) { vm.sendIrAction(IrAction.INFO) }
        }

        val dpadShape = RoundedCornerShape(32.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Panel, dpadShape)
                .border(1.dp, BorderSubtle, dpadShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(modifier = Modifier.weight(1f))
                Key3D("▲", Modifier.weight(1f), faceHeight = 62.dp, fontSize = 22.sp) {
                    vm.sendIrAction(IrAction.UP)
                }
                Spacer(modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Key3D("◀", Modifier.weight(1f), faceHeight = 62.dp, fontSize = 22.sp) {
                    vm.sendIrAction(IrAction.LEFT)
                }
                Key3D(
                    "OK",
                    Modifier.weight(1f),
                    base = Accent,
                    faceHeight = 62.dp,
                    shape = RoundedCornerShape(31.dp),
                    fontSize = 20.sp
                ) { vm.sendIrAction(IrAction.OK) }
                Key3D("▶", Modifier.weight(1f), faceHeight = 62.dp, fontSize = 22.sp) {
                    vm.sendIrAction(IrAction.RIGHT)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Spacer(modifier = Modifier.weight(1f))
                Key3D("▼", Modifier.weight(1f), faceHeight = 62.dp, fontSize = 22.sp) {
                    vm.sendIrAction(IrAction.DOWN)
                }
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val rockerShape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .background(Panel, rockerShape)
                    .border(1.dp, BorderSubtle, rockerShape)
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Key3D("+", Modifier.fillMaxWidth(), faceHeight = 52.dp, fontSize = 24.sp) {
                    vm.sendIrAction(IrAction.VOL_UP)
                }
                Text("Volume", color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Key3D("−", Modifier.fillMaxWidth(), faceHeight = 52.dp, fontSize = 24.sp) {
                    vm.sendIrAction(IrAction.VOL_DOWN)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Key3D("Menu", Modifier.fillMaxWidth(), faceHeight = 46.dp, fontSize = 14.sp) {
                    vm.sendIrAction(IrAction.MENU)
                }
                Key3D("Back", Modifier.fillMaxWidth(), faceHeight = 46.dp, fontSize = 14.sp) {
                    vm.sendIrAction(IrAction.BACK)
                }
                Key3D("Home", Modifier.fillMaxWidth(), faceHeight = 46.dp, fontSize = 14.sp) {
                    vm.sendIrAction(IrAction.HOME)
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .background(Panel, rockerShape)
                    .border(1.dp, BorderSubtle, rockerShape)
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Key3D("+", Modifier.fillMaxWidth(), faceHeight = 52.dp, fontSize = 24.sp) {
                    vm.sendIrAction(IrAction.CH_UP)
                }
                Text("Channel", color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Key3D("−", Modifier.fillMaxWidth(), faceHeight = 52.dp, fontSize = 24.sp) {
                    vm.sendIrAction(IrAction.CH_DOWN)
                }
            }
        }
    }
}
