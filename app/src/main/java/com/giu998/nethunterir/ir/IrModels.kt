package com.giu998.nethunterir.ir

import java.io.Serializable
import java.util.Locale

/** Origine di un file: asset bundled oppure documento ottenuto tramite SAF. */
data class IrSource(val kind: Kind, val locator: String) : Serializable {
    enum class Kind { ASSET, DOCUMENT }

    val isAsset: Boolean get() = kind == Kind.ASSET
}

/** Un telecomando corrisponde a un singolo file .ir. */
data class IrDevice(
    val source: IrSource,
    val relativePath: String,
    val category: String,
    val brand: String,
    val model: String,
    val commands: List<IrCommand>,
) : Serializable {
    val id: String get() = source.locator
    val favoriteKey: String get() = "${source.kind.name}:$relativePath"
    val supportedCount: Int get() = commands.count { it.error == null }
}

enum class IrSignalType { RAW, PARSED }

/**
 * Comando letto dal file. I campi parsed restano nel formato originale fino all'encoding,
 * così l'interfaccia può mostrare esattamente protocollo, indirizzo e comando del database.
 */
data class IrCommand(
    val name: String,
    val type: IrSignalType,
    val protocol: String,
    val frequency: Int,
    val address: String? = null,
    val command: String? = null,
    val rawData: IntArray? = null,
    val error: String? = null,
) : Serializable {
    val isSupported: Boolean get() = error == null

    val shortDescription: String
        get() = if (type == IrSignalType.RAW) {
            "RAW · ${frequency / 1000.0} kHz"
        } else {
            protocol.uppercase(Locale.ROOT)
        }
}

data class IrSignal(val frequency: Int, val durationsUs: IntArray) {
    val durationUs: Long get() = durationsUs.sumOf { it.toLong() }
}

data class IrParseResult(
    val commands: List<IrCommand>,
    val warnings: List<String> = emptyList(),
)
