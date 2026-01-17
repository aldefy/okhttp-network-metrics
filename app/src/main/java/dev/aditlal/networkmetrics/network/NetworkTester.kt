package dev.aditlal.networkmetrics.network

import android.content.Context
import android.os.Build
import dev.aditlal.networkmetrics.data.DeviceInfo
import dev.aditlal.networkmetrics.data.NetworkMetrics
import dev.aditlal.networkmetrics.data.TestContext
import dev.aditlal.networkmetrics.data.TestRun
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Runs network tests under different conditions and collects metrics
 */
class NetworkTester(private val appContext: Context) {

    private val collectedMetrics = mutableListOf<NetworkMetrics>()
    private var currentTestRun: TestRun? = null

    // Public API endpoint that's reliable for testing
    private val testUrls = listOf(
        "https://httpbin.org/get",
        "https://jsonplaceholder.typicode.com/posts/1",
        "https://api.github.com/zen"
    )

    fun startNewTestRun(): TestRun {
        val run = TestRun(
            runId = UUID.randomUUID().toString().take(8),
            deviceInfo = DeviceInfo(
                manufacturer = Build.MANUFACTURER,
                model = Build.MODEL,
                sdkVersion = Build.VERSION.SDK_INT,
                androidVersion = Build.VERSION.RELEASE
            ),
            startedAt = System.currentTimeMillis()
        )
        currentTestRun = run
        collectedMetrics.clear()
        return run
    }

    private fun createClient(context: TestContext): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            // This is the key - attach our metrics listener
            .eventListenerFactory(MetricsEventListener.Factory(context) { metrics ->
                collectedMetrics.add(metrics)
                currentTestRun?.metrics?.add(metrics)
            })
            // Disable connection pooling for accurate per-request measurements
            // Comment this out to test with connection reuse
            // .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .build()
    }

    /**
     * Run a single request and return metrics
     */
    suspend fun runSingleTest(
        context: TestContext,
        url: String = testUrls.first()
    ): NetworkMetrics = withContext(Dispatchers.IO) {
        // Capture network context BEFORE the request
        val networkInfo = NetworkInfo.capture(appContext)

        val client = createClient(context)
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "NetworkMetricsTest/1.0")
            .build()

        try {
            client.newCall(request).execute().use { response ->
                // Consume the body to complete the request
                response.body?.string()
            }
        } catch (e: Exception) {
            // Error will be captured by EventListener
        }

        // Small delay to ensure metrics are collected
        delay(100)

        // Return the last collected metric with network info attached
        val metrics = collectedMetrics.lastOrNull() ?: NetworkMetrics(
            requestId = "error",
            url = url,
            testContext = context,
            failed = true,
            errorMessage = "No metrics collected"
        )

        // Attach network context to metrics
        metrics.networkType = networkInfo.type.name
        metrics.networkSubtype = networkInfo.subtype
        metrics.carrier = networkInfo.carrierName

        metrics
    }

    /**
     * Run baseline tests - multiple requests under normal conditions
     */
    suspend fun runBaselineTests(iterations: Int = 3): List<NetworkMetrics> {
        val results = mutableListOf<NetworkMetrics>()

        // First request - cold start, no connection reuse
        results.add(runSingleTest(TestContext.BASELINE))

        // Subsequent requests - may reuse connection
        repeat(iterations - 1) {
            delay(500)
            results.add(runSingleTest(TestContext.BASELINE))
        }

        return results
    }

    /**
     * Run post-doze tests at different intervals
     * Note: Doze mode must be triggered externally via ADB
     */
    suspend fun runPostDozeTests(): List<NetworkMetrics> {
        val results = mutableListOf<NetworkMetrics>()

        // Immediate test after doze
        results.add(runSingleTest(TestContext.POST_DOZE_IMMEDIATE))

        // Wait 5 seconds
        delay(5000)
        results.add(runSingleTest(TestContext.POST_DOZE_5S))

        // Wait another 25 seconds (30 total)
        delay(25000)
        results.add(runSingleTest(TestContext.POST_DOZE_30S))

        return results
    }

    /**
     * Get all collected metrics from current test run
     */
    fun getAllMetrics(): List<NetworkMetrics> = collectedMetrics.toList()

    /**
     * Get current test run with all metrics
     */
    fun getCurrentTestRun(): TestRun? = currentTestRun

    /**
     * Generate a comparison summary
     */
    fun generateComparison(): String = buildString {
        appendLine("=== Network Metrics Comparison ===")
        appendLine()

        val byContext = collectedMetrics.groupBy { it.testContext }

        byContext.forEach { (context, metrics) ->
            appendLine("[$context]")
            val successful = metrics.filter { !it.failed }
            if (successful.isNotEmpty()) {
                appendLine("  Avg DNS:     ${successful.map { it.dnsDuration }.average().toLong()}ms")
                appendLine("  Avg TCP:     ${successful.map { it.tcpConnectDuration }.average().toLong()}ms")
                appendLine("  Avg TLS:     ${successful.map { it.tlsHandshakeDuration }.average().toLong()}ms")
                appendLine("  Avg TTFB:    ${successful.map { it.ttfb }.average().toLong()}ms")
                appendLine("  Avg Total:   ${successful.map { it.totalDuration }.average().toLong()}ms")
                appendLine("  Conn Reused: ${successful.count { it.connectionReused }}/${successful.size}")
            }
            val failed = metrics.filter { it.failed }
            if (failed.isNotEmpty()) {
                appendLine("  Failed:      ${failed.size}")
                failed.forEach { appendLine("    - ${it.errorMessage}") }
            }
            appendLine()
        }
    }
}
