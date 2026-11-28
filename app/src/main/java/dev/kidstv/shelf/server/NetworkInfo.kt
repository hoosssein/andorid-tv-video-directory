package dev.kidstv.shelf.server

import java.net.Inet4Address
import java.net.NetworkInterface

object NetworkInfo {

    /** The TV's address on the home network (for example 192.168.1.20), or null when offline. */
    fun lanIpv4(): String? {
        val interfaces = runCatching { NetworkInterface.getNetworkInterfaces()?.toList().orEmpty() }.getOrDefault(emptyList())
        val candidates = interfaces
            .filter { runCatching { it.isUp && !it.isLoopback && !it.isVirtual }.getOrDefault(false) }
            .sortedBy { iface ->
                val name = iface.name.lowercase()
                when {
                    name.startsWith("eth") -> 0
                    name.startsWith("wlan") -> 1
                    else -> 2
                }
            }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress }
        return (candidates.firstOrNull { it.isSiteLocalAddress } ?: candidates.firstOrNull())?.hostAddress
    }
}
