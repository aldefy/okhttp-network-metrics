package dev.aditlal.networkmetrics.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

/**
 * Captures network context for each request
 * This data + EventListener = full client-side observability
 */
data class NetworkInfo(
    val type: NetworkType,
    val subtype: String?,          // LTE, NR (5G), HSPA, etc.
    val carrierName: String?,
    val isRoaming: Boolean,
    val signalStrength: Int?,      // dBm if available
    val isMetered: Boolean
) {
    companion object {
        fun capture(context: Context): NetworkInfo {
            val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val telephonyManager = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

            val network = connectivityManager.activeNetwork
            val capabilities = connectivityManager.getNetworkCapabilities(network)

            val type = when {
                capabilities == null -> NetworkType.NONE
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.CELLULAR
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
                else -> NetworkType.OTHER
            }

            val subtype = if (type == NetworkType.CELLULAR) {
                try {
                    getCellularGeneration(telephonyManager)
                } catch (e: SecurityException) {
                    // Some OEMs (Motorola) throw even with permission
                    "Cellular"
                }
            } else null

            val carrierName = try {
                telephonyManager.networkOperatorName?.takeIf { it.isNotBlank() }
            } catch (e: SecurityException) {
                null
            }

            val isRoaming = try {
                telephonyManager.isNetworkRoaming
            } catch (e: SecurityException) {
                false
            }

            val isMetered = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == false

            return NetworkInfo(
                type = type,
                subtype = subtype,
                carrierName = carrierName,
                isRoaming = isRoaming,
                signalStrength = null, // Requires PhoneStateListener for real-time
                isMetered = isMetered
            )
        }

        private fun getCellularGeneration(tm: TelephonyManager): String {
            return when (tm.dataNetworkType) {
                TelephonyManager.NETWORK_TYPE_NR -> "5G"
                TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
                TelephonyManager.NETWORK_TYPE_HSPAP,
                TelephonyManager.NETWORK_TYPE_HSPA,
                TelephonyManager.NETWORK_TYPE_HSDPA,
                TelephonyManager.NETWORK_TYPE_HSUPA -> "3G HSPA"
                TelephonyManager.NETWORK_TYPE_UMTS -> "3G"
                TelephonyManager.NETWORK_TYPE_EDGE -> "2G EDGE"
                TelephonyManager.NETWORK_TYPE_GPRS -> "2G GPRS"
                else -> "Unknown"
            }
        }
    }

    fun toShortString(): String = when (type) {
        NetworkType.WIFI -> "WiFi"
        NetworkType.CELLULAR -> "$subtype ${carrierName ?: ""}"
        NetworkType.ETHERNET -> "Ethernet"
        NetworkType.NONE -> "No Network"
        NetworkType.OTHER -> "Other"
    }.trim()
}

enum class NetworkType {
    WIFI,
    CELLULAR,
    ETHERNET,
    NONE,
    OTHER
}
