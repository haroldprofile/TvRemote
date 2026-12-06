package com.harold.tvremote

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class TvApp(val name: String, val id: String)

/** Saves the TV address, pairing tokens and the list of registered apps on the phone. */
class AppStore(context: Context) {
    private val prefs = context.getSharedPreferences("tvremote", Context.MODE_PRIVATE)

    var ip: String
        get() = prefs.getString("ip", "") ?: ""
        set(value) {
            prefs.edit().putString("ip", value).apply()
        }

    fun tokenFor(ip: String): String? = prefs.getString("token_$ip", null)

    fun saveToken(ip: String, token: String) {
        prefs.edit().putString("token_$ip", token).apply()
    }

    fun loadApps(): List<TvApp> {
        val raw = prefs.getString("apps", null) ?: return defaultApps()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map {
                val o = array.getJSONObject(it)
                TvApp(o.getString("name"), o.getString("id"))
            }
        } catch (e: Exception) {
            defaultApps()
        }
    }

    fun saveApps(list: List<TvApp>) {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("name", it.name).put("id", it.id)) }
        prefs.edit().putString("apps", array.toString()).apply()
    }

    private fun defaultApps() = listOf(
        TvApp("YouTube", "111299001912"),
        TvApp("Netflix", "3201907018807")
    )
}
