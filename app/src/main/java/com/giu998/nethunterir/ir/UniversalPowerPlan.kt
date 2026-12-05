package com.giu998.nethunterir.ir

import java.util.Locale

data class UniversalCandidate(
    val brand: String,
    val deviceModel: String,
    val command: IrCommand,
    val signal: IrSignal,
)

/**
 * Costruisce la playlist TV-B-Gone esclusivamente dai file indicizzati.
 * Per ogni brand usa tutti i comandi Power/Power_off unici, scartando duplicati identici.
 */
object UniversalPowerPlan {
    val primaryBrands = listOf(
        "Samsung",
        "LG",
        "Sony",
        "Philips",
        "Panasonic",
        "Hisense",
        "TCL",
        "Xiaomi",
    )

    fun build(devices: List<IrDevice>): List<UniversalCandidate> {
        val result = mutableListOf<UniversalCandidate>()
        val seenSignals = mutableSetOf<String>()

        val orderedDevices = devices
            .filter { isTv(it.category) }
            .sortedWith(
                compareBy<IrDevice>(
                    { primaryRank(it.brand) },
                    { normalizeToken(it.brand) },
                    { normalizeToken(it.model) },
                ),
            )

        orderedDevices.forEach { device ->
            val brandLabel = primaryBrands.firstOrNull { primaryBrand ->
                normalizeToken(device.brand).startsWith(normalizeToken(primaryBrand))
            } ?: device.brand
            val powerCommands = device.commands
                .filter { isPowerCommand(it.name) && it.error == null }
                .sortedBy { if (normalizeToken(it.name) == "poweroff") 0 else 1 }
            for (command in powerCommands) {
                val signal = try {
                    IrEncoder.encode(command)
                } catch (_: IrEncodingException) {
                    continue
                }
                if (seenSignals.add(IrEncoder.fingerprint(signal))) {
                    result += UniversalCandidate(
                        brand = brandLabel,
                        deviceModel = device.model,
                        command = command,
                        signal = signal,
                    )
                }
            }
        }
        return result
    }

    private fun primaryRank(brand: String): Int {
        val normalized = normalizeToken(brand)
        val index = primaryBrands.indexOfFirst {
            normalized.startsWith(normalizeToken(it))
        }
        return if (index >= 0) index else primaryBrands.size
    }

    fun isPowerCommand(name: String): Boolean {
        val normalized = normalizeToken(name)
        return normalized == "power" || normalized == "poweroff"
    }

    private fun isTv(category: String): Boolean {
        val normalized = normalizeToken(category)
        return normalized == "tv" ||
            normalized == "tvs" ||
            normalized == "television" ||
            normalized == "televisions"
    }

    private fun normalizeToken(value: String): String =
        value.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
}
