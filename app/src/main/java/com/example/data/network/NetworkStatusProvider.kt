package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

interface NetworkStatusProvider {
  fun isOnline(): Boolean
}

class AndroidNetworkStatusProvider(
  context: Context,
) : NetworkStatusProvider {
  private val appContext = context.applicationContext

  override fun isOnline(): Boolean {
    val cm =
      appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return true
    return try {
      val network = cm.activeNetwork ?: return false
      val capabilities = cm.getNetworkCapabilities(network) ?: return false
      capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    } catch (_: Exception) {
      true
    }
  }
}

class FixedNetworkStatusProvider(
  @Volatile var online: Boolean = true,
) : NetworkStatusProvider {
  override fun isOnline(): Boolean = online
}
