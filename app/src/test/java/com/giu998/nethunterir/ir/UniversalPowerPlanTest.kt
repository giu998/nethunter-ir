package com.giu998.nethunterir.ir

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalPowerPlanTest {

    @Test
    fun `includes only TV power codes ordered by primary brands and deduplicates signals`() {
        val devices = UniversalPowerPlan.primaryBrands.mapIndexed { index, brand ->
            val command = "%02X".format(index + 1)
            device(
                brand = brand,
                category = "TVs",
                model = "${brand}_demo",
                commands = listOf(
                    parsedCommand("Power", command),
                    parsedCommand("Power_off", command),
                    parsedCommand("Power_on", "F0"),
                ),
            )
        } + listOf(
            // Stesso segnale Samsung: deve essere deduplicato.
            device("Samsung", "TVs", "Samsung_duplicate", listOf(parsedCommand("Power", "01"))),
            // Categoria non TV: deve essere esclusa.
            device("Samsung", "Audio", "Samsung_audio", listOf(parsedCommand("Power", "7F"))),
        )

        val plan = UniversalPowerPlan.build(devices)

        assertEquals(UniversalPowerPlan.primaryBrands, plan.map { it.brand })
        assertEquals(8, plan.size)
        assertTrue(plan.all { it.command.name == "Power_off" })
    }

    @Test
    fun `includes non primary TV brands after the primary ones`() {
        val devices = listOf(
            device("Sharp", "TVs", "sharp", listOf(parsedCommand("Power", "03"))),
            device("Samsung", "TVs", "samsung", listOf(parsedCommand("Power", "01"))),
            device("Hisense", "TVs", "hisense", listOf(parsedCommand("Power", "02"))),
        )

        val plan = UniversalPowerPlan.build(devices)

        assertEquals(listOf("Samsung", "Hisense", "Sharp"), plan.map { it.brand })
    }

    @Test
    fun `ignores unsupported commands and returns empty plan without TV database`() {
        val unsupported = IrCommand(
            name = "Power",
            type = IrSignalType.PARSED,
            protocol = "Kaseikyo",
            frequency = 0,
            address = "40 04 01 00",
            command = "00 00 00 00",
            error = "Unsupported protocol Kaseikyo",
        )
        val devices = listOf(
            device("Samsung", "TVs", "bad", listOf(unsupported)),
            device("Sony", "Audio", "audio", listOf(parsedCommand("Power", "01"))),
        )

        assertTrue(UniversalPowerPlan.build(devices).isEmpty())
    }

    @Test
    fun `matches brand folders with long vendor names`() {
        val devices = listOf(
            device("Samsung Electronics", "TV", "demo", listOf(parsedCommand("Power", "01"))),
            device("LG Electronics", "TVs", "demo", listOf(parsedCommand("Power", "02"))),
        )

        val plan = UniversalPowerPlan.build(devices)

        assertEquals(listOf("Samsung", "LG"), plan.map { it.brand })
    }

    @Test
    fun `power name normalization accepts variants and rejects power on`() {
        assertTrue(UniversalPowerPlan.isPowerCommand("Power"))
        assertTrue(UniversalPowerPlan.isPowerCommand("POWER_OFF"))
        assertTrue(UniversalPowerPlan.isPowerCommand("power off"))
        assertFalse(UniversalPowerPlan.isPowerCommand("Power_on"))
        assertFalse(UniversalPowerPlan.isPowerCommand("Toggle"))
    }

    private fun parsedCommand(name: String, command: String) = IrCommand(
        name = name,
        type = IrSignalType.PARSED,
        protocol = "NEC",
        frequency = 38000,
        address = "20 00 00 00",
        command = "$command 00 00 00",
    )

    private fun device(
        brand: String,
        category: String,
        model: String,
        commands: List<IrCommand>,
    ) = IrDevice(
        source = IrSource(IrSource.Kind.ASSET, "irdb/$category/$brand/$model.ir"),
        relativePath = "$category/$brand/$model.ir",
        category = category,
        brand = brand,
        model = model,
        commands = commands,
    )
}
