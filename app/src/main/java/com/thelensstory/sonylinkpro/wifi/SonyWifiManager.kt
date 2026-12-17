package com.thelensstory.sonylinkpro.wifi

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.PatternMatcher

/**
 * Dual-Network Sony Camera Wi-Fi Manager (Android 10+ Split Routing).
 * Connects specifically to Sony Camera Wi-Fi (DIRECT-...) WITHOUT calling bindProcessToNetwork(),
 * so your 4G/5G Mobile Internet stays 100% ON simultaneously while PTP/IP sockets route over Wi-Fi!
 */
class SonyWifiManager(private val context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private var activeCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    var activeCameraNetwork: Network? = null
        private set

    fun connectToCameraWifi(
        ssid: String,
        password: String,
        onConnected: (Network?) -> Unit,
        onFailed: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val cleanSsid = ssid.trim()
            val builder = WifiNetworkSpecifier.Builder()
            if (cleanSsid.isEmpty() || cleanSsid.equals("DIRECT-", ignoreCase = true)) {
                // Auto-discover any nearby Sony DIRECT- camera Wi-Fi
                builder.setSsidPattern(PatternMatcher("DIRECT-", PatternMatcher.PATTERN_PREFIX))
            } else {
                builder.setSsid(cleanSsid)
            }
            if (password.isNotEmpty()) {
                builder.setWpa2Passphrase(password)
            }

            // CRITICAL: removeCapability(NET_CAPABILITY_INTERNET) tells Android this is a local
            // camera Wi-Fi so Android keeps 4G/5G Mobile Data active at the same time!
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(builder.build())
                .build()

            releaseNetwork()

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // Do NOT call bindProcessToNetwork() — bind only camera PTP/IP sockets
                    // to this Network so 4G/5G internet keeps working uninterrupted!
                    activeCameraNetwork = network
                    onConnected(network)
                }

                override fun onLost(network: Network) {
                    if (activeCameraNetwork == network) {
                        activeCameraNetwork = null
                    }
                }

                override fun onUnavailable() {
                    activeCameraNetwork = null
                    onFailed("Camera Wi-Fi '${cleanSsid.ifEmpty { "DIRECT-*" }}' not found or request cancelled.")
                }
            }
            activeCallback = callback
            connectivityManager.requestNetwork(request, callback)
        } else {
            val net = findActiveWifiNetwork()
            activeCameraNetwork = net
            onConnected(net)
        }
    }

    /**
     * Finds the currently connected Wi-Fi Network (for Direct Connect when already joined in Settings),
     * enabling per-socket Wi-Fi routing while keeping 4G/5G Mobile Data active!
     */
    @Suppress("DEPRECATION")
    fun findActiveWifiNetwork(): Network? {
        activeCameraNetwork?.let { return it }
        return runCatching {
            connectivityManager.allNetworks.firstOrNull { net ->
                val caps = connectivityManager.getNetworkCapabilities(net)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
        }.getOrNull()
    }

    fun releaseNetwork() {
        activeCameraNetwork = null
        activeCallback?.let { runCatching { connectivityManager.unregisterNetworkCallback(it) } }
        activeCallback = null
    }
}
