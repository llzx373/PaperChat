package com.paperchat.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

fun interface NetworkStatus {
    fun isOnline(): Boolean
}

class AndroidNetworkStatus(context: Context) : NetworkStatus {
    private val connectivity = context.applicationContext
        .getSystemService(ConnectivityManager::class.java)

    override fun isOnline(): Boolean {
        val network = connectivity?.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
