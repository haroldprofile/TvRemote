package com.harold.tvremote

import android.util.Base64
import okhttp3.*
import org.json.JSONObject

class SamsungTvClient(private val ip: String) {

    private val client = OkHttpClient()
    private var socket: WebSocket? = null

    var token: String? = null
    var onStatus: ((String) -> Unit)? = null
    var onApps: ((String) -> Unit)? = null

    fun connect() {
        val name = Base64.encodeToString(
            "HaroldRemote".toByteArray(), Base64.NO_WRAP
        )
        val tokenPart = if (token != null) "&token=$token" else ""
        val url = "ws://$ip:8001/api/v2/channels/samsung.remote.control" +
            "?name=$name$tokenPart"

        val request = Request.Builder().url(url).build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                onStatus?.invoke("Connected")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val json = JSONObject(text)
                val event = json.optString("event")

                if (event == "ms.channel.connect") {
                    val data = json.optJSONObject("data")
                    token = data?.optString("token")
                        ?.takeIf { it.isNotEmpty() } ?: token
                    onStatus?.invoke("Paired")
                }

                if (event == "ed.installedApp.get") {
                    val list = json.optJSONObject("data")?.optJSONArray("data")
                    val sb = StringBuilder()
                    if (list != null) {
                        for (i in 0 until list.length()) {
                            val a = list.getJSONObject(i)
                            sb.append(a.optString("name"))
                                .append(": ")
                                .append(a.optString("appId"))
                                .append("\n")
                        }
                    }
                    onApps?.invoke(sb.toString())
                }
            }

            override fun onFailure(
                webSocket: WebSocket, t: Throwable, response: Response?
            ) {
                onStatus?.invoke("Failed: ${t.message}")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                onStatus?.invoke("Disconnected")
            }
        })
    }

    fun sendKey(key: String) {
        val msg = JSONObject().apply {
            put("method", "ms.remote.control")
            put("params", JSONObject().apply {
                put("Cmd", "Click")
                put("DataOfCmd", key)
                put("Option", "false")
                put("TypeOfRemote", "SendRemoteKey")
            })
        }
        socket?.send(msg.toString())
    }

    fun launchApp(appId: String) {
        val msg = JSONObject().apply {
            put("method", "ms.channel.emit")
            put("params", JSONObject().apply {
                put("event", "ed.apps.launch")
                put("to", "host")
                put("data", JSONObject().apply {
                    put("action_type", "DEEP_LINK")
                    put("appId", appId)
                })
            })
        }
        socket?.send(msg.toString())
    }

    fun listApps() {
        val msg = JSONObject().apply {
            put("method", "ms.channel.emit")
            put("params", JSONObject().apply {
                put("event", "ed.installedApp.get")
                put("to", "host")
            })
        }
        socket?.send(msg.toString())
    }

    fun disconnect() {
        socket?.close(1000, null)
    }
}
