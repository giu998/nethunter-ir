package com.giu998.nethunterir.ir

import java.util.Locale
import kotlin.math.roundToLong

/**
 * Converte i comandi Flipper in durate mark/space espresse in microsecondi.
 * La conversione in cicli del carrier avviene solo subito prima di transmit().
 */
object IrEncoder {
    private val protocolNames = mapOf(
        "nec" to "NEC",
        "necext" to "NECext",
        "samsung32" to "Samsung32",
        "sirc" to "SIRC",
        "sirc15" to "SIRC15",
        "sirc20" to "SIRC20",
        "rc5" to "RC5",
        "rc6" to "RC6",
    )

    val supportedProtocols: Set<String> = protocolNames.values.toSet()

    fun supports(protocol: String): Boolean = protocol.lowercase(Locale.ROOT) in protocolNames

    fun canonicalProtocol(protocol: String): String? = protocolNames[protocol.lowercase(Locale.ROOT)]

    fun frequencyFor(protocol: String): Int? = when (canonicalProtocol(protocol)) {
        "NEC", "NECext", "Samsung32" -> 38_000
        "SIRC", "SIRC15", "SIRC20" -> 40_000
        "RC5", "RC6" -> 36_000
        else -> null
    }

    fun areValidHexFields(address: String, command: String): Boolean = try {
        parseHexValue(address)
        parseHexValue(command)
        true
    } catch (_: IllegalArgumentException) {
        false
    }

    fun encode(command: IrCommand): IrSignal {
        command.error?.let { throw IrEncodingException(it) }
        return when (command.type) {
            IrSignalType.RAW -> {
                val data = command.rawData
                if (command.frequency <= 0 || data == null || data.isEmpty()) {
                    throw IrEncodingException("Invalid raw signal")
                }
                IrSignal(command.frequency, data.copyOf())
            }

            IrSignalType.PARSED -> encodeParsed(
                command.protocol,
                command.address.orEmpty(),
                command.command.orEmpty(),
            )
        }
    }

    fun encodeParsed(protocol: String, addressText: String, commandText: String): IrSignal {
        val canonical = canonicalProtocol(protocol)
            ?: throw IrEncodingException("Unsupported protocol $protocol")
        val address = try {
            parseHexValue(addressText)
        } catch (_: IllegalArgumentException) {
            throw IrEncodingException("Invalid hexadecimal address")
        }
        val command = try {
            parseHexValue(commandText)
        } catch (_: IllegalArgumentException) {
            throw IrEncodingException("Invalid hexadecimal command")
        }

        val durations = when (canonical) {
            "NEC" -> encodeNec(address, command, extended = false)
            "NECext" -> encodeNec(address, command, extended = true)
            "Samsung32" -> encodeSamsung32(address, command)
            "SIRC" -> encodeSirc(address, command, addressBits = 5)
            "SIRC15" -> encodeSirc(address, command, addressBits = 8)
            "SIRC20" -> encodeSirc(address, command, addressBits = 13)
            "RC5" -> encodeRc5(address, command)
            "RC6" -> encodeRc6(address, command)
            else -> throw IrEncodingException("Unsupported protocol $protocol")
        }
        return IrSignal(frequencyFor(canonical)!!, durations)
    }

    private fun encodeNec(address: Long, command: Long, extended: Boolean): IntArray {
        val out = TimingBuilder()
        out.mark(9000).space(4500)
        if (extended) {
            // Formato Flipper NECext: 16 bit address + 16 bit command, senza inversi.
            out.lsbPulseDistance(address and 0xFFFF, 16, 562, 562, 1687)
            out.lsbPulseDistance(command and 0xFFFF, 16, 562, 562, 1687)
        } else {
            val addressByte = address and 0xFF
            val commandByte = command and 0xFF
            out.lsbPulseDistance(addressByte, 8, 562, 562, 1687)
            out.lsbPulseDistance(addressByte.inv() and 0xFF, 8, 562, 562, 1687)
            out.lsbPulseDistance(commandByte, 8, 562, 562, 1687)
            out.lsbPulseDistance(commandByte.inv() and 0xFF, 8, 562, 562, 1687)
        }
        return out.mark(562).toIntArray()
    }

    private fun encodeSamsung32(address: Long, command: Long): IntArray {
        val out = TimingBuilder()
        val addressByte = address and 0xFF
        val commandByte = command and 0xFF
        out.mark(4500).space(4500)
        out.lsbPulseDistance(addressByte, 8, 560, 560, 1690)
        out.lsbPulseDistance(addressByte, 8, 560, 560, 1690)
        out.lsbPulseDistance(commandByte, 8, 560, 560, 1690)
        out.lsbPulseDistance(commandByte.inv() and 0xFF, 8, 560, 560, 1690)
        return out.mark(560).toIntArray()
    }

    private fun encodeSirc(address: Long, command: Long, addressBits: Int): IntArray {
        val out = TimingBuilder()
        out.mark(2400).space(600)
        out.lsbSirc(command and 0x7F, 7)
        out.lsbSirc(address and mask(addressBits), addressBits)
        return out.toIntArray()
    }

    private fun encodeRc5(address: Long, command: Long): IntArray {
        // Due start bit, toggle=0, address a 5 bit e command a 6 bit, tutti MSB first.
        val bits = mutableListOf(1, 1, 0)
        bits += msbBits(address and 0x1F, 5)
        bits += msbBits(command and 0x3F, 6)
        return manchester(bits, halfBitUs = 889, doubleWidthBit = null)
    }

    private fun encodeRc6(address: Long, command: Long): IntArray {
        val out = TimingBuilder()
        out.mark(2666).space(889)
        // Start=1, mode=000, trailer/toggle=0 (quest'ultimo largo il doppio).
        val bits = mutableListOf(1, 0, 0, 0, 0)
        bits += msbBits(address and 0xFF, 8)
        bits += msbBits(command and 0xFF, 8)
        out.manchester(bits, halfBitUs = 444, doubleWidthBit = 4)
        return out.toIntArray()
    }

    private fun manchester(bits: List<Int>, halfBitUs: Int, doubleWidthBit: Int?): IntArray =
        TimingBuilder().manchester(bits, halfBitUs, doubleWidthBit).toIntArray()

    /**
     * Utility per HAL/API vendor che richiedono i cicli carrier. L'API Android
     * ConsumerIrManager.transmit() standard riceve invece i microsecondi.
     */
    fun microsecondsToCycles(frequencyHz: Int, durationsUs: IntArray): IntArray {
        require(frequencyHz > 0) { "Invalid frequency" }
        require(durationsUs.isNotEmpty()) { "Empty pattern" }
        return IntArray(durationsUs.size) { index ->
            val duration = durationsUs[index]
            require(duration > 0) { "Non-positive duration" }
            val cycles = (duration.toLong() * frequencyHz / 1_000_000.0).roundToLong()
            cycles.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        }
    }

    /** Chiave completa usata per non trasmettere due volte lo stesso codice in Universal Power. */
    fun fingerprint(signal: IrSignal): String = buildString(signal.durationsUs.size * 5) {
        append(signal.frequency)
        signal.durationsUs.forEach { append(',').append(it) }
    }

    private fun parseHexValue(text: String): Long {
        val tokens = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        require(tokens.isNotEmpty() && tokens.size <= 4) { "Invalid hexadecimal field" }
        val normalized = tokens.map { token ->
            val value = if (token.startsWith("0x", true)) token.substring(2) else token
            require(value.isNotEmpty() && value.all { it in HEX_DIGITS }) { "Invalid hex value" }
            value
        }

        // Flipper salva quattro byte little-endian ("04 00 00 00"). Accetta anche
        // la forma compatta "20DF" usata da alcuni file creati manualmente.
        return if (normalized.size == 1 && normalized[0].length > 2) {
            normalized[0].toLong(16).also { require(it <= 0xFFFF_FFFFL) }
        } else {
            require(normalized.all { it.length <= 2 }) { "Invalid hex byte" }
            normalized.foldIndexed(0L) { index, acc, byte ->
                acc or (byte.toLong(16) shl (index * 8))
            }
        }
    }

    private fun msbBits(value: Long, count: Int): List<Int> =
        (count - 1 downTo 0).map { bit -> ((value ushr bit) and 1L).toInt() }

    private fun mask(bits: Int): Long = if (bits == 64) -1 else (1L shl bits) - 1L

    private const val HEX_DIGITS = "0123456789abcdefABCDEF"

    /** Mantiene la polarità e unisce durate contigue generate da Manchester. */
    private class TimingBuilder {
        private val durations = mutableListOf<Int>()
        private val levels = mutableListOf<Boolean>()

        fun mark(durationUs: Int) = add(true, durationUs)
        fun space(durationUs: Int) = add(false, durationUs)

        fun lsbPulseDistance(
            value: Long,
            count: Int,
            markUs: Int,
            zeroSpaceUs: Int,
            oneSpaceUs: Int,
        ) = apply {
            for (bit in 0 until count) {
                val one = ((value ushr bit) and 1L) != 0L
                mark(markUs).space(if (one) oneSpaceUs else zeroSpaceUs)
            }
        }

        fun lsbSirc(value: Long, count: Int) = apply {
            for (bit in 0 until count) {
                val one = ((value ushr bit) and 1L) != 0L
                mark(if (one) 1200 else 600).space(600)
            }
        }

        fun manchester(bits: List<Int>, halfBitUs: Int, doubleWidthBit: Int?) = apply {
            bits.forEachIndexed { index, bit ->
                val half = if (index == doubleWidthBit) halfBitUs * 2 else halfBitUs
                // Convenzione Flipper: 1 = mark→space, 0 = space→mark.
                if (bit == 1) mark(half).space(half) else space(half).mark(half)
            }
        }

        private fun add(mark: Boolean, durationUs: Int) = apply {
            require(durationUs > 0)
            if (levels.isNotEmpty() && levels.last() == mark) {
                durations[durations.lastIndex] += durationUs
            } else {
                require(!(levels.isEmpty() && !mark)) { "Il pattern deve iniziare con un mark" }
                levels += mark
                durations += durationUs
            }
        }

        fun toIntArray(): IntArray = durations.toIntArray()
    }
}

class IrEncodingException(message: String) : Exception(message)
