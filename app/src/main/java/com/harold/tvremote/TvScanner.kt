package com.harold.tvremote

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper

data class FoundTv(val name: String, val host: String)

/** Looks for TVs on the Wi-Fi with mDNS. Stops itself after [seconds]. */
class TvScanner(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())
    private var listener: NsdManager.DiscoveryListener? = null
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    companion object {
        // Google TV: _androidtvremote2._tcp. Samsung publishes _samsungmsf._tcp. (not verified on a real TV).
        fun serviceType(brand: Brand): String? = BrandRegistry.serviceTypeFor(brand)
    }

    fun start(brand: Brand, seconds: Long, onFound: (FoundTv) -> Unit, onDone: (String?) -> Unit) {
        stop()
        val type = serviceType(brand)
        if (type == null) {
            onDone("${brand.label} does not support Wi-Fi discovery. Use IR Blaster mode.")
            return
        }
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceLost(info: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                main.post { onDone("Could not scan (error $errorCode).") }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post { pending.add(info); resolveNext(onFound) }
            }
        }
        listener = l
        try {
            nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l)
        } catch (e: Exception) {
            onDone("Could not scan: ${e.message}")
            return
        }
        main.postDelayed({ stop(); onDone(null) }, seconds * 1000)
    }

    // Android resolves one service at a time.
    @Suppress("DEPRECATION")
    private fun resolveNext(onFound: (FoundTv) -> Unit) {
        if (resolving) return
        val info = pending.removeFirstOrNull() ?: return
        resolving = true
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(i: NsdServiceInfo, errorCode: Int) {
                main.post { resolving = false; resolveNext(onFound) }
            }
            override fun onServiceResolved(i: NsdServiceInfo) {
                main.post {
                    i.host?.hostAddress?.takeIf { ':' !in it }?.let { onFound(FoundTv(i.serviceName, it)) }
                    resolving = false
                    resolveNext(onFound)
                }
            }
        })
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        pending.clear()
        resolving = false
        listener?.let { try { nsd.stopServiceDiscovery(it) } catch (e: Exception) { } }
        listener = null
    }
}
