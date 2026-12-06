package com.harold.tvremote

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** A fake Samsung TV: a local WebSocket server that records what the client sends. */
class SamsungFakeServerTest {
    private lateinit var server: MockWebServer
    private val received = LinkedBlockingQueue<JSONObject>()
    private val statuses = LinkedBlockingQueue<String>()
    private var client: SamsungTvClient? = null

    @Before
    fun startFakeTv() {
        server = MockWebServer()
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send("""{"event":"ms.channel.connect","data":{"token":"tok123"}}""")
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val json = JSONObject(text)
                received.add(json)
                if (json.optJSONObject("params")?.optString("event") == "ed.installedApp.get") {
                    webSocket.send(
                        """{"event":"ed.installedApp.get","data":{"data":[
                        {"appId":"b","name":"Zeta"},{"appId":"a","name":"Alpha"}]}}"""
                    )
                }
            }
        }))
        server.start()
    }

    @After
    fun stop() {
        client?.close()
        server.shutdown()
    }

    private fun connect(token: String? = null): SamsungTvClient {
        // The secure port is closed, so the client falls back to the plain port like it does on a real TV.
        val closedPort = ServerSocket(0).use { it.localPort }
        val c = SamsungTvClient("127.0.0.1", token, securePort = closedPort, plainPort = server.port)
        c.onStatus = { statuses.add(it) }
        client = c
        c.connect()
        assertTrue("never paired", waitFor("Paired"))
        return c
    }

    private fun waitFor(status: String): Boolean {
        while (true) {
            val s = statuses.poll(5, TimeUnit.SECONDS) ?: return false
            if (s == status) return true
        }
    }

    private fun next(): JSONObject = received.poll(5, TimeUnit.SECONDS)!!

    @Test
    fun pairsAndReportsToken() {
        var token: String? = null
        val c = SamsungTvClient("127.0.0.1", null, ServerSocket(0).use { it.localPort }, server.port)
        c.onToken = { token = it }
        c.onStatus = { statuses.add(it) }
        client = c
        c.connect()
        assertTrue(waitFor("Paired"))
        assertEquals("tok123", token)
        val path = server.takeRequest().path!!
        assertTrue(path, path.startsWith("/api/v2/channels/samsung.remote.control?name=VHZSZW1vdGU="))
    }

    @Test
    fun savedTokenIsSentInTheUrl() {
        connect("saved456")
        assertTrue(server.takeRequest().path!!.endsWith("&token=saved456"))
    }

    @Test
    fun keyMessage() {
        connect().sendKey(RemoteKey.VOL_UP)
        val p = next().getJSONObject("params")
        assertEquals("Click", p.getString("Cmd"))
        assertEquals("KEY_VOLUP", p.getString("DataOfCmd"))
        assertEquals("SendRemoteKey", p.getString("TypeOfRemote"))
    }

    @Test
    fun methodNameIsRemoteControl() {
        connect().sendKey(RemoteKey.HOME)
        assertEquals("ms.remote.control", next().getString("method"))
    }

    @Test
    fun textMessageIsBase64() {
        connect().sendText("hello")
        val p = next().getJSONObject("params")
        assertEquals("aGVsbG8=", p.getString("Cmd"))
        assertEquals("base64", p.getString("DataOfCmd"))
        assertEquals("SendInputString", p.getString("TypeOfRemote"))
    }

    @Test
    fun cursorMessage() {
        connect().moveCursor(3, -4)
        val p = next().getJSONObject("params")
        assertEquals("Move", p.getString("Cmd"))
        assertEquals(3, p.getJSONObject("Position").getInt("x"))
        assertEquals(-4, p.getJSONObject("Position").getInt("y"))
        assertEquals("ProcessMouseDevice", p.getString("TypeOfRemote"))
    }

    @Test
    fun launchMessage() {
        connect().launchApp("111299001912")
        val p = next().getJSONObject("params")
        assertEquals("ed.apps.launch", p.getString("event"))
        assertEquals("111299001912", p.getJSONObject("data").getString("appId"))
        assertEquals("DEEP_LINK", p.getJSONObject("data").getString("action_type"))
    }

    @Test
    fun listAppsSortsByName() {
        val c = connect()
        val apps = LinkedBlockingQueue<List<TvApp>>()
        c.onApps = { apps.add(it) }
        c.listApps()
        assertEquals("ed.installedApp.get", next().getJSONObject("params").getString("event"))
        val list = apps.poll(5, TimeUnit.SECONDS)
        assertNotNull(list)
        assertEquals(listOf("Alpha", "Zeta"), list!!.map { it.name })
    }
}
