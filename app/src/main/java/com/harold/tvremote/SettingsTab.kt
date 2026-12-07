package com.harold.tvremote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ConnectionMode.values().forEach { mode ->
                    Key3D(
                        label = mode.label,
                        modifier = Modifier.weight(1f),
                        base = if (vm.connectionMode == mode) Accent else KeyBase,
                        faceHeight = 46.dp,
                        fontSize = 13.sp
                    ) {
                        vm.selectMode(mode)
                    }
                }
            }
            Text(
                when (vm.connectionMode) {
                    ConnectionMode.WIFI -> "Wi-Fi is the main mode and supports every feature."
                    ConnectionMode.BLUETOOTH -> "Backup mode for when the phone and TV share no Wi-Fi."
                    ConnectionMode.IR -> "Uses the phone's built-in IR emitter for TVs and household appliances."
                },
                color = TextDim,
                fontSize = 13.sp
            )
        }

        when (vm.connectionMode) {
            ConnectionMode.WIFI -> WifiSections(vm)
            ConnectionMode.BLUETOOTH -> BluetoothSection(vm)
            ConnectionMode.IR -> IrSections(vm)
        }

        SectionCard("Appearance") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeMode.values().forEach { mode ->
                    Key3D(
                        label = mode.label,
                        modifier = Modifier.weight(1f),
                        base = if (vm.themeMode == mode) Accent else KeyBase,
                        faceHeight = 46.dp,
                        fontSize = 14.sp
                    ) {
                        vm.selectThemeMode(mode)
                    }
                }
            }
            Text(
                "System follows your device dark or light theme automatically.",
                color = TextDim,
                fontSize = 13.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        "Auto-rotate 180° for IR dongle",
                        color = TextMain,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Flips the app upside down when a USB OTG or audio-jack IR blaster is plugged in.",
                        color = TextDim,
                        fontSize = 12.sp
                    )
                }
                Switch(
                    checked = vm.autoRotateOnIrDongle,
                    onCheckedChange = { vm.setAutoRotateOnIrDongle(it) }
                )
            }
        }

        SectionCard("Updates") {
            Text("Installed version: ${vm.currentVersion()}", color = TextMain)
            Text(
                vm.updateText.ifEmpty { "Tap the button to look for a new release." },
                color = TextDim,
                fontSize = 13.sp
            )
            AnimatedVisibility(visible = vm.busy) {
                UpdateProgressIndicator(vm.updateText)
            }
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

        SectionCard("About") {
            Text("TV Remote", color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Version ${vm.currentVersion()}", color = TextDim, fontSize = 13.sp)
            Text(
                "Developer: Harold Trinidad",
                color = Accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Control Samsung Tizen and Android / Google TVs over Wi-Fi, pair as a Bluetooth HID remote, and operate TVs and home appliances via IR blaster.",
                color = TextDim,
                fontSize = 13.sp
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
fun UpdateProgressIndicator(updateText: String) {
    val transition = rememberInfiniteTransition(label = "updateProgress")
    val sweep by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "updateSweep"
    )
    val ringAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "updateRing"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "updatePulse"
    )
    val bounce by transition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 550, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "updateBounce"
    )
    val trackColor = KeyBase
    val fillColor = Accent.copy(alpha = pulse)
    val dimColor = TextDim
    val activeStep = when {
        updateText.contains("installer", ignoreCase = true) ||
            updateText.contains("allow installs", ignoreCase = true) -> 2
        updateText.startsWith("Downloading", ignoreCase = true) -> 1
        else -> 0
    }
    val phaseText = when (activeStep) {
        2 -> "Preparing package installer..."
        1 -> "Downloading update APK..."
        else -> "Checking GitHub releases..."
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PanelElevated, RoundedCornerShape(14.dp))
            .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Canvas(modifier = Modifier.size(30.dp)) {
                val strokeWidth = 3.dp.toPx()
                drawCircle(
                    color = trackColor,
                    style = Stroke(width = strokeWidth)
                )
                drawArc(
                    color = fillColor,
                    startAngle = ringAngle - 90f,
                    sweepAngle = 110f,
                    useCenter = false,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
                // Gently bouncing download arrow inside the spinning ring.
                val cx = size.width / 2f
                val cy = size.height / 2f + bounce * 1.5f
                val shaftTop = cy - size.height * 0.16f
                val shaftBottom = cy + size.height * 0.14f
                drawLine(
                    color = fillColor,
                    start = Offset(cx, shaftTop),
                    end = Offset(cx, shaftBottom),
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                val arrow = Path().apply {
                    moveTo(cx - size.width * 0.14f, cy + size.height * 0.03f)
                    lineTo(cx, shaftBottom + size.height * 0.04f)
                    lineTo(cx + size.width * 0.14f, cy + size.height * 0.03f)
                }
                drawPath(
                    path = arrow,
                    color = fillColor,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(phaseText, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (updateText.isNotBlank()) {
                    Text(updateText, color = dimColor, fontSize = 11.sp)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Check", "Download", "Install").forEachIndexed { idx, label ->
                val active = idx == activeStep
                val done = idx < activeStep
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .background(
                            when {
                                active -> Accent.copy(alpha = 0.25f)
                                done -> Good.copy(alpha = 0.18f)
                                else -> trackColor.copy(alpha = 0.55f)
                            },
                            RoundedCornerShape(8.dp)
                        )
                        .border(
                            1.dp,
                            when {
                                active -> Accent
                                done -> Good
                                else -> BorderSubtle
                            },
                            RoundedCornerShape(8.dp)
                        )
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active || done) TextMain else dimColor,
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
        ) {
            drawRoundRect(
                color = trackColor,
                size = size,
                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
            )
            val barWidth = size.width * 0.36f
            val travelWidth = size.width + barWidth
            val startX = (sweep * travelWidth) - barWidth
            drawRoundRect(
                color = fillColor,
                topLeft = Offset(startX, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
            )
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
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

@Composable
private fun IrSections(vm: RemoteViewModel) {
    var showBuilder by remember { mutableStateOf(false) }
    var editingCustomRemote by remember { mutableStateOf<CustomIrRemote?>(null) }

    if (showBuilder) {
        IrReplicateDialog(
            vm = vm,
            onDismiss = {
                showBuilder = false
                editingCustomRemote = null
            },
            initialRemote = editingCustomRemote
        )
    }

    SectionCard("IR blaster") {
        val bannerShape = RoundedCornerShape(14.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelElevated, bannerShape)
                .border(1.dp, BorderSubtle, bannerShape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(if (vm.hasIrHardware) Good else Danger, CircleShape)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when {
                    vm.hasBuiltInIr -> "Built-in IR emitter ready"
                    vm.usbIrDiagnostics.attached && vm.usbIrDiagnostics.hasPermission -> "USB OTG IR blaster ready"
                    vm.usbIrDiagnostics.attached -> "USB OTG IR dongle detected (tap Connect USB IR)"
                    else -> "No built-in or USB IR blaster detected"
                },
                color = when {
                    vm.hasBuiltInIr || (vm.usbIrDiagnostics.attached && vm.usbIrDiagnostics.hasPermission) -> Good
                    vm.usbIrDiagnostics.attached -> Warn
                    else -> Danger
                },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        val dongle = vm.irDongleState
        val usbDiag = vm.usbIrDiagnostics
        val dongleKindLabel = when (dongle.kind) {
            IrDongleKind.USB_OTG -> "USB OTG"
            IrDongleKind.AUDIO_JACK -> "Audio jack"
            IrDongleKind.NONE -> ""
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelElevated, bannerShape)
                .border(1.dp, BorderSubtle, bannerShape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(if (dongle.attached) Accent else TextDim, CircleShape)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (dongle.attached) {
                        val idSuffix = if (usbDiag.attached && usbDiag.vendorIdHex.isNotEmpty()) {
                            " (${usbDiag.vendorIdHex}:${usbDiag.productIdHex})"
                        } else ""
                        "$dongleKindLabel IR dongle: ${dongle.deviceName}$idSuffix"
                    } else {
                        "No external IR dongle detected"
                    },
                    color = if (dongle.attached) TextMain else TextDim,
                    fontSize = 13.sp,
                    fontWeight = if (dongle.attached) FontWeight.SemiBold else FontWeight.Normal
                )
            }
            if (usbDiag.attached) {
                Text(
                    text = usbDiag.statusText,
                    color = if (usbDiag.hasPermission) TextDim else Warn,
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Key3D(
                        label = if (vm.usbIrBusy) "Checking..." else if (usbDiag.hasPermission) "Test USB handshake" else "Connect USB IR",
                        modifier = Modifier.weight(1f),
                        base = Accent,
                        faceHeight = 42.dp,
                        fontSize = 13.sp
                    ) { vm.connectUsbIrDongle() }
                    Key3D(
                        label = "Test IR power",
                        modifier = Modifier.weight(1f),
                        faceHeight = 42.dp,
                        fontSize = 13.sp
                    ) { vm.testUsbIrPower() }
                }
            }
        }

        Text("1. Choose appliance category", color = TextMain, fontWeight = FontWeight.SemiBold)
        ApplianceCategory.values().toList().chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { category ->
                    Key3D(
                        label = category.label,
                        modifier = Modifier.weight(1f),
                        base = if (vm.irCategory == category) Accent else KeyBase,
                        faceHeight = 46.dp,
                        fontSize = 13.sp
                    ) { vm.selectIrCategory(category) }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }

        var brandSearch by remember(vm.irCategory) { mutableStateOf("") }
        val brandGroups = IrDatabase.brandGroupsFor(vm.irCategory)
        val selectedGroupName = IrDatabase.brandGroupName(vm.irProfile.brand)
        val filteredGroups = brandGroups.filter { (groupName, _) ->
            brandSearch.isBlank() || groupName.contains(brandSearch.trim(), ignoreCase = true)
        }
        val activeBrandTemplates = brandGroups
            .firstOrNull { it.first == selectedGroupName }
            ?.second
            ?.takeIf { it.size > 1 }
            ?: IrDatabase.profilesFor(vm.irCategory)
        val templateIdx = activeBrandTemplates.indexOfFirst { it.id == vm.irProfile.id }.coerceAtLeast(0)

        Text("2. Select brand (${brandGroups.size} available)", color = TextMain, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = brandSearch,
            onValueChange = { brandSearch = it },
            label = { Text("Search brand (e.g. TCL, Koppel, Asahi, Cignal)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (filteredGroups.isEmpty()) {
            Text("No matching brand in ${vm.irCategory.label}.", color = TextDim, fontSize = 13.sp)
        } else {
            filteredGroups.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (groupName, templates) ->
                        val isSelected = groupName == selectedGroupName
                        val label = if (templates.size > 1) "$groupName (${templates.size})" else groupName
                        Key3D(
                            label = label,
                            modifier = Modifier.weight(1f),
                            base = if (isSelected) Accent else KeyBase,
                            faceHeight = 46.dp,
                            fontSize = 13.sp
                        ) { vm.selectIrProfile(templates.first()) }
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        val secondaryTestAction = when (vm.irCategory) {
            ApplianceCategory.AIR_CONDITIONER -> IrAction.AC_SWING
            ApplianceCategory.FAN -> IrAction.FAN_SPEED
            else -> IrAction.VOL_UP
        }
        val primaryTestAction = when (vm.irCategory) {
            ApplianceCategory.FAN -> IrAction.FAN_POWER
            else -> IrAction.POWER
        }
        val scopeLabel = if (activeBrandTemplates.size == IrDatabase.profilesFor(vm.irCategory).size) {
            vm.irCategory.label
        } else {
            selectedGroupName
        }

        Text("3. Match remote template", color = TextMain, fontWeight = FontWeight.SemiBold)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelElevated, bannerShape)
                .border(1.dp, BorderSubtle, bannerShape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "$scopeLabel — Template ${templateIdx + 1} of ${activeBrandTemplates.size}",
                color = TextMain,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
            Text(
                text = "${vm.irProfile.brand} · ${vm.irProfile.description}. Aim at your device and tap a test button. If it does not respond, tap Try next.",
                color = TextDim,
                fontSize = 12.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Key3D(
                    label = "Test ${primaryTestAction.label}",
                    modifier = Modifier.weight(1f),
                    base = Danger,
                    faceHeight = 44.dp,
                    fontSize = 13.sp
                ) { vm.testIrMatcherAction(primaryTestAction) }
                Key3D(
                    label = "Test ${secondaryTestAction.label}",
                    modifier = Modifier.weight(1f),
                    base = Accent,
                    faceHeight = 44.dp,
                    fontSize = 13.sp
                ) { vm.testIrMatcherAction(secondaryTestAction) }
            }
            if (activeBrandTemplates.size > 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Key3D(
                        label = "Previous",
                        modifier = Modifier.weight(1f),
                        faceHeight = 40.dp,
                        fontSize = 13.sp
                    ) {
                        val prev = activeBrandTemplates[(templateIdx - 1 + activeBrandTemplates.size) % activeBrandTemplates.size]
                        vm.selectIrProfile(prev)
                    }
                    Key3D(
                        label = "No response — try next",
                        modifier = Modifier.weight(1.4f),
                        faceHeight = 40.dp,
                        fontSize = 13.sp
                    ) {
                        val next = activeBrandTemplates[(templateIdx + 1) % activeBrandTemplates.size]
                        vm.selectIrProfile(next)
                    }
                }
            }
        }
    }

    SectionCard("Custom & Replicated IR") {
        Text(
            "Build custom IR remotes, capture signals from compatible USB learning dongles, or import/export JSON definitions.",
            color = TextDim,
            fontSize = 13.sp
        )
        Key3D("Open IR Builder / Replicator", Modifier.fillMaxWidth(), base = Accent) {
            editingCustomRemote = null
            showBuilder = true
        }
        if (vm.customIrRemotes.isEmpty()) {
            Text("No custom IR remotes saved yet.", color = TextDim, fontSize = 13.sp)
        } else {
            vm.customIrRemotes.toList().forEach { remote ->
                val selected = vm.selectedCustomIrRemoteId == remote.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PanelElevated, RoundedCornerShape(14.dp))
                        .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(remote.name, color = TextMain, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text(
                            "${remote.applianceType} · ${remote.buttons.size} buttons · ${remote.columns} cols",
                            color = TextDim,
                            fontSize = 12.sp
                        )
                    }
                    Key3D(
                        label = if (selected) "Active" else "Use",
                        modifier = Modifier.width(68.dp),
                        base = if (selected) Accent else KeyBase,
                        faceHeight = 36.dp,
                        fontSize = 12.sp
                    ) {
                        vm.selectCustomIrRemote(if (selected) null else remote.id)
                        if (!selected && vm.connectionMode != ConnectionMode.IR) {
                            vm.selectMode(ConnectionMode.IR)
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Key3D(
                        label = "Edit",
                        modifier = Modifier.width(62.dp),
                        faceHeight = 36.dp,
                        fontSize = 12.sp
                    ) {
                        editingCustomRemote = remote
                        showBuilder = true
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Key3D(
                        label = "Del",
                        modifier = Modifier.width(56.dp),
                        base = Danger,
                        faceHeight = 36.dp,
                        fontSize = 12.sp
                    ) {
                        vm.deleteCustomIrRemote(remote.id)
                    }
                }
            }
        }
    }
}

@Composable
private fun WifiSections(vm: RemoteViewModel) {
    var name by remember { mutableStateOf("") }
    var id by remember { mutableStateOf("") }
    SectionCard("TV connection") {
        Text("TV brand", color = TextMain, fontWeight = FontWeight.SemiBold)
        BrandRegistry.allBrands().chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { b ->
                    Key3D(
                        b.label,
                        Modifier.weight(1f),
                        base = if (vm.brand == b) Accent else KeyBase,
                        faceHeight = 46.dp,
                        fontSize = 13.sp
                    ) { vm.selectBrand(b) }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }

        if (!vm.brand.supportsWifi) {
            Text(vm.brand.pairingHint, color = Warn, fontSize = 13.sp)
            Key3D("Switch to IR Blaster", Modifier.fillMaxWidth(), base = Accent) {
                vm.switchToIrForBrand(vm.brand)
            }
        } else {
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
            Text(vm.brand.pairingHint, color = TextDim, fontSize = 13.sp)
        }
    }

    if (vm.brand.supportsWifi) {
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
            if (vm.brand.protocol == BrandProtocol.ANDROID_TV_V2) {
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

        if (vm.brand.protocol == BrandProtocol.SAMSUNG_TIZEN) SectionCard("Apps installed on the TV") {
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
}
