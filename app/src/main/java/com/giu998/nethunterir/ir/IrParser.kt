package com.giu998.nethunterir.ir

import java.util.Locale

/** Parser tollerante del formato testuale "IR signals file" di Flipper Zero. */
object IrParser {

    fun parse(text: String): IrParseResult {
        val commands = mutableListOf<IrCommand>()
        val warnings = mutableListOf<String>()
        val fields = linkedMapOf<String, String>()
        var dataContinuation = false

        fun finishBlock() {
            if (fields.isEmpty()) return
            if (fields["name"] == null && fields["type"] == null) {
                fields.clear()
                return
            }
            val blockNumber = commands.size + 1
            val name = fields["name"]?.trim().orEmpty().ifEmpty { "Command $blockNumber" }
            when (fields["type"]?.trim()?.lowercase(Locale.ROOT)) {
                "raw" -> commands += parseRaw(name, fields)
                "parsed" -> commands += parseParsed(name, fields)
                else -> {
                    val type = fields["type"] ?: "missing"
                    warnings += "$name: block type '$type' ignored"
                }
            }
            fields.clear()
        }

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line == "#" -> {
                    finishBlock()
                    dataContinuation = false
                }

                line.isEmpty() || line.startsWith("#") -> Unit

                KEY_VALUE.matches(line) -> {
                    val separator = line.indexOf(':')
                    val key = line.substring(0, separator).trim().lowercase(Locale.ROOT)
                    val value = line.substring(separator + 1).trim()
                    if (key == "filetype" || key == "version") return@forEach
                    // Alcuni file non validi ripetono un campo: conserva l'ultimo valore.
                    fields[key] = value
                    dataContinuation = key == "data"
                }

                // Gestisce anche payload raw spezzati su più righe.
                dataContinuation && fields["type"]?.equals("raw", true) == true -> {
                    fields["data"] = fields["data"].orEmpty() + " " + line
                }
            }
        }
        finishBlock()
        return IrParseResult(commands, warnings)
    }

    private fun parseRaw(name: String, fields: Map<String, String>): IrCommand {
        val frequency = fields["frequency"]?.toIntOrNull()
        val rawText = fields["data"]?.trim().orEmpty()
        var error: String? = null
        val data = if (rawText.isEmpty()) {
            intArrayOf()
        } else {
            try {
                rawText.split(WHITESPACE).map { token ->
                    token.toInt().also { require(it > 0) }
                }.toIntArray()
            } catch (_: RuntimeException) {
                error = "Invalid raw data"
                intArrayOf()
            }
        }
        if (frequency == null || frequency <= 0) error = "Invalid raw frequency"
        if (error == null && data.isEmpty()) error = "Missing raw data"

        return IrCommand(
            name = name,
            type = IrSignalType.RAW,
            protocol = "RAW",
            frequency = frequency ?: 0,
            rawData = data,
            error = error,
        )
    }

    private fun parseParsed(name: String, fields: Map<String, String>): IrCommand {
        val protocol = fields["protocol"]?.trim().orEmpty().ifEmpty { "Unknown" }
        val address = fields["address"]?.trim()
        val command = fields["command"]?.trim()
        val error = when {
            !IrEncoder.supports(protocol) -> "Unsupported protocol $protocol"
            address.isNullOrEmpty() || command.isNullOrEmpty() ->
                "Missing address/command"
            !IrEncoder.areValidHexFields(address, command) ->
                "Invalid hexadecimal address/command"
            else -> null
        }
        return IrCommand(
            name = name,
            type = IrSignalType.PARSED,
            protocol = protocol,
            frequency = IrEncoder.frequencyFor(protocol) ?: 0,
            address = address,
            command = command,
            error = error,
        )
    }

    private val KEY_VALUE = Regex("^[^:]+:.+$")
    private val WHITESPACE = Regex("\\s+")
}
