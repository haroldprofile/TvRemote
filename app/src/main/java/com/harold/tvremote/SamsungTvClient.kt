package com.harold.tvremote

import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class SamsungTvClient(private val ip: String, savedToken: String?) {

    var onStatus: ((String) -> Unit)? = null
    var onToken: ((String) -> Unit)? = null
    var onApps: ((List<TvApp>) -> Unit)? = null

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

    fun connect() {
        closedByUser = false
        open(secure = true)
    }

    private fun open(secure: Boolean) {
        val name = Base64.encodeToString("TvRemote".toByteArray(), Base64.NO_WRAP)
        val tokenPart = token?.let { "&token=$it" } ?: ""
        val path = "/api/v2/channels/samsung.remote.control?name=$name$tokenPart"
        val url = if (secure) "wss://$ip:8002$path" else "ws://$ip:8001$path"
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

    fun sendKey(key: String) {
        send(remote(JSONObject().apply {
            put("Cmd", "Click")
            put("DataOfCmd", key)
            put("Option", "false")
            put("TypeOfRemote", "SendRemoteKey")
        }))
    }

    fun sendText(text: String) {
        val encoded = Base64.encodeToString(text.toByteArray(), Base64.NO_WRAP)
        send(remote(JSONObject().apply {
            put("Cmd", encoded)
            put("DataOfCmd", "base64")
            put("TypeOfRemote", "SendInputString")
        }))
    }

    fun moveCursor(dx: Int, dy: Int) {
        send(remote(JSONObject().apply {
            put("Cmd", "Move")
            put("Position", JSONObject().apply {
                put("x", dx)
                put("y", dy)
                put("Time", "0")
            })
            put("TypeOfRemote", "ProcessMouseDevice")
        }))
    }

    fun launchApp(appId: String) {
        send(JSONObject().apply {
            put("method", "ms.channel.emit")
            put("params", JSONObject().apply {
                put("event", "ed.apps.launch")
                put("to", "host")
                put("data", JSONObject().apply {
                    put("action_type", "DEEP_LINK")
                    put("appId", appId)
                })
            })
        })
    }

    fun listApps() {
        send(JSONObject().apply {
            put("method", "ms.channel.emit")
            put("params", JSONObject().apply {
                put("event", "ed.installedApp.get")
                put("to", "host")
            })
        })
    }

    fun close() {
        closedByUser = true
        socket?.close(1000, null)
    }
}
