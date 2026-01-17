package dev.aditlal.networkmetrics.network

import dev.aditlal.networkmetrics.data.NetworkMetrics
import dev.aditlal.networkmetrics.data.TestContext
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * OkHttp EventListener that captures detailed timing for each phase of HTTP requests.
 * This is the "API you're not using" - it exposes what Interceptors can't see.
 */
class MetricsEventListener private constructor(
    private val testContext: TestContext,
    private val onMetricsCollected: (NetworkMetrics) -> Unit
) : EventListener() {

    private val metrics = ConcurrentHashMap<Call, NetworkMetrics>()

    private fun getOrCreateMetrics(call: Call): NetworkMetrics {
        return metrics.getOrPut(call) {
            NetworkMetrics(
                requestId = UUID.randomUUID().toString().take(8),
                url = call.request().url.toString(),
                testContext = testContext
            )
        }
    }

    private fun now(): Long = System.nanoTime() / 1_000_000 // Convert to millis

    // ========== Call Lifecycle ==========

    override fun callStart(call: Call) {
        getOrCreateMetrics(call).callStart = now()
    }

    override fun callEnd(call: Call) {
        val m = getOrCreateMetrics(call)
        m.callEnd = now()
        onMetricsCollected(m)
        metrics.remove(call)
    }

    override fun callFailed(call: Call, ioe: IOException) {
        val m = getOrCreateMetrics(call)
        m.callEnd = now()
        m.failed = true
        m.errorMessage = "${ioe.javaClass.simpleName}: ${ioe.message}"
        onMetricsCollected(m)
        metrics.remove(call)
    }

    // ========== DNS Resolution ==========
    // This is where you see DNS lookup time - invisible to Interceptors!

    override fun dnsStart(call: Call, domainName: String) {
        getOrCreateMetrics(call).dnsStart = now()
    }

    override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
        val m = getOrCreateMetrics(call)
        m.dnsEnd = now()
        m.resolvedAddresses = inetAddressList.map { it.hostAddress ?: "unknown" }
    }

    // ========== TCP Connection ==========
    // See the actual TCP handshake time

    override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) {
        getOrCreateMetrics(call).connectStart = now()
    }

    override fun connectEnd(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?
    ) {
        val m = getOrCreateMetrics(call)
        m.connectEnd = now()
        m.protocol = protocol?.toString()
    }

    override fun connectFailed(
        call: Call,
        inetSocketAddress: InetSocketAddress,
        proxy: Proxy,
        protocol: Protocol?,
        ioe: IOException
    ) {
        val m = getOrCreateMetrics(call)
        m.connectEnd = now()
        m.failed = true
        m.errorMessage = "Connect failed: ${ioe.message}"
    }

    // ========== TLS Handshake ==========
    // See certificate validation and key exchange time

    override fun secureConnectStart(call: Call) {
        getOrCreateMetrics(call).secureConnectStart = now()
    }

    override fun secureConnectEnd(call: Call, handshake: Handshake?) {
        getOrCreateMetrics(call).secureConnectEnd = now()
    }

    // ========== Connection Acquisition ==========
    // Detect if connection was reused from pool

    override fun connectionAcquired(call: Call, connection: Connection) {
        val m = getOrCreateMetrics(call)
        // If we never saw connectStart, connection was reused
        m.connectionReused = m.connectStart == 0L
    }

    override fun connectionReleased(call: Call, connection: Connection) {
        // Connection returned to pool
    }

    // ========== Request/Response ==========

    override fun requestHeadersStart(call: Call) {
        getOrCreateMetrics(call).requestHeadersStart = now()
    }

    override fun requestHeadersEnd(call: Call, request: Request) {
        getOrCreateMetrics(call).requestHeadersEnd = now()
    }

    override fun requestBodyStart(call: Call) {
        getOrCreateMetrics(call).requestBodyStart = now()
    }

    override fun requestBodyEnd(call: Call, byteCount: Long) {
        getOrCreateMetrics(call).requestBodyEnd = now()
    }

    override fun responseHeadersStart(call: Call) {
        getOrCreateMetrics(call).responseHeadersStart = now()
    }

    override fun responseHeadersEnd(call: Call, response: Response) {
        val m = getOrCreateMetrics(call)
        m.responseHeadersEnd = now()
        m.responseCode = response.code

        // Parse Server-Timing header for backend breakdown
        val serverTimings = ServerTiming.parse(response)
        if (serverTimings.isNotEmpty()) {
            m.serverTimings = serverTimings.associate {
                it.name to (it.duration ?: 0.0)
            }
        }
    }

    override fun responseBodyStart(call: Call) {
        getOrCreateMetrics(call).responseBodyStart = now()
    }

    override fun responseBodyEnd(call: Call, byteCount: Long) {
        val m = getOrCreateMetrics(call)
        m.responseBodyEnd = now()
        m.responseSizeBytes = byteCount
    }

    /**
     * Factory that creates listeners with a specific test context
     */
    class Factory(
        private val testContext: TestContext,
        private val onMetricsCollected: (NetworkMetrics) -> Unit
    ) : EventListener.Factory {
        override fun create(call: Call): EventListener {
            return MetricsEventListener(testContext, onMetricsCollected)
        }
    }
}
