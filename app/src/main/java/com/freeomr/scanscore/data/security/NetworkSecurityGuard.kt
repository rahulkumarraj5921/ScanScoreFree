package com.freeomr.scanscore.data.security

import java.net.URI
import java.util.Locale

/**
 * Pure Kotlin client-side network security guards:
 * - SSRF validation for local Mopria / AirScan (eSCL) Wi-Fi printer URLs
 * - Same-origin enforcement for eSCL ScanJob Location headers
 * - Strict HTTPS host allowlist for GitHub Release update checks
 * - Thread-safe cooldown & sliding-window client-side rate limiter
 *
 * Zero Android dependencies so every guard is JVM unit-testable.
 */
object NetworkSecurityGuard {

    val ALLOWED_UPDATE_HOSTS: Set<String> = setOf(
        "api.github.com",
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    private val BLOCKED_HOSTNAMES: Set<String> = setOf(
        "localhost",
        "metadata.google.internal",
        "metadata.goog"
    )

    private val ALLOWED_LOCAL_SUFFIXES: List<String> = listOf(
        ".local",
        ".lan",
        ".home.arpa"
    )

    private val IPV4_REGEX = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")
    private val LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val ALL_DIGITS_REGEX = Regex("^\\d+$")
    private val HEX_LITERAL_REGEX = Regex("^0x[0-9a-f]+$")

    /**
     * Strictly allows only local-LAN printer/scanner URLs for eSCL HTTP/HTTPS traffic.
     * Blocks loopback (unless [allowLoopbackForTesting] is true), link-local cloud metadata
     * (169.254.0.0/16, fd00:ec2::254), unspecified (0.0.0.0, ::), multicast, userinfo,
     * obfuscated decimal/hex/octal IPs, and public WAN IP addresses or domains.
     */
    fun validateEsclUrl(urlStr: String, allowLoopbackForTesting: Boolean = false): Boolean {
        val trimmed = urlStr.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        if (!uri.rawUserInfo.isNullOrEmpty() || !uri.userInfo.isNullOrEmpty()) return false
        if (uri.port != -1 && uri.port !in 1..65535) return false

        val rawHost = uri.host ?: return false
        if (rawHost.isBlank() || rawHost.contains('%')) return false
        val host = rawHost.removeSurrounding("[", "]").lowercase(Locale.ROOT).trimEnd('.')
        if (host.isEmpty()) return false

        if (host in BLOCKED_HOSTNAMES || host.endsWith(".localhost")) {
            return allowLoopbackForTesting && (host == "localhost" || host.endsWith(".localhost"))
        }

        if (IPV4_REGEX.matches(host)) {
            return isAllowedIpv4(host, allowLoopbackForTesting)
        }

        if (host.contains(':')) {
            return isAllowedIpv6(host, allowLoopbackForTesting)
        }

        // Reject obfuscated integer/hex IP bypass forms such as 2130706433 or 0x7f000001
        if (ALL_DIGITS_REGEX.matches(host) || HEX_LITERAL_REGEX.matches(host)) return false

        // Allow mDNS / RFC 8375 local suffixes and valid single-label LAN hostnames only
        val labels = host.split('.')
        if (labels.any { !LABEL_REGEX.matches(it) }) return false
        if (labels.size == 1) return true
        return ALLOWED_LOCAL_SUFFIXES.any { host.endsWith(it) }
    }

    fun requireSafeEsclUrl(urlStr: String, allowLoopbackForTesting: Boolean = false): String {
        if (!validateEsclUrl(urlStr, allowLoopbackForTesting)) {
            throw SecurityException("Blocked unsafe scanner URL target.")
        }
        return urlStr
    }

    /**
     * Prevents cross-origin SSRF hijacks via eSCL ScanJobs Location headers.
     */
    fun isSameOrigin(baseUrl: String, targetUrl: String): Boolean {
        val base = runCatching { URI(baseUrl.trim()) }.getOrNull() ?: return false
        val target = runCatching { URI(targetUrl.trim()) }.getOrNull() ?: return false
        if (!base.rawUserInfo.isNullOrEmpty() || !target.rawUserInfo.isNullOrEmpty()) return false

        val baseScheme = base.scheme?.lowercase(Locale.ROOT) ?: return false
        val targetScheme = target.scheme?.lowercase(Locale.ROOT) ?: return false
        if (baseScheme != targetScheme) return false
        if (baseScheme != "http" && baseScheme != "https") return false

        val baseHost = base.host?.removeSurrounding("[", "]")?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        val targetHost = target.host?.removeSurrounding("[", "]")?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        if (baseHost.isEmpty() || baseHost != targetHost) return false

        return effectivePort(baseScheme, base.port) == effectivePort(targetScheme, target.port)
    }

    /**
     * Strict HTTPS allowlist for GitHub Releases update API & download links.
     */
    fun isAllowedUpdateUrl(urlStr: String): Boolean {
        val trimmed = urlStr.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https") return false
        if (!uri.rawUserInfo.isNullOrEmpty() || !uri.userInfo.isNullOrEmpty()) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.') ?: return false
        return host in ALLOWED_UPDATE_HOSTS
    }

    private fun effectivePort(scheme: String, port: Int): Int = when {
        port > 0 -> port
        scheme == "https" -> 443
        else -> 80
    }

    private fun parseStrictIpv4Octets(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val p = parts[i]
            // Reject octal-style leading zeros (e.g. 0177.0.0.1)
            if (p.length > 1 && p.startsWith('0')) return null
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            octets[i] = v
        }
        return octets
    }

    private fun isAllowedIpv4(host: String, allowLoopbackForTesting: Boolean): Boolean {
        val o = parseStrictIpv4Octets(host) ?: return false
        return isAllowedIpv4Octets(o[0], o[1], o[2], o[3], allowLoopbackForTesting)
    }

    private fun isAllowedIpv4Octets(
        a: Int,
        b: Int,
        c: Int,
        d: Int,
        allowLoopbackForTesting: Boolean
    ): Boolean {
        if (a == 0) return false                                     // Unspecified 0.0.0.0/8
        if (a == 127) return allowLoopbackForTesting                 // Loopback 127.0.0.0/8
        if (a == 169 && b == 254) return false                       // Link-local / Cloud metadata 169.254.0.0/16
        if (a >= 224) return false                                   // Multicast & reserved 224.0.0.0/4+
        // Allow only RFC 1918 private LAN subnets
        if (a == 10) return true                                     // 10.0.0.0/8
        if (a == 172 && b in 16..31) return true                     // 172.16.0.0/12
        if (a == 192 && b == 168) return true                        // 192.168.0.0/16
        return false
    }

    private fun isAllowedIpv6(host: String, allowLoopbackForTesting: Boolean): Boolean {
        val groups = parseIpv6Groups(host) ?: return false
        val isUnspecified = groups.all { it == 0 }
        if (isUnspecified) return false

        val isLoopback = groups[0] == 0 && groups[1] == 0 && groups[2] == 0 && groups[3] == 0 &&
            groups[4] == 0 && groups[5] == 0 && groups[6] == 0 && groups[7] == 1
        if (isLoopback) return allowLoopbackForTesting

        // Explicitly block AWS IPv6 Instance Metadata Service (fd00:ec2::254)
        val isAwsIpv6Imds = groups[0] == 0xfd00 && groups[1] == 0x0ec2 &&
            groups[2] == 0 && groups[3] == 0 && groups[4] == 0 && groups[5] == 0 &&
            groups[6] == 0 && groups[7] == 0x0254
        if (isAwsIpv6Imds) return false

        // IPv4-mapped IPv6 (::ffff:a.b.c.d / ::ffff:xxxx:xxxx) -> enforce IPv4 rules
        val isIpv4Mapped = groups[0] == 0 && groups[1] == 0 && groups[2] == 0 &&
            groups[3] == 0 && groups[4] == 0 && groups[5] == 0xffff
        if (isIpv4Mapped) {
            val a = (groups[6] ushr 8) and 0xFF
            val b = groups[6] and 0xFF
            val c = (groups[7] ushr 8) and 0xFF
            val d = groups[7] and 0xFF
            return isAllowedIpv4Octets(a, b, c, d, allowLoopbackForTesting)
        }

        val first = groups[0]
        // Multicast ff00::/8 blocked
        if ((first and 0xff00) == 0xff00) return false
        // Allow IPv6 ULA (fc00::/7) and Link-Local (fe80::/10) for local Wi-Fi printers
        if ((first and 0xfe00) == 0xfc00) return true
        if ((first and 0xffc0) == 0xfe80) return true
        return false
    }

    private fun parseIpv6Groups(raw: String): IntArray? {
        if (raw.count { it == ':' } < 2) return null
        var candidate = raw
        // Convert trailing dotted-quad IPv4 (e.g. ::ffff:192.168.1.5) into 2 hex groups
        val lastColon = candidate.lastIndexOf(':')
        val tail = candidate.substring(lastColon + 1)
        if (tail.contains('.')) {
            val o = parseStrictIpv4Octets(tail) ?: return null
            val g6 = ((o[0] shl 8) or o[1]).toString(16)
            val g7 = ((o[2] shl 8) or o[3]).toString(16)
            candidate = candidate.substring(0, lastColon + 1) + "$g6:$g7"
        }

        val halves = candidate.split("::")
        if (halves.size > 2) return null

        val head = if (halves[0].isEmpty()) emptyList() else halves[0].split(':')
        val tailParts = if (halves.size == 2 && halves[1].isNotEmpty()) halves[1].split(':') else emptyList()

        val result = IntArray(8)
        if (halves.size == 1) {
            if (head.size != 8) return null
            for (i in 0 until 8) {
                result[i] = parseHexGroup(head[i]) ?: return null
            }
        } else {
            val missing = 8 - (head.size + tailParts.size)
            if (missing < 1) return null
            for (i in head.indices) {
                result[i] = parseHexGroup(head[i]) ?: return null
            }
            for (i in tailParts.indices) {
                result[head.size + missing + i] = parseHexGroup(tailParts[i]) ?: return null
            }
        }
        return result
    }

    private fun parseHexGroup(part: String): Int? {
        if (part.isEmpty() || part.length > 4) return null
        return part.toIntOrNull(16)?.takeIf { it in 0..0xFFFF }
    }
}

/**
 * Thread-safe client-side cooldown and sliding-window rate limiter to protect
 * GitHub API endpoints and local Wi-Fi scanners from rapid-tap floods or retry loops.
 */
class ClientRateLimiter(
    private val minIntervalMs: Long,
    private val maxCallsPerWindow: Int,
    private val windowMs: Long,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private var lastCallMs: Long = Long.MIN_VALUE
    private val recentTimestamps = ArrayDeque<Long>()

    fun tryAcquire(): Boolean = synchronized(lock) {
        val now = clockMs()
        if (lastCallMs != Long.MIN_VALUE && (now - lastCallMs) < minIntervalMs) {
            return false
        }
        while (recentTimestamps.isNotEmpty() && (now - recentTimestamps.first()) >= windowMs) {
            recentTimestamps.removeFirst()
        }
        if (recentTimestamps.size >= maxCallsPerWindow) {
            return false
        }
        lastCallMs = now
        recentTimestamps.addLast(now)
        true
    }
}
