package com.kienhoang.linguatap.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Whether Android reports a usable network; only used to word an error, never to block a lookup. */
internal fun isOnline(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
