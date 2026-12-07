package com.harold.tvremote

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val vm: RemoteViewModel = viewModel()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (vm.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            TvTheme(darkTheme = darkTheme) {
                val view = LocalView.current
                val statusBarColor = BgTop.toArgb()
                val navBarColor = Panel.toArgb()
                if (!view.isInEditMode) {
                    SideEffect {
                        val window = (view.context as? Activity)?.window
                        if (window != null) {
                            window.statusBarColor = statusBarColor
                            window.navigationBarColor = navBarColor
                            val controller = WindowCompat.getInsetsController(window, view)
                            controller.isAppearanceLightStatusBars = !darkTheme
                            controller.isAppearanceLightNavigationBars = !darkTheme
                        }
                    }
                }
                TvRemoteApp(vm)
            }
        }
    }
}

private val tabs = listOf(
    "🎛" to "Remote",
    "👆" to "Touchpad",
    "⌨" to "Keyboard",
    "⚙" to "Settings"
)

@Composable
fun TvRemoteApp(vm: RemoteViewModel = viewModel()) {
    var tab by rememberSaveable { mutableStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgTop, BgBottom)))
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                Column {
                    StatusBar(vm)
                    if (vm.notice.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 2.dp)
                                .background(PanelElevated, RoundedCornerShape(14.dp))
                                .border(1.dp, BorderSubtle, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = vm.notice,
                                color = Warn,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            },
            bottomBar = {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = BorderSubtle)
                    NavigationBar(containerColor = Panel) {
                        tabs.forEachIndexed { index, (icon, label) ->
                            NavigationBarItem(
                                selected = tab == index,
                                onClick = { tab = index },
                                icon = { Text(icon, fontSize = 20.sp) },
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Accent.copy(alpha = 0.28f),
                                    selectedTextColor = TextMain,
                                    unselectedTextColor = TextDim
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            if (vm.showPairing) PairingDialog(vm)
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                when (tab) {
                    0 -> RemoteTab(vm)
                    1 -> TouchpadTab(vm)
                    2 -> KeyboardTab(vm)
                    else -> SettingsTab(vm)
                }
            }
        }
    }
}

@Composable
fun PairingDialog(vm: RemoteViewModel) {
    var code by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { vm.cancelPairing() },
        containerColor = PanelElevated,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Pair with the TV", color = TextMain, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("Type the 6-character code now shown on the TV screen.", color = TextDim, fontSize = 14.sp)
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it.take(6).uppercase() },
                    singleLine = true,
                    label = { Text("Code") },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
                )
                if (vm.pairingError.isNotEmpty()) {
                    Text(
                        text = vm.pairingError,
                        color = Danger,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.submitPairingCode(code) }) {
                Text("Pair", color = Accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.cancelPairing() }) {
                Text("Cancel", color = TextDim)
            }
        }
    )
}

@Composable
fun StatusBar(vm: RemoteViewModel) {
    val dot = when {
        vm.connected -> Good
        vm.status.startsWith("Failed") ||
            vm.status.startsWith("TV denied") ||
            vm.status.startsWith("No IR") ||
            vm.status == "IR mode required" -> Danger
        else -> Warn
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("TV Remote", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.weight(1f))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Panel)
                .border(1.dp, BorderSubtle, RoundedCornerShape(50))
                .clickable { vm.connect() }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(10.dp).background(dot, CircleShape))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = vm.status,
                color = TextMain,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 190.dp)
            )
        }
    }
}
