package com.gogodpi.app.model

import java.net.Inet4Address
import java.net.InetAddress

data class Ipv4Cidr(
    val address: String,
    val prefixLength: Int
)

/**
 * Computes IPv4 VPN routes while optionally bypassing all private/LAN/CGNAT/link-local/multicast
 * subnets so PC <-> Phone/TV connections (ADB Wi-Fi, scrcpy, SMB, Casting, DLNA, routers) keep
 * working seamlessly while GoGoDPI protection is active.
 */
object NetworkRoutePlanner {

    private const val MAX_IPV4 = 0xFFFFFFFFL

    val DEFAULT_LAN_EXCLUDED_CIDRS = listOf(
        "0.0.0.0/8",       // This host on network
        "10.0.0.0/8",      // RFC1918 private network
        "100.64.0.0/10",   // RFC6598 CGNAT / Tailscale
        "127.0.0.0/8",     // Loopback
        "169.254.0.0/16",  // Link-local / APIPA
        "172.16.0.0/12",   // RFC1918 private network
        "192.0.0.0/24",    // IETF protocol assignments
        "192.0.2.0/24",    // TEST-NET-1
        "192.168.0.0/16",  // RFC1918 home/office Wi-Fi LAN
        "198.18.0.0/15",   // RFC2544 benchmarking / TUN address range
        "198.51.100.0/24", // TEST-NET-2
        "203.0.113.0/24",  // TEST-NET-3
        "224.0.0.0/3"      // Multicast (mDNS/SSDP/Cast), reserved & 255.255.255.255 broadcast
    )

    fun ipv4ToLong(ip: String): Long? {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return null
        var acc = 0L
        for (p in parts) {
            val octet = p.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            acc = (acc shl 8) or octet.toLong()
        }
        return acc
    }

    fun longToIpv4(value: Long): String {
        val b1 = (value ushr 24) and 0xFFL
        val b2 = (value ushr 16) and 0xFFL
        val b3 = (value ushr 8) and 0xFFL
        val b4 = value and 0xFFL
        return "$b1.$b2.$b3.$b4"
    }

    fun isLanOrReservedIpv4(ip: String): Boolean {
        val addr = ipv4ToLong(ip) ?: return false
        for (cidr in DEFAULT_LAN_EXCLUDED_CIDRS) {
            val range = cidrToRange(cidr) ?: continue
            if (addr in range.first..range.second) return true
        }
        return false
    }

    fun planIpv4Routes(
        bypassLan: Boolean,
        extraExcludedSubnets: List<String> = emptyList(),
        dnsIpsToEnsure: List<String> = emptyList()
    ): List<Ipv4Cidr> {
        if (!bypassLan) {
            return listOf(Ipv4Cidr("0.0.0.0", 0))
        }

        val excludedRanges = (DEFAULT_LAN_EXCLUDED_CIDRS + extraExcludedSubnets)
            .mapNotNull { cidrToRange(it) }
            .sortedBy { it.first }

        val mergedExcluded = mutableListOf<Pair<Long, Long>>()
        for (r in excludedRanges) {
            if (mergedExcluded.isEmpty() || r.first > mergedExcluded.last().second + 1L) {
                mergedExcluded.add(r)
            } else {
                val prev = mergedExcluded.removeAt(mergedExcluded.lastIndex)
                mergedExcluded.add(prev.first to maxOf(prev.second, r.second))
            }
        }

        val allowedIntervals = mutableListOf<Pair<Long, Long>>()
        var cursor = 0L
        for ((exStart, exEnd) in mergedExcluded) {
            if (cursor < exStart) {
                allowedIntervals.add(cursor to (exStart - 1L))
            }
            cursor = maxOf(cursor, exEnd + 1L)
        }
        if (cursor <= MAX_IPV4) {
            allowedIntervals.add(cursor to MAX_IPV4)
        }

        val result = mutableListOf<Ipv4Cidr>()
        for ((start, end) in allowedIntervals) {
            decomposeRangeToCidrs(start, end, result)
        }

        // Ensure chosen public DNS servers remain explicitly routed inside TUN if any extra subnet covered them
        for (dnsIp in dnsIpsToEnsure) {
            val dnsLong = ipv4ToLong(dnsIp) ?: continue
            if (isLanOrReservedIpv4(dnsIp)) continue
            val covered = allowedIntervals.any { dnsLong in it.first..it.second }
            if (!covered) {
                result.add(Ipv4Cidr(dnsIp, 32))
            }
        }

        return result
    }

    fun cidrMatchesIp(route: Ipv4Cidr, ip: String): Boolean {
        val target = ipv4ToLong(ip) ?: return false
        val net = ipv4ToLong(route.address) ?: return false
        if (route.prefixLength == 0) return true
        val mask = (0xFFFFFFFFL shl (32 - route.prefixLength)) and 0xFFFFFFFFL
        return (target and mask) == (net and mask)
    }

    fun formatInterfaceSubnetCidr(address: InetAddress, prefixLen: Int): String? {
        if (address !is Inet4Address || prefixLen !in 1..30) return null
        val ipStr = address.hostAddress ?: return null
        val ipLong = ipv4ToLong(ipStr) ?: return null
        val size = 1L shl (32 - prefixLen)
        val networkAddr = ipLong and (size - 1L).inv() and MAX_IPV4
        return "${longToIpv4(networkAddr)}/$prefixLen"
    }

    private fun cidrToRange(cidr: String): Pair<Long, Long>? {
        val slash = cidr.indexOf('/')
        val ipStr = if (slash >= 0) cidr.substring(0, slash) else cidr
        val prefix = if (slash >= 0) cidr.substring(slash + 1).toIntOrNull() ?: return null else 32
        if (prefix !in 0..32) return null
        val ip = ipv4ToLong(ipStr) ?: return null
        if (prefix == 0) return 0L to MAX_IPV4
        val size = 1L shl (32 - prefix)
        val start = ip and (size - 1L).inv() and MAX_IPV4
        val end = (start + size - 1L).coerceAtMost(MAX_IPV4)
        return start to end
    }

    private fun decomposeRangeToCidrs(start: Long, end: Long, out: MutableList<Ipv4Cidr>) {
        var cur = start
        while (cur <= end) {
            var maxPow = 0
            while (maxPow < 32) {
                val bit = 1L shl maxPow
                if ((cur and bit) != 0L) break
                val nextSize = 1L shl (maxPow + 1)
                if (cur + nextSize - 1L > end) break
                maxPow++
            }
            val prefix = 32 - maxPow
            out.add(Ipv4Cidr(longToIpv4(cur), prefix))
            val blockSize = 1L shl maxPow
            cur += blockSize
        }
    }
}
