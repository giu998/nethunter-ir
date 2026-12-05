package com.giu998.nethunterir.ui

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.GridLayout
import android.widget.TextView
import android.widget.Toast
import com.giu998.nethunterir.R
import com.giu998.nethunterir.data.UserDataStore
import com.giu998.nethunterir.ir.IrCommand
import com.giu998.nethunterir.ir.IrDevice
import com.giu998.nethunterir.ir.IrSignalType
import com.giu998.nethunterir.ir.IrTransmitter
import com.giu998.nethunterir.ir.TransmitResult

class RemoteActivity : Activity() {
    private lateinit var transmitter: IrTransmitter
    private lateinit var haptics: Haptics
    private lateinit var txIndicator: TextView
    private lateinit var commandsGrid: GridLayout
    private lateinit var userData: UserDataStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_remote)

        @Suppress("DEPRECATION")
        val device = intent.getSerializableExtra(EXTRA_DEVICE) as? IrDevice
        if (device == null) {
            Toast.makeText(this, R.string.remote_unavailable, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        transmitter = IrTransmitter(this)
        haptics = Haptics(this)
        userData = UserDataStore(this)
        userData.recordRecentDevice(device.favoriteKey)
        txIndicator = findViewById(R.id.txIndicator)
        commandsGrid = findViewById(R.id.commandsGrid)

        findViewById<Button>(R.id.backButton).setOnClickListener { finish() }
        findViewById<TextView>(R.id.remoteTitle).text = device.model
        findViewById<TextView>(R.id.remoteMeta).text = getString(
            R.string.model_meta,
            device.category,
            device.brand,
        )

        val unsupported = device.commands.count { !it.isSupported }
        val warning = findViewById<TextView>(R.id.unsupportedWarning)
        val emitterWarning = if (transmitter.hasEmitter) "" else getString(R.string.ir_not_supported)
        val unsupportedText = if (unsupported > 0) {
            getString(R.string.remote_unsupported_summary, unsupported)
        } else {
            ""
        }
        val warningText = listOf(emitterWarning, unsupportedText).filter { it.isNotBlank() }
            .joinToString("\n")
        if (warningText.isBlank()) {
            warning.visibility = View.GONE
        } else {
            warning.visibility = View.VISIBLE
            warning.text = warningText
        }

        commandsGrid.columnCount = if (resources.configuration.screenWidthDp >= 600) 3 else 2
        val orderedCommands = device.commands.sortedWith(
            compareByDescending<IrCommand> {
                userData.isFavoriteCommand(device.favoriteKey, it.name)
            },
        )
        if (orderedCommands.isEmpty()) {
            txIndicator.setText(R.string.remote_no_commands)
            txIndicator.setTextColor(getColor(R.color.danger))
        } else {
            orderedCommands.forEach { addCommand(it, device.favoriteKey) }
        }
    }

    private fun addCommand(command: IrCommand, deviceKey: String) {
        val view = layoutInflater.inflate(R.layout.item_command_button, commandsGrid, false)
        val name = view.findViewById<TextView>(R.id.commandName)
        val meta = view.findViewById<TextView>(R.id.commandMeta)
        val favorite = view.findViewById<TextView>(R.id.commandFavorite)
        name.text = command.name
        updateCommandFavorite(favorite, deviceKey, command.name)
        favorite.setOnClickListener {
            haptics.tap(favorite)
            userData.toggleFavoriteCommand(deviceKey, command.name)
            updateCommandFavorite(favorite, deviceKey, command.name)
        }
        meta.text = when {
            !command.isSupported -> command.error.orEmpty()
            command.type == IrSignalType.RAW -> getString(
                R.string.command_raw,
                command.frequency / 1000.0,
            )
            else -> "${command.shortDescription} · ${getString(R.string.command_ready)}"
        }

        if (!command.isSupported) {
            view.isEnabled = false
            view.alpha = 0.72f
            meta.setTextColor(getColor(R.color.danger))
        } else {
            view.setOnClickListener {
                haptics.tap(it)
                showResult(transmitter.transmit(command))
            }
        }

        val params = GridLayout.LayoutParams().apply {
            width = 0
            height = ViewGroup.LayoutParams.WRAP_CONTENT
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            rowSpec = GridLayout.spec(GridLayout.UNDEFINED)
            setMargins(dp(4), dp(4), dp(4), dp(4))
        }
        commandsGrid.addView(view, params)
    }

    private fun updateCommandFavorite(star: TextView, deviceKey: String, commandName: String) {
        val favorite = userData.isFavoriteCommand(deviceKey, commandName)
        star.text = getString(
            if (favorite) R.string.favorite_star_filled else R.string.favorite_star_outline,
        )
        star.setTextColor(getColor(if (favorite) R.color.neon_green else R.color.text_secondary))
        star.contentDescription = getString(
            if (favorite) R.string.favorite_remove else R.string.favorite_add,
        )
    }

    private fun showResult(result: TransmitResult) {
        when (result) {
            is TransmitResult.Success -> {
                txIndicator.setTextColor(getColor(R.color.neon_green))
                txIndicator.text = getString(
                    R.string.remote_tx,
                    result.protocolLabel,
                    result.frequencyHz / 1000.0,
                    result.durationMs,
                    result.pulses,
                )
                txIndicator.animate().cancel()
                txIndicator.alpha = 0.45f
                txIndicator.animate().alpha(1f).setDuration(260L).start()
            }

            is TransmitResult.Failure -> {
                txIndicator.setTextColor(getColor(R.color.danger))
                txIndicator.text = getString(R.string.remote_error, result.message)
                Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_DEVICE = "com.giu998.nethunterir.EXTRA_DEVICE"
    }
}
