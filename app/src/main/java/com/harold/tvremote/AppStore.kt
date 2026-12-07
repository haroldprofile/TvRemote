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

    var connectionMode: ConnectionMode
        get() = resolveConnectionMode(
            prefs.getString("connection_mode", null),
            prefs.getBoolean("bt_mode", false)
        )
        set(value) {
            prefs.edit()
                .putString("connection_mode", value.name)
                .putBoolean("bt_mode", value == ConnectionMode.BLUETOOTH)
                .apply()
        }

    var bluetoothMode: Boolean
        get() = connectionMode == ConnectionMode.BLUETOOTH
        set(value) {
            connectionMode = if (value) ConnectionMode.BLUETOOTH else ConnectionMode.WIFI
        }

    var themeMode: ThemeMode
        get() = ThemeMode.values().firstOrNull { it.name == prefs.getString("theme_mode", null) }
            ?: ThemeMode.SYSTEM
        set(value) {
            prefs.edit().putString("theme_mode", value.name).apply()
        }

    var irCategory: ApplianceCategory
        get() = ApplianceCategory.values().firstOrNull { it.name == prefs.getString("ir_category", null) }
            ?: ApplianceCategory.TV
        set(value) {
            prefs.edit().putString("ir_category", value.name).apply()
        }

    fun irProfileFor(category: ApplianceCategory): String? =
        prefs.getString("ir_profile_${category.name}", null)

    fun saveIrProfile(category: ApplianceCategory, profileId: String) {
        prefs.edit().putString("ir_profile_${category.name}", profileId).apply()
    }

    var btAddress: String
        get() = prefs.getString("bt_address", "") ?: ""
        set(value) {
            prefs.edit().putString("bt_address", value).apply()
        }

    var btMouse: Boolean
        get() = prefs.getBoolean("bt_mouse", false)
        set(value) {
            prefs.edit().putBoolean("bt_mouse", value).apply()
        }

    var brand: Brand
        get() = Brand.values().firstOrNull { it.name == prefs.getString("brand", null) } ?: Brand.SAMSUNG
        set(value) {
            prefs.edit().putString("brand", value.name).apply()
        }

    // Samsung keeps its old key so existing pairings survive. Google TV stores the client certificate here.
    private fun tokenKey(brand: Brand, ip: String) =
        if (brand == Brand.SAMSUNG) "token_$ip" else "token_${brand.name}_$ip"

    fun tokenFor(brand: Brand, ip: String): String? = prefs.getString(tokenKey(brand, ip), null)

    fun saveToken(brand: Brand, ip: String, token: String) {
        prefs.edit().putString(tokenKey(brand, ip), token).apply()
    }

    fun forgetToken(brand: Brand, ip: String) {
        prefs.edit().remove(tokenKey(brand, ip)).apply()
    }

    // Apps are kept per brand and per TV address. Samsung falls back to the old single list.
    private fun appsKey(brand: Brand, ip: String) = "apps_${brand.name}_$ip"

    fun loadApps(brand: Brand, ip: String): List<TvApp> {
        val raw = prefs.getString(appsKey(brand, ip), null)
            ?: (if (brand == Brand.SAMSUNG) prefs.getString("apps", null) else null)
            ?: return defaultApps(brand)
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map {
                val o = array.getJSONObject(it)
                TvApp(o.getString("name"), o.getString("id"))
            }
        } catch (e: Exception) {
            defaultApps(brand)
        }
    }

    fun saveApps(brand: Brand, ip: String, list: List<TvApp>) {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("name", it.name).put("id", it.id)) }
        prefs.edit().putString(appsKey(brand, ip), array.toString()).apply()
    }

    companion object {
        fun resolveConnectionMode(storedMode: String?, legacyBtMode: Boolean): ConnectionMode =
            ConnectionMode.values().firstOrNull { it.name == storedMode }
                ?: if (legacyBtMode) ConnectionMode.BLUETOOTH else ConnectionMode.WIFI

        fun defaultApps(brand: Brand): List<TvApp> = when (brand.protocol) {
            BrandProtocol.SAMSUNG_TIZEN -> listOf(
                TvApp("YouTube", "111299001912"),
                TvApp("Netflix", "3201907018807")
            )
            BrandProtocol.ANDROID_TV_V2 -> listOf(
                TvApp("YouTube", "com.google.android.youtube.tv"),
                TvApp("Netflix", "com.netflix.ninja")
            )
            BrandProtocol.IR_ONLY -> emptyList()
        }
    }
}
