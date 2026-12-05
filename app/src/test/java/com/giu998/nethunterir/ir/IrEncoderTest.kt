package com.giu998.nethunterir.ir

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IrEncoderTest {

    @Test
    fun `NEC encodes address command and inverses LSB first`() {
        val signal = IrEncoder.encodeParsed("NEC", "04 00 00 00", "08 00 00 00")

        assertEquals(38000, signal.frequency)
        assertEquals(67, signal.durationsUs.size)
        assertEquals(9000, signal.durationsUs[0])
        assertEquals(4500, signal.durationsUs[1])
        assertEquals(562, signal.durationsUs[2])
        assertEquals(562, signal.durationsUs[3])
        assertEquals(562, signal.durationsUs[4])
        assertEquals(562, signal.durationsUs[5])
        // Address 0x04: il terzo bit LSB è 1.
        assertEquals(562, signal.durationsUs[6])
        assertEquals(1687, signal.durationsUs[7])
        // Ultimo bit del complemento di command 0x08 (0xF7): bit 7 = 1.
        assertEquals(562, signal.durationsUs[64])
        assertEquals(1687, signal.durationsUs[65])
        assertEquals(562, signal.durationsUs[66])
    }

    @Test
    fun `NECext uses full 16 bit address and 16 bit command`() {
        val signal = IrEncoder.encodeParsed("NECext", "34 12 00 00", "78 56 00 00")

        assertEquals(67, signal.durationsUs.size)
        // Address 0x1234, bit2 = 1.
        assertEquals(1687, signal.durationsUs[7])
        // Command 0x5678: bit3 = 1 (offset bit 16 + 3).
        assertEquals(1687, signal.durationsUs[41])
        // Nessun byte inverso automatico: il bit 7 del command (0) resta 0.
        assertEquals(562, signal.durationsUs[49])
    }

    @Test
    fun `Samsung32 repeats address byte and uses Samsung timings`() {
        val signal = IrEncoder.encodeParsed("Samsung32", "07 00 00 00", "02 00 00 00")

        assertEquals(67, signal.durationsUs.size)
        assertEquals(4500, signal.durationsUs[0])
        assertEquals(4500, signal.durationsUs[1])
        assertEquals(560, signal.durationsUs[2])
        assertEquals(1690, signal.durationsUs[3])
        // Seconda copia dell'address.
        assertEquals(560, signal.durationsUs[18])
        assertEquals(1690, signal.durationsUs[19])
        assertEquals(560, signal.durationsUs.last())
    }

    @Test
    fun `SIRC encodes command and address LSB first at 40 kHz`() {
        val signal = IrEncoder.encodeParsed("SIRC", "01 00 00 00", "15 00 00 00")

        assertEquals(40000, signal.frequency)
        assertEquals(26, signal.durationsUs.size)
        assertEquals(2400, signal.durationsUs[0])
        assertEquals(600, signal.durationsUs[1])
        assertEquals(1200, signal.durationsUs[2])
        assertEquals(600, signal.durationsUs[3])
        assertEquals(600, signal.durationsUs[4])
        assertEquals(600, signal.durationsUs[5])
        assertEquals(1200, signal.durationsUs[6])
        // Address 0x01 LSB first: il primo bit trasmesso è 1, quindi mark lungo.
        assertEquals(1200, signal.durationsUs[16])
        assertEquals(600, signal.durationsUs[17])
        // Gli ultimi quattro bit dell'address sono 0.
        assertEquals(600, signal.durationsUs[24])
        assertEquals(600, signal.durationsUs[25])
    }

    @Test
    fun `RC5 and RC6 produce valid Manchester patterns at 36 kHz`() {
        val rc5 = IrEncoder.encodeParsed("RC5", "00 00 00 00", "0C 00 00 00")
        val rc6 = IrEncoder.encodeParsed("RC6", "00 00 00 00", "0C 00 00 00")

        assertEquals(36000, rc5.frequency)
        assertEquals(36000, rc6.frequency)
        assertTrue(rc5.durationsUs.all { it > 0 })
        assertTrue(rc6.durationsUs.all { it > 0 })
        assertEquals(889, rc5.durationsUs[0])
        assertEquals(889, rc5.durationsUs[1])
        assertEquals(889, rc5.durationsUs[2])
        assertEquals(1778, rc5.durationsUs[3])
        assertEquals(2666, rc6.durationsUs[0])
        assertEquals(889, rc6.durationsUs[1])
        assertEquals(444, rc6.durationsUs[2])
        assertEquals(888, rc6.durationsUs[3])
    }

    @Test
    fun `converts microseconds to carrier cycles for vendor HALs`() {
        val cycles = IrEncoder.microsecondsToCycles(38000, intArrayOf(9000, 4500, 26, 1))

        assertArrayEquals(intArrayOf(342, 171, 1, 1), cycles)
        assertEquals(38, IrEncoder.microsecondsToCycles(38000, intArrayOf(1000)).single())
    }

    @Test
    fun `raw signal is passed through unchanged in microseconds`() {
        val command = IrCommand(
            name = "Raw",
            type = IrSignalType.RAW,
            protocol = "RAW",
            frequency = 38000,
            rawData = intArrayOf(9000, 4500, 560, 560),
        )

        val signal = IrEncoder.encode(command)

        assertArrayEquals(intArrayOf(9000, 4500, 560, 560), signal.durationsUs)
        assertArrayEquals(intArrayOf(342, 171, 21, 21), IrEncoder.microsecondsToCycles(38000, signal.durationsUs))
    }

    @Test
    fun `unsupported protocol and malformed hex fail with clear errors`() {
        val unsupported = runCatching {
            IrEncoder.encodeParsed("Kaseikyo", "40 04 01 00", "00 00 00 00")
        }.exceptionOrNull()
        val malformed = runCatching {
            IrEncoder.encodeParsed("NEC", "ZZ 00 00 00", "08 00 00 00")
        }.exceptionOrNull()

        assertTrue(unsupported is IrEncodingException)
        assertEquals("Unsupported protocol Kaseikyo", unsupported?.message)
        assertTrue(malformed is IrEncodingException)
    }

    @Test
    fun `fingerprint changes when timings or frequency change`() {
        val first = IrEncoder.encodeParsed("NEC", "04 00 00 00", "08 00 00 00")
        val second = IrEncoder.encodeParsed("NEC", "04 00 00 00", "09 00 00 00")

        assertNotEquals(IrEncoder.fingerprint(first), IrEncoder.fingerprint(second))
    }
}
