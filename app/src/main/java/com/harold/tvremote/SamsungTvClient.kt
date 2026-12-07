package com.harold.tvremote

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class SamsungTvClient(
    private val ip: String,
    savedToken: String?,
    private val securePort: Int = 8002,
    private val plainPort: Int = 8001
) : TvController {

    override var onStatus: ((String) -> Unit)? = null
    override var onToken: ((String) -> Unit)? = null
    override var onApps: ((List<TvApp>) -> Unit)? = null
    override var onNotice: ((String) -> Unit)? = null

    companion object {
        fun samsungKey(key: RemoteKey): String = when (key) {
            RemoteKey.UP -> "KEY_UP"
            RemoteKey.DOWN -> "KEY_DOWN"
            RemoteKey.LEFT -> "KEY_LEFT"
            RemoteKey.RIGHT -> "KEY_RIGHT"
            RemoteKey.OK, RemoteKey.ENTER -> "KEY_ENTER"
            RemoteKey.BACK -> "KEY_RETURN"
            RemoteKey.HOME -> "KEY_HOME"
            RemoteKey.MENU -> "KEY_MENU"
            RemoteKey.POWER -> "KEY_POWER"
            RemoteKey.SOURCE -> "KEY_SOURCE"
            RemoteKey.VOL_UP -> "KEY_VOLUP"
            RemoteKey.VOL_DOWN -> "KEY_VOLDOWN"
            RemoteKey.MUTE -> "KEY_MUTE"
            RemoteKey.CH_UP -> "KEY_CHUP"
            RemoteKey.CH_DOWN -> "KEY_CHDOWN"
            RemoteKey.PLAY -> "KEY_PLAY"
            RemoteKey.PAUSE -> "KEY_PAUSE"
            RemoteKey.REWIND -> "KEY_REWIND"
            RemoteKey.FAST_FORWARD -> "KEY_FF"
            else -> "KEY_" + key.name.removePrefix("DIGIT_") // DIGIT_5 -> KEY_5
        }

        fun samsungShortcutKey(shortcut: TvShortcut): String? = when (shortcut) {
            TvShortcut.SETTINGS -> "KEY_TOOLS"
            TvShortcut.INFO -> "KEY_INFO"
            TvShortcut.GUIDE -> "KEY_GUIDE"
            TvShortcut.CAPTIONS -> "KEY_CAPTION"
            TvShortcut.SLEEP -> "KEY_SLEEP"
            TvShortcut.PICTURE_MODE -> "KEY_PMODE"
            TvShortcut.AUDIO_OUTPUT -> "KEY_SMODE"
            TvShortcut.WIFI, TvShortcut.BLUETOOTH -> null
        }
    }

    private var token: String? = savedToken
    private var socket: WebSocket? = null
    private var closedByUser = false
    private val http: OkHttpClient = buildClient()

    // Samsung TVs answer on port 8002 with a self-signed certificate, so certificate
    // checks are skipped for this client, which only ever talks to the TV on your Wi-Fi.
    private fun buildClient(): OkHttpClient {
        val trustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
        }
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())
        return OkHttpClient.Builder()
            .sslSocketFactory(context.socketFactory, trustAll)
            .hostnameVerifier { _, _ -> true }
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    override fun connect() {
        closedByUser = false
        open(secure = true)
    }

    private fun open(secure: Boolean) {
        val name = Base64.getEncoder().encodeToString("TvRemote".toByteArray())
        val tokenPart = token?.let { "&token=$it" } ?: ""
        val path = "/api/v2/channels/samsung.remote.control?name=$name$tokenPart"
        val url = if (secure) "wss://$ip:$securePort$path" else "ws://$ip:$plainPort$path"
        var opened = false

        socket = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened = true
                onStatus?.invoke("Waiting for the TV to allow this phone")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handle(text)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (closedByUser) return
                if (secure && !opened) {
                    open(secure = false)
                } else {
                    onStatus?.invoke("Failed: ${t.message}")
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!closedByUser) onStatus?.invoke("Disconnected")
            }
        })
    }

    private fun handle(text: String) {
        try {
            val json = JSONObject(text)
            when (json.optString("event")) {
                "ms.channel.connect" -> {
                    val t = json.optJSONObject("data")?.optString("token").orEmpty()
                    if (t.isNotEmpty()) {
                        token = t
                        onToken?.invoke(t)
                    }
                    onStatus?.invoke("Paired")
                }
                "ms.channel.unauthorized" -> onStatus?.invoke("TV denied the connection")
                "ed.installedApp.get" -> {
                    val list = json.optJSONObject("data")?.optJSONArray("data")
                    val found = mutableListOf<TvApp>()
                    if (list != null) {
                        for (i in 0 until list.length()) {
                            val a = list.getJSONObject(i)
                            val id = a.optString("appId")
                            if (id.isNotEmpty()) found.add(TvApp(a.optString("name", id), id))
                        }
                    }
                    onApps?.invoke(found.sortedBy { it.name.lowercase() })
                }
            }
        } catch (e: Exception) {
            // Ignore messages that are not JSON.
        }
    }

    private fun send(json: JSONObject) {
        socket?.send(json.toString())
    }

    private fun remote(params: JSONObject) = JSONObject().apply {
        put("method", "ms.remote.control")
        put("params", params)
    }

    override fun sendKey(key: RemoteKey): SendResult {
        send(remote(JSONObject().apply {
            put("Cmd", "Click")
            put("DataOfCmd", samsungKey(key))
            put("Option", "false")
            put("TypeOfRemote", "SendRemoteKey")
        }))
        return SendResult.Ok
    }

    override fun sendShortcut(shortcut: TvShortcut): SendResult {
        val keyName = samsungShortcutKey(shortcut)
            ?: return SendResult.NotSupported(
                "Samsung TV Wi-Fi control cannot open ${shortcut.label} directly. Use Settings or Menu on the TV instead."
            )
        send(remote(JSONObject().apply {
            put("Cmd", "Click")
            put("DataOfCmd", keyName)
            put("Option", "false")
            put("TypeOfRemote", "SendRemoteKey")
        }))
        return SendResult.Ok
    }

    override fun sendText(text: String): SendResult {
        val encoded = Base64.getEncoder().encodeToString(text.toByteArray())
        send(remote(JSONObject().apply {
            put("Cmd", encoded)
            put("DataOfCmd", "base64")
            put("TypeOfRemote", "SendInputString")
        }))
        return SendResult.Ok
    }

    override fun moveCursor(dx: Int, dy: Int): SendResult {
        send(remote(JSONObject().apply {
            put("Cmd", "Move")
            put("Position", JSONObject().apply {
                put("x", dx)
                put("y", dy)
                put("Time", "0")
            })
            put("TypeOfRemote", "ProcessMouseDevice")
        }))
        return SendResult.Ok
    }

    override fun launchApp(target: String): SendResult {
        send(JSONObject().apply {
            put("method", "ms.channel.emit")
            put("params", JSONObject().apply {
                put("event", "ed.apps.launch")
                put("to", "host")
                put("data", JSONObject().apply {
                    put("action_type", "DEEP_LINK")
                    put("appId", target)
                })
            })
        })
        return SendResult.Ok
    }

    override fun listApps(): SendResult {
        send(JSONObject().apply {
            put("method", "ms.channel.emit")
            put("params", JSONObject().apply {
                put("event", "ed.installedApp.get")
                put("to", "host")
            })
        })
        return SendResult.Ok
    }

    override fun close() {
        closedByUser = true
        socket?.close(1000, null)
    }
}
