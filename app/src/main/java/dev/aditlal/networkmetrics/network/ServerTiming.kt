package dev.aditlal.networkmetrics.network

import okhttp3.Response

/**
 * Parses Server-Timing headers to get backend breakdown
 *
 * Example header:
 * Server-Timing: cdn;dur=12, lb;dur=3, auth;dur=45, db;dur=67, render;dur=23
 *
 * This + EventListener = full round-trip observability
 */
data class ServerTiming(
    val name: String,
    val duration: Double?,      // milliseconds
    val description: String?
) {
    companion object {
        /**
         * Parse Server-Timing header from response
         * Returns list of timing entries from the backend
         */
        fun parse(response: Response): List<ServerTiming> {
            val header = response.header("Server-Timing") ?: return emptyList()
            return parseHeader(header)
        }

        fun parseHeader(header: String): List<ServerTiming> {
            return header.split(",").mapNotNull { entry ->
                parseEntry(entry.trim())
            }
        }

        private fun parseEntry(entry: String): ServerTiming? {
            if (entry.isBlank()) return null

            val parts = entry.split(";").map { it.trim() }
            val name = parts.firstOrNull() ?: return null

            var duration: Double? = null
            var description: String? = null

            parts.drop(1).forEach { part ->
                when {
                    part.startsWith("dur=") -> {
                        duration = part.removePrefix("dur=").toDoubleOrNull()
                    }
                    part.startsWith("desc=") -> {
                        description = part.removePrefix("desc=")
                            .removeSurrounding("\"")
                    }
                }
            }

            return ServerTiming(name, duration, description)
        }
    }
}

/**
 * Complete round-trip timing breakdown
 */
data class RoundTripMetrics(
    // Client-side (from EventListener)
    val clientDns: Long,
    val clientTcp: Long,
    val clientTls: Long,
    val clientTtfb: Long,
    val clientTransfer: Long,

    // Network context
    val networkInfo: NetworkInfo,

    // Server-side (from Server-Timing header)
    val serverTimings: List<ServerTiming>,

    // Correlation
    val requestId: String?
) {
    val clientTotal: Long get() = clientDns + clientTcp + clientTls + clientTtfb + clientTransfer
    val serverTotal: Double get() = serverTimings.mapNotNull { it.duration }.sum()

    /**
     * Time spent in network (not client, not server)
     * This is the "dark matter" of latency
     */
    val networkOverhead: Double get() {
        val serverMs = serverTotal
        return if (serverMs > 0) {
            clientTtfb - serverMs
        } else {
            0.0
        }
    }

    fun toDetailedSummary(): String = buildString {
        appendLine("=== Full Round-Trip Breakdown ===")
        appendLine()
        appendLine("📱 CLIENT (${networkInfo.toShortString()})")
        appendLine("   DNS:      ${clientDns}ms")
        appendLine("   TCP:      ${clientTcp}ms")
        appendLine("   TLS:      ${clientTls}ms")
        appendLine("   TTFB:     ${clientTtfb}ms")
        appendLine("   Transfer: ${clientTransfer}ms")
        appendLine("   ─────────────────")
        appendLine("   Total:    ${clientTotal}ms")
        appendLine()

        if (serverTimings.isNotEmpty()) {
            appendLine("☁️ SERVER")
            serverTimings.forEach { timing ->
                val dur = timing.duration?.let { "${it}ms" } ?: "?"
                appendLine("   ${timing.name}: $dur")
            }
            appendLine("   ─────────────────")
            appendLine("   Total:    ${serverTotal}ms")
            appendLine()
            appendLine("🌐 NETWORK OVERHEAD")
            appendLine("   ~${networkOverhead.toLong()}ms (TTFB - Server)")
        } else {
            appendLine("☁️ SERVER")
            appendLine("   (No Server-Timing header)")
            appendLine("   Add header for full visibility")
        }

        requestId?.let {
            appendLine()
            appendLine("🔗 Request ID: $it")
        }
    }
}
