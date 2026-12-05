package com.giu998.nethunterir.ir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IrParserTest {

    @Test
    fun `parses header raw and parsed blocks without header warnings`() {
        val text = """
            Filetype: IR signals file
            Version: 1
            #
            name: Power
            type: raw
            frequency: 38000
            duty_cycle: 0.330000
            data: 9000 4500 560 560 560 1687
            #
            name: Volume_up
            type: parsed
            protocol: NEC
            address: 04 00 00 00
            command: 08 00 00 00
        """.trimIndent()

        val result = IrParser.parse(text)

        assertEquals(2, result.commands.size)
        assertTrue(result.warnings.isEmpty())
        val raw = result.commands[0]
        assertEquals(IrSignalType.RAW, raw.type)
        assertEquals(38000, raw.frequency)
        assertEquals(6, raw.rawData?.size)
        assertNull(raw.error)
        val parsed = result.commands[1]
        assertEquals(IrSignalType.PARSED, parsed.type)
        assertEquals("NEC", parsed.protocol)
        assertEquals("04 00 00 00", parsed.address)
        assertEquals(38000, parsed.frequency)
    }

    @Test
    fun `keeps unsupported protocol and malformed commands non fatal`() {
        val text = """
            Filetype: IR signals file
            #
            name: Unsupported
            type: parsed
            protocol: Kaseikyo
            address: 40 04 01 00
            command: 00 00 00 00
            #
            name: BrokenRaw
            type: raw
            frequency: nope
            data: 9000 4500 abc
        """.trimIndent()

        val result = IrParser.parse(text)

        assertEquals(2, result.commands.size)
        assertEquals("Unsupported protocol Kaseikyo", result.commands[0].error)
        assertNotNull(result.commands[1].error)
        assertTrue(result.commands.none { it.isSupported })
    }

    @Test
    fun `supports multiline raw data and ignores unknown block types`() {
        val text = """
            Filetype: IR signals file
            #
            name: Split
            type: raw
            frequency: 38000
            data: 9000 4500
            560 560 560 1687
            #
            name: Unknown
            type: mystery
            data: 1 2
        """.trimIndent()

        val result = IrParser.parse(text)

        assertEquals(1, result.commands.size)
        assertEquals(6, result.commands[0].rawData?.size)
        assertEquals(1, result.warnings.size)
    }

    @Test
    fun `parsed protocol matching is case insensitive`() {
        val text = """
            Filetype: IR signals file
            #
            name: Power
            type: parsed
            protocol: necext
            address: 34 12 00 00
            command: 78 56 00 00
        """.trimIndent()

        val command = IrParser.parse(text).commands.single()

        assertNull(command.error)
        assertEquals(38000, command.frequency)
    }
}
