package com.fearmikey.garage.data.fuel

import com.fearmikey.garage.data.importer.CsvReader
import com.fearmikey.garage.data.importer.ImportFormatDetector
import com.fearmikey.garage.data.importer.ImportOptions
import com.fearmikey.garage.data.importer.ImportPlanner
import com.fearmikey.garage.data.local.entity.FuelRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class FuelEconomyGapTest {

    private var nextId = 1L

    private fun fill(mileage: Double, gallons: Double, full: Boolean = true) = FuelRecord(
        id = nextId++, vehicleId = 1, date = mileage.toLong() * 1000, mileage = mileage,
        gallons = gallons, totalCost = gallons * 3.5, pricePerGallon = 3.5, isFullTank = full,
    )

    @Test
    fun `fuelly import next to much later fill-ups doesn't produce absurd mpg`() {
        val bytes = javaClass.classLoader!!.getResourceAsStream("import/fuelly_us.csv")!!.readBytes()
        val text = CsvReader.decode(bytes)
        val delimiter = CsvReader.detectDelimiter(text)
        val rows = CsvReader.parse(text, delimiter)
        val parsed = ImportFormatDetector.parse(ImportFormatDetector.detect(rows, delimiter), rows)
        val existing = listOf(fill(85_300.0, 10.0), fill(85_600.0, 10.0), fill(85_900.0, 10.0))
        val imported = ImportPlanner.plan(
            parsed, vehicleId = 1, options = ImportOptions(parsed.distanceUnit!!, parsed.volumeUnit!!),
            existingFuel = existing, existingMaintenance = emptyList(), zone = ZoneOffset.UTC,
        ).fuelRecords
        assertEquals(2, imported.size)

        val entries = FuelEconomyCalculator.entriesFor(existing + imported)
        // 44,909 -> 45,210 (2024) plus 85,300 -> 85,600 -> 85,900; the 40,090-mile jump is a gap.
        assertEquals(3, entries.size)
        assertTrue(entries.none { it.milesDriven > 1_000 })
        val best = FuelEconomyCalculator.bestMpg(entries)!!
        val average = FuelEconomyCalculator.averageMpg(entries)!!
        assertEquals(30.0, best, 1e-9)
        assertTrue("average $average", average in 18.0..30.0)
        assertFalse(LocalDate.of(2024, 3, 15).isAfter(parsed.fuel.first().date))
    }

    @Test
    fun `a long gap is excluded but the next segment still counts`() {
        val records = listOf(
            fill(1_000.0, 10.0), fill(1_300.0, 10.0), fill(1_600.0, 10.0),
            fill(41_600.0, 15.0), // 40,000 miles on 15 gallons: not one tank
            fill(41_900.0, 10.0),
        )
        val entries = FuelEconomyCalculator.entriesFor(records)
        assertEquals(listOf(300.0, 300.0, 300.0), entries.map { it.milesDriven })
    }

    @Test
    fun `two gaps can't hide each other`() {
        val records = listOf(
            fill(0.0, 10.0), fill(300.0, 10.0), fill(30_300.0, 10.0), fill(70_300.0, 10.0), fill(70_600.0, 10.0),
        )
        assertEquals(listOf(300.0, 300.0), FuelEconomyCalculator.entriesFor(records).map { it.milesDriven })
    }

    @Test
    fun `normal long tanks are kept`() {
        // A diesel doing 700-mile tanks and one 1,200-mile highway tank (under 3x the median).
        val records = listOf(fill(0.0, 10.0), fill(700.0, 18.0), fill(1_400.0, 18.0), fill(2_600.0, 25.0), fill(3_300.0, 18.0))
        assertEquals(4, FuelEconomyCalculator.entriesFor(records).size)
    }

    @Test
    fun `gap rule thresholds`() {
        assertFalse(FuelEconomyCalculator.isOdometerGap(900.0, listOf(100.0))) // under the floor
        assertTrue(FuelEconomyCalculator.isOdometerGap(1_200.0, listOf(300.0, 350.0)))
        assertFalse(FuelEconomyCalculator.isOdometerGap(1_200.0, listOf(450.0, 500.0)))
        assertFalse(FuelEconomyCalculator.isOdometerGap(2_000.0, emptyList()))
        assertTrue(FuelEconomyCalculator.isOdometerGap(3_000.0, emptyList()))
        // Plug-in hybrid whose tanks all run long: compared with its own long tanks.
        assertFalse(FuelEconomyCalculator.isOdometerGap(3_000.0, listOf(1_500.0, 2_800.0)))
    }

    @Test
    fun `partials inside a gap don't leak into the next segment`() {
        val records = listOf(
            fill(0.0, 10.0), fill(300.0, 10.0), fill(600.0, 10.0),
            fill(20_000.0, 5.0, full = false), fill(40_600.0, 10.0), fill(40_900.0, 10.0),
        )
        val entries = FuelEconomyCalculator.entriesFor(records)
        assertEquals(listOf(300.0, 300.0, 300.0), entries.map { it.milesDriven })
        assertEquals(10.0, entries.last().gallonsUsed, 1e-9)
    }
}
