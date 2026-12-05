package com.giu998.nethunterir.ir

import android.content.Context
import android.hardware.ConsumerIrManager
import com.giu998.nethunterir.R

sealed class TransmitResult {
    data class Success(
        val frequencyHz: Int,
        val protocolLabel: String,
        val durationMs: Long,
        val pulses: Int,
    ) : TransmitResult()

    data class Failure(val message: String) : TransmitResult()
}

/**
 * Unico punto di accesso all'emettitore. L'API pubblica ConsumerIrManager riceve
 * direttamente il pattern in microsecondi (alternanza mark/space).
 */
class IrTransmitter(context: Context) {
    private val appContext = context.applicationContext
    private val manager =
        context.applicationContext.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

    val hasEmitter: Boolean
        get() = manager?.hasIrEmitter() == true

    fun transmit(command: IrCommand): TransmitResult {
        if (!hasEmitter) return TransmitResult.Failure(appContext.getString(R.string.ir_no_emitter))
        val signal = try {
            IrEncoder.encode(command)
        } catch (error: IrEncodingException) {
            return TransmitResult.Failure(error.message ?: appContext.getString(R.string.ir_signal_not_encodable))
        } catch (error: IllegalArgumentException) {
            return TransmitResult.Failure(error.message ?: appContext.getString(R.string.ir_signal_invalid))
        }
        return transmit(signal, command.shortDescription)
    }

    fun transmit(signal: IrSignal, protocolLabel: String): TransmitResult {
        val emitter = manager
            ?: return TransmitResult.Failure(appContext.getString(R.string.ir_no_emitter))
        if (!emitter.hasIrEmitter()) {
            return TransmitResult.Failure(appContext.getString(R.string.ir_no_emitter))
        }
        if (!supportsFrequency(emitter, signal.frequency)) {
            return TransmitResult.Failure(
                appContext.getString(
                    R.string.ir_frequency_unsupported,
                    signal.frequency / 1000.0,
                ),
            )
        }

        val pattern = signal.durationsUs
        if (pattern.isEmpty() || pattern.any { it <= 0 }) {
            return TransmitResult.Failure(appContext.getString(R.string.ir_invalid_pattern))
        }

        return try {
            emitter.transmit(signal.frequency, pattern)
            TransmitResult.Success(
                frequencyHz = signal.frequency,
                protocolLabel = protocolLabel,
                durationMs = signal.durationUs / 1000L,
                pulses = pattern.size,
            )
        } catch (error: SecurityException) {
            TransmitResult.Failure(appContext.getString(R.string.ir_permission_denied))
        } catch (error: RuntimeException) {
            TransmitResult.Failure(error.message ?: appContext.getString(R.string.ir_transmit_failed))
        }
    }

    private fun supportsFrequency(emitter: ConsumerIrManager, frequencyHz: Int): Boolean {
        val ranges = try {
            emitter.carrierFrequencies
        } catch (_: RuntimeException) {
            return true
        } ?: return true
        if (ranges.isEmpty()) return true
        return ranges.any { frequencyHz in it.minFrequency..it.maxFrequency }
    }
}
