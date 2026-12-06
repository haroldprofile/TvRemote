package com.harold.tvremote

/** TV brands the app can control. [appFieldLabel] names the app registry field for that brand. */
enum class Brand(val label: String, val appFieldLabel: String) {
    SAMSUNG("Samsung", "App ID"),
    TCL_GOOGLE_TV("TCL Google TV", "Package name or link")
}
