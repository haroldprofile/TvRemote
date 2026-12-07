package com.harold.tvremote

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import kotlin.concurrent.thread

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx: Application = application
    private val store = AppStore(application)
    private var client: TvController? = null

    var ip by mutableStateOf(store.ip)
        private set
    var status by mutableStateOf("Not connected")
        private set
    val apps = mutableStateListOf<TvApp>()
    var tvApps by mutableStateOf<List<TvApp>>(emptyList())
        private set
    var tvAppsMessage by mutableStateOf("")
        private set
    var updateInfo by mutableStateOf<UpdateInfo?>(null)
        private set
    var updateText by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    var brand by mutableStateOf(store.brand)
        private set
    var showPairing by mutableStateOf(false)
        private set
    var bluetoothMode by mutableStateOf(store.bluetoothMode)
        private set
    var btAddress by mutableStateOf(store.btAddress)
        private set
    var btMouse by mutableStateOf(store.btMouse)
        private set
    var pairingError by mutableStateOf("")
        private set

    /** Shown when the connected TV cannot do what was asked. Cleared by the next action that works. */
    var notice by mutableStateOf("")
        private set

    val connected: Boolean get() = status == "Paired"

    init {
        apps.addAll(store.loadApps(brand, ip.trim()))
        if (if (bluetoothMode) btAddress.isNotBlank() else ip.isNotBlank()) connect()
        checkUpdate()
    }

    // ---- connection ----

    fun updateIp(value: String) {
        ip = value
        store.ip = value
        reloadApps()
    }

    private fun reloadApps() {
        apps.clear()
        apps.addAll(store.loadApps(brand, ip.trim()))
        tvApps = emptyList()
        tvAppsMessage = ""
    }

    // ---- network scan ----

    private val scanner = TvScanner(application)
    val found = mutableStateListOf<FoundTv>()
    var scanning by mutableStateOf(false)
        private set
    var scanMessage by mutableStateOf("")
        private set

    fun scan() {
        found.clear()
        scanning = true
        scanMessage = "Looking for ${brand.label} TVs..."
        scanner.start(brand, 8, onFound = { tv ->
            if (found.none { it.host == tv.host }) found.add(tv)
            if (ip.isBlank()) updateIp(tv.host)
        }, onDone = { error ->
            scanning = false
            scanMessage = error
                ?: if (found.isEmpty()) "No ${brand.label} TV found. Check that the phone and TV share the Wi-Fi."
                else "Tap a TV to use its address."
        })
    }

    fun connect() {
        if (bluetoothMode) {
            connectBluetooth()
            return
        }
        notice = ""
        val address = ip.trim()
        if (address.isEmpty()) {
            status = "Enter the TV address in Settings"
            return
        }
        client?.close()
        status = "Connecting..."
        val b = brand
        val c = BrandRegistry.controllerFor(b, address, store.tokenFor(b, address))
        if (c == null) {
            client = null
            showPairing = false
            status = "IR mode required"
            notice = "${b.label} uses IR Blaster mode. Switch Connection mode to IR Blaster (or choose Android / Google TV for Android models)."
            return
        }
        showPairing = false
        c.onStatus = {
            status = it
            if (it == "Paired") showPairing = false
        }
        c.onToken = { store.saveToken(b, address, it) }
        (c as? PairingCapable)?.onPairingNeeded = { showPairing = true }
        c.onApps = { list ->
            tvApps = list
            tvAppsMessage = if (list.isEmpty()) "The TV did not return any apps." else ""
        }
        client = c
        c.connect()
    }

    fun selectMode(bluetooth: Boolean) {
        if (bluetooth == bluetoothMode) return
        disconnect()
        bluetoothMode = bluetooth
        store.bluetoothMode = bluetooth
        notice = ""
    }

    fun selectBluetoothDevice(address: String) {
        btAddress = address
        store.btAddress = address
    }

    fun setBluetoothMouse(on: Boolean) {
        btMouse = on
        store.btMouse = on
    }

    private fun connectBluetooth() {
        client?.close()
        client = null
        val problem = BluetoothSupport.problem(ctx)
        if (problem != null) {
            status = problem
            return
        }
        if (btAddress.isBlank()) {
            status = "Choose the TV in the Bluetooth list in Settings"
            return
        }
        status = "Connecting..."
        notice = "Bluetooth mode cannot launch or list apps, and Power or Source may not work."
        val c = BluetoothHidController(ctx, btAddress, btMouse)
        c.onStatus = { status = it }
        client = c
        c.connect()
    }

    fun selectBrand(value: Brand) {
        if (value == brand) return
        disconnect()
        brand = value
        store.brand = value
        found.clear()
        scanMessage = ""
        reloadApps()
    }

    fun submitPairingCode(code: String) {
        pairingError = (client as? PairingCapable)?.submitPairingCode(code) ?: ""
    }

    fun cancelPairing() {
        showPairing = false
        pairingError = ""
        disconnect()
    }

    fun disconnect() {
        client?.close()
        client = null
        status = "Not connected"
    }

    // ---- remote actions ----

    private fun report(result: SendResult?) {
        notice = (result as? SendResult.NotSupported)?.message ?: ""
    }

    fun key(key: RemoteKey) = report(client?.sendKey(key))

    fun sendText(text: String) = report(client?.sendText(text))

    fun moveCursor(dx: Int, dy: Int) = report(client?.moveCursor(dx, dy))

    fun launch(app: TvApp) = report(client?.launchApp(app.id))

    // ---- registered apps ----

    fun addApp(name: String, id: String) {
        val n = name.trim()
        val i = id.trim()
        if (n.isEmpty() || i.isEmpty()) return
        apps.removeAll { it.id == i }
        apps.add(TvApp(n, i))
        store.saveApps(brand, ip.trim(), apps.toList())
    }

    fun removeApp(app: TvApp) {
        apps.remove(app)
        store.saveApps(brand, ip.trim(), apps.toList())
    }

    fun listAppsOnTv() {
        val c = client
        if (c == null) {
            tvAppsMessage = "Connect to the TV first."
        } else {
            when (val r = c.listApps()) {
                is SendResult.NotSupported -> tvAppsMessage = r.message
                SendResult.Ok -> tvAppsMessage = "Asking the TV..."
            }
        }
    }

    // ---- updates ----

    fun currentVersion(): String = try {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "0"
    } catch (e: Exception) {
        "0"
    }

    fun checkUpdate() {
        busy = true
        updateText = "Checking for updates..."
        thread {
            try {
                val info = Updater.fetchLatest()
                val current = currentVersion()
                if (info == null) {
                    updateInfo = null
                    updateText = "No release found. The repository must be public."
                } else if (Updater.isNewer(info.version, current)) {
                    updateInfo = info
                    updateText = "Version ${info.version} is available. You have $current."
                } else {
                    updateInfo = null
                    updateText = "You are up to date ($current)."
                }
            } catch (e: Exception) {
                updateText = "Could not check: ${e.message}"
            }
            busy = false
        }
    }

    fun installUpdate() {
        val info = updateInfo ?: return
        busy = true
        updateText = "Downloading ${info.version}..."
        thread {
            try {
                val file = Updater.download(ctx, info.apkUrl)
                val started = Updater.install(ctx, file)
                updateText = if (started) {
                    "Opening the installer..."
                } else {
                    "Allow installs from TV Remote in the screen that opened, then tap install again."
                }
            } catch (e: Exception) {
                updateText = "Update failed: ${e.message}"
            }
            busy = false
        }
    }

    override fun onCleared() {
        scanner.stop()
        client?.close()
    }
}
