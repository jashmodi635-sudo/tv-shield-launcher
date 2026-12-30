package com.tvshield.launcher.remote

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkUtils {

    /**
     * Finds the device's active local IPv4 address using NetworkInterface
     * (avoids deprecated WifiManager.connectionInfo APIs).
     */
    fun getLocalIpAddress(): String {
        val candidates = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            for (intf in interfaces) {
                if (!intf.isUp || intf.isLoopback || intf.isVirtual) continue
                val addrs = intf.inetAddresses ?: continue
                for (addr in addrs) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (addr.isSiteLocalAddress) {
                            // Prefer wlan/eth interfaces first
                            val name = intf.name.lowercase()
                            if (name.startsWith("wlan") || name.startsWith("eth")) {
                                return ip
                            }
                            candidates.add(0, ip)
                        } else {
                            candidates.add(ip)
                        }
                    }
                }
            }
        }
        return candidates.firstOrNull() ?: "127.0.0.1"
    }
}
