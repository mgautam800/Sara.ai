package com.example.core.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NetworkStatus(
    val isOnline: Boolean = false,
    val transportLabel: String = "Offline",
)

interface NetworkMonitor {
    val networkStatus: StateFlow<NetworkStatus>
    fun refreshNow()
    fun unregister()
}

class AndroidNetworkMonitor(
    context: Context,
) : NetworkMonitor {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _networkStatus = MutableStateFlow(readCurrentNetworkStatus())
    override val networkStatus: StateFlow<NetworkStatus> = _networkStatus.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            _networkStatus.value = readCurrentNetworkStatus()
        }

        override fun onLost(network: Network) {
            _networkStatus.value = readCurrentNetworkStatus()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities,
        ) {
            _networkStatus.value = readCurrentNetworkStatus()
        }
    }

    init {
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager?.registerNetworkCallback(request, networkCallback)
        }
    }

    override fun refreshNow() {
        _networkStatus.value = readCurrentNetworkStatus()
    }

    override fun unregister() {
        runCatching {
            connectivityManager?.unregisterNetworkCallback(networkCallback)
        }
    }

    private fun readCurrentNetworkStatus(): NetworkStatus {
        val cm = connectivityManager ?: return NetworkStatus(false, "Offline")
        val activeNetwork = cm.activeNetwork ?: return NetworkStatus(false, "Offline")
        val caps = cm.getNetworkCapabilities(activeNetwork) ?: return NetworkStatus(false, "Offline")

        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val online = hasInternet && isValidated

        val transport = when {
            !online -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile Data"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }
        return NetworkStatus(isOnline = online, transportLabel = transport)
    }
}
