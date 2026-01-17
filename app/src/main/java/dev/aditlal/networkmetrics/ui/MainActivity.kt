package dev.aditlal.networkmetrics.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.gson.GsonBuilder
import dev.aditlal.networkmetrics.data.TestContext
import dev.aditlal.networkmetrics.databinding.ActivityMainBinding
import dev.aditlal.networkmetrics.network.NetworkTester
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var networkTester: NetworkTester
    private val gson = GsonBuilder().setPrettyPrinting().create()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        networkTester = NetworkTester(applicationContext)
        setupUI()
    }

    private fun setupUI() {
        binding.btnStartTestRun.setOnClickListener {
            networkTester.startNewTestRun()
            appendLog("Started new test run")
            updateButtons(true)
        }

        binding.btnBaseline.setOnClickListener {
            runTest("Baseline") {
                networkTester.runBaselineTests(3)
            }
        }

        binding.btnSingleRequest.setOnClickListener {
            runTest("Single Request") {
                listOf(networkTester.runSingleTest(TestContext.BASELINE))
            }
        }

        binding.btnPostDoze.setOnClickListener {
            runTest("Post-Doze (will take ~35s)") {
                networkTester.runPostDozeTests()
            }
        }

        binding.btnDuringCall.setOnClickListener {
            runTest("During Call Context") {
                listOf(networkTester.runSingleTest(TestContext.DURING_CALL))
            }
        }

        binding.btnShowComparison.setOnClickListener {
            binding.tvResults.text = networkTester.generateComparison()
        }

        binding.btnExportJson.setOnClickListener {
            exportResults()
        }

        binding.btnClearLog.setOnClickListener {
            binding.tvResults.text = ""
        }

        binding.btnCopyLog.setOnClickListener {
            copyToClipboard()
        }

        // Show ADB commands helper
        binding.btnShowAdbCommands.setOnClickListener {
            showAdbCommands()
        }

        updateButtons(false)
    }

    private fun updateButtons(testRunActive: Boolean) {
        binding.btnBaseline.isEnabled = testRunActive
        binding.btnSingleRequest.isEnabled = testRunActive
        binding.btnPostDoze.isEnabled = testRunActive
        binding.btnDuringCall.isEnabled = testRunActive
        binding.btnShowComparison.isEnabled = testRunActive
        binding.btnExportJson.isEnabled = testRunActive
    }

    private fun runTest(name: String, test: suspend () -> List<dev.aditlal.networkmetrics.data.NetworkMetrics>) {
        setLoading(true)
        appendLog("Running: $name...")

        lifecycleScope.launch {
            try {
                val results = test()
                results.forEach { metrics ->
                    appendLog(metrics.toSummary())
                }
                appendLog("$name completed: ${results.size} requests")
            } catch (e: Exception) {
                appendLog("ERROR: ${e.message}")
            } finally {
                setLoading(false)
            }
        }
    }

    private fun appendLog(message: String) {
        val timestamp = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val current = binding.tvResults.text.toString()
        binding.tvResults.text = "$current\n[$timestamp] $message"

        // Scroll to bottom
        binding.scrollView.post {
            binding.scrollView.fullScroll(android.view.View.FOCUS_DOWN)
        }
    }

    private fun setLoading(loading: Boolean) {
        binding.progressBar.visibility = if (loading) android.view.View.VISIBLE else android.view.View.GONE
        binding.btnBaseline.isEnabled = !loading
        binding.btnSingleRequest.isEnabled = !loading
        binding.btnPostDoze.isEnabled = !loading
        binding.btnDuringCall.isEnabled = !loading
    }

    private fun exportResults() {
        val testRun = networkTester.getCurrentTestRun()
        if (testRun == null) {
            Toast.makeText(this, "No test run to export", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val json = gson.toJson(testRun)
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val fileName = "network_metrics_$timestamp.json"

            val file = File(getExternalFilesDir(null), fileName)
            file.writeText(json)

            appendLog("Exported to: ${file.absolutePath}")

            // Share option
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file
            )
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(shareIntent, "Share Results"))

        } catch (e: Exception) {
            appendLog("Export failed: ${e.message}")
        }
    }

    private fun copyToClipboard() {
        val text = binding.tvResults.text.toString()
        if (text.isBlank()) {
            Toast.makeText(this, "Nothing to copy", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("Network Metrics", text)
        clipboard.setPrimaryClip(clip)
        Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun showAdbCommands() {
        val commands = """
            |=== ADB Commands for Doze Testing ===
            |
            |# Force device into doze mode:
            |adb shell dumpsys deviceidle force-idle
            |
            |# Check current state:
            |adb shell dumpsys deviceidle get deep
            |
            |# Exit doze mode:
            |adb shell dumpsys deviceidle unforce
            |
            |# Full test sequence:
            |1. Run 'Baseline' tests
            |2. In terminal: adb shell dumpsys deviceidle force-idle
            |3. Wait 10-30 seconds
            |4. Run: adb shell dumpsys deviceidle unforce
            |5. Immediately tap 'Post-Doze' button
            |6. View comparison
            |
            |=== For Call Testing ===
            |1. Have someone call your test device
            |2. While ringing, tap 'During Call' button
            |3. Compare with baseline
        """.trimMargin()

        binding.tvResults.text = commands
    }
}
