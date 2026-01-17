package dev.aditlal.networkmetrics.data

import com.google.gson.annotations.SerializedName

/**
 * Captures detailed timing for each phase of an HTTP request
 */
data class NetworkMetrics(
    @SerializedName("request_id")
    val requestId: String,

    @SerializedName("url")
    val url: String,

    @SerializedName("test_context")
    val testContext: TestContext,

    @SerializedName("timestamp")
    val timestamp: Long = System.currentTimeMillis(),

    // Timing metrics (all in milliseconds)
    @SerializedName("dns_start")
    var dnsStart: Long = 0,
    @SerializedName("dns_end")
    var dnsEnd: Long = 0,

    @SerializedName("connect_start")
    var connectStart: Long = 0,
    @SerializedName("connect_end")
    var connectEnd: Long = 0,

    @SerializedName("secure_connect_start")
    var secureConnectStart: Long = 0,
    @SerializedName("secure_connect_end")
    var secureConnectEnd: Long = 0,

    @SerializedName("request_headers_start")
    var requestHeadersStart: Long = 0,
    @SerializedName("request_headers_end")
    var requestHeadersEnd: Long = 0,

    @SerializedName("request_body_start")
    var requestBodyStart: Long = 0,
    @SerializedName("request_body_end")
    var requestBodyEnd: Long = 0,

    @SerializedName("response_headers_start")
    var responseHeadersStart: Long = 0,
    @SerializedName("response_headers_end")
    var responseHeadersEnd: Long = 0,

    @SerializedName("response_body_start")
    var responseBodyStart: Long = 0,
    @SerializedName("response_body_end")
    var responseBodyEnd: Long = 0,

    @SerializedName("call_start")
    var callStart: Long = 0,
    @SerializedName("call_end")
    var callEnd: Long = 0,

    // Connection info
    @SerializedName("connection_reused")
    var connectionReused: Boolean = false,

    @SerializedName("protocol")
    var protocol: String? = null,

    @SerializedName("resolved_addresses")
    var resolvedAddresses: List<String> = emptyList(),

    // Error tracking
    @SerializedName("failed")
    var failed: Boolean = false,
    @SerializedName("error_message")
    var errorMessage: String? = null,

    // Response info
    @SerializedName("response_code")
    var responseCode: Int? = null,
    @SerializedName("response_size_bytes")
    var responseSizeBytes: Long? = null,

    // Network context
    @SerializedName("network_type")
    var networkType: String? = null,
    @SerializedName("network_subtype")
    var networkSubtype: String? = null,
    @SerializedName("carrier")
    var carrier: String? = null,

    // Server-side timing (from Server-Timing header)
    @SerializedName("server_timings")
    var serverTimings: Map<String, Double>? = null
) {
    // Computed durations
    val dnsDuration: Long get() = if (dnsEnd > 0 && dnsStart > 0) dnsEnd - dnsStart else 0
    val tcpConnectDuration: Long get() = if (connectEnd > 0 && connectStart > 0) connectEnd - connectStart else 0
    val tlsHandshakeDuration: Long get() = if (secureConnectEnd > 0 && secureConnectStart > 0) secureConnectEnd - secureConnectStart else 0
    val ttfb: Long get() = if (responseHeadersStart > 0 && callStart > 0) responseHeadersStart - callStart else 0
    val totalDuration: Long get() = if (callEnd > 0 && callStart > 0) callEnd - callStart else 0
    val transferDuration: Long get() = if (responseBodyEnd > 0 && responseBodyStart > 0) responseBodyEnd - responseBodyStart else 0

    fun toSummary(): String = buildString {
        appendLine("=== Network Metrics [${testContext.name}] ===")
        appendLine("URL: $url")

        // Network context
        val network = when {
            networkType == "WIFI" -> "WiFi"
            networkType == "CELLULAR" -> "$networkSubtype ${carrier ?: ""}".trim()
            networkType != null -> networkType
            else -> "Unknown"
        }
        appendLine("Network: $network")

        appendLine("Connection Reused: $connectionReused")
        if (!connectionReused) {
            appendLine("DNS:          ${dnsDuration}ms")
            appendLine("TCP Connect:  ${tcpConnectDuration}ms")
            appendLine("TLS:          ${tlsHandshakeDuration}ms")
        }
        appendLine("TTFB:         ${ttfb}ms")
        appendLine("Transfer:     ${transferDuration}ms")
        appendLine("Total:        ${totalDuration}ms")

        // Server timings if available
        serverTimings?.let { timings ->
            if (timings.isNotEmpty()) {
                appendLine("--- Server-Timing ---")
                timings.forEach { (name, dur) ->
                    appendLine("  $name: ${dur}ms")
                }
            }
        }

        if (failed) {
            appendLine("ERROR: $errorMessage")
        }
    }
}

enum class TestContext {
    BASELINE,           // Normal conditions
    PRE_DOZE,          // Just before entering doze
    DURING_DOZE,       // While in doze mode (will likely fail/timeout)
    POST_DOZE_IMMEDIATE, // Immediately after exiting doze
    POST_DOZE_5S,      // 5 seconds after doze
    POST_DOZE_30S,     // 30 seconds after doze
    DURING_CALL,       // During incoming/outgoing call
    POST_CALL          // After call ends
}

data class TestRun(
    @SerializedName("run_id")
    val runId: String,
    @SerializedName("device_info")
    val deviceInfo: DeviceInfo,
    @SerializedName("started_at")
    val startedAt: Long,
    @SerializedName("metrics")
    val metrics: MutableList<NetworkMetrics> = mutableListOf()
)

data class DeviceInfo(
    @SerializedName("manufacturer")
    val manufacturer: String,
    @SerializedName("model")
    val model: String,
    @SerializedName("sdk_version")
    val sdkVersion: Int,
    @SerializedName("android_version")
    val androidVersion: String
)
