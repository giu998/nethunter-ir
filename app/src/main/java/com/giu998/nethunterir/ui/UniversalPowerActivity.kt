package com.giu998.nethunterir.ui

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.giu998.nethunterir.R
import com.giu998.nethunterir.data.IrRepository
import com.giu998.nethunterir.ir.IrTransmitter
import com.giu998.nethunterir.ir.TransmitResult
import com.giu998.nethunterir.ir.UniversalCandidate
import com.giu998.nethunterir.ir.UniversalPowerPlan
import java.util.Locale

class UniversalPowerActivity : Activity() {
    private lateinit var startButton: Button
    private lateinit var stopButton: Button
    private lateinit var progressLabel: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var planSummary: TextView
    private lateinit var logView: TextView

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var transmitter: IrTransmitter
    private lateinit var haptics: Haptics
    private var plan: List<UniversalCandidate> = emptyList()
    private var cursor = 0
    private var running = false

    private val nextRunnable = Runnable { sendCurrent() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_universal_power)

        transmitter = IrTransmitter(this)
        haptics = Haptics(this)
        startButton = findViewById(R.id.startButton)
        stopButton = findViewById(R.id.stopButton)
        progressLabel = findViewById(R.id.progressLabel)
        progressBar = findViewById(R.id.sequenceProgress)
        planSummary = findViewById(R.id.planSummary)
        logView = findViewById(R.id.logView)

        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
        startButton.setOnClickListener {
            haptics.tap(it)
            startSequence()
        }
        stopButton.setOnClickListener {
            haptics.tap(it)
            stopSequence(interrupted = true)
        }

        plan = UniversalPowerPlan.build(IrRepository.devices())
        progressBar.max = plan.size.coerceAtLeast(1)
        progressBar.progress = 0
        updatePlanSummary()

        if (plan.isEmpty()) {
            startButton.isEnabled = false
            progressLabel.setText(R.string.universal_no_codes)
            progressLabel.setTextColor(getColor(R.color.danger))
            logView.text = getString(R.string.universal_no_codes)
            logView.setTextColor(getColor(R.color.danger))
        }
    }

    private fun updatePlanSummary() {
        val totalUs = plan.sumOf { it.signal.durationUs }
        val milliseconds = (totalUs / 1000L) + (plan.size.toLong() * GAP_MS)
        planSummary.text = getString(
            R.string.universal_duration,
            plan.size,
            getString(R.string.universal_seconds, (milliseconds / 1000L).coerceAtLeast(1L)),
        )
    }

    private fun startSequence() {
        if (running || plan.isEmpty()) return
        running = true
        cursor = 0
        startButton.isEnabled = false
        stopButton.isEnabled = true
        progressBar.progress = 0
        progressLabel.setTextColor(getColor(R.color.neon_green))
        logView.setTextColor(getColor(R.color.neon_green))
        logView.text = ""
        sendCurrent()
    }

    private fun sendCurrent() {
        if (!running) return
        if (cursor >= plan.size) {
            finishSequence(interrupted = false)
            return
        }

        val candidate = plan[cursor]
        val number = cursor + 1
        progressLabel.text = getString(
            R.string.universal_progress,
            number,
            plan.size,
            "${candidate.brand} · ${candidate.command.name}",
        )

        val label = "${candidate.brand} · ${candidate.deviceModel} · ${candidate.command.name}"
        when (val result = transmitter.transmit(candidate.signal, candidate.command.shortDescription)) {
            is TransmitResult.Success -> {
                appendLog(
                    getString(
                        R.string.universal_log_tx,
                        number,
                        plan.size,
                        label,
                        candidate.command.shortDescription,
                        formatFrequency(result.frequencyHz),
                    ),
                )
            }

            is TransmitResult.Failure -> {
                appendLog(
                    getString(
                        R.string.universal_log_error,
                        number,
                        plan.size,
                        label,
                        result.message,
                    ),
                )
            }
        }

        progressBar.progress = number
        cursor++
        if (cursor >= plan.size) {
            // Lascia partire l'ultima trasmissione e attendi il gap prima dello stato finale.
            handler.postDelayed({ finishSequence(interrupted = false) }, GAP_MS)
        } else {
            // transmit() è sincrona: al ritorno il segnale è già stato emesso, quindi
            // basta aggiungere il gap richiesto prima del codice successivo.
            handler.postDelayed(nextRunnable, GAP_MS)
        }
    }

    private fun stopSequence(interrupted: Boolean) {
        if (!running) return
        running = false
        handler.removeCallbacks(nextRunnable)
        handler.removeCallbacksAndMessages(null)
        startButton.isEnabled = plan.isNotEmpty()
        stopButton.isEnabled = false
        if (interrupted) {
            progressLabel.setText(R.string.universal_stopped)
            progressLabel.setTextColor(getColor(R.color.danger))
            appendLog(getString(R.string.universal_stopped))
        }
    }

    private fun finishSequence(interrupted: Boolean) {
        running = false
        handler.removeCallbacks(nextRunnable)
        handler.removeCallbacksAndMessages(null)
        startButton.isEnabled = plan.isNotEmpty()
        stopButton.isEnabled = false
        if (!interrupted) {
            progressLabel.text = getString(R.string.universal_finished, plan.size)
            progressLabel.setTextColor(getColor(R.color.neon_cyan))
            progressBar.progress = plan.size
            appendLog(getString(R.string.universal_finished, plan.size))
        }
    }

    private fun appendLog(line: String) {
        if (logView.text.isNotEmpty()) logView.append("\n")
        logView.append(line)
        val scroll = logView.parent as? ScrollView
        scroll?.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun formatFrequency(frequencyHz: Int): String =
        String.format(Locale.getDefault(), "%.1f kHz", frequencyHz / 1000.0)

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private const val GAP_MS = 150L
    }
}
