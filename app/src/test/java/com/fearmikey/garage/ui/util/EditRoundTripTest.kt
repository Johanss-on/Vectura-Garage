package com.fearmikey.garage.ui.util

import com.fearmikey.garage.data.local.entity.FuelRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Saving an edit form without touching a field must keep the stored canonical value. */
class EditRoundTripTest {

    private fun <T> withLocale(locale: Locale, block: () -> T): T {
        val previous = Locale.getDefault()
        Locale.setDefault(locale)
        return try { block() } finally { Locale.setDefault(previous) }
    }

    @Test
    fun `unchanged metric odometer keeps the stored miles`() {
        val stored = 85_600.0
        val shown = UnitConverter.displayDistanceValue(stored, UnitSystem.METRIC) // 137,760 km
        // Without the stored value the conversion drifts (the reported bug).
        assertNotEquals(stored, UnitConverter.canonicalMilesFromInput(shown, UnitSystem.METRIC), 1e-6)
        assertEquals(stored, UnitConverter.canonicalMilesFromInput(shown, UnitSystem.METRIC, stored), 0.0)
        val maintenance = 85_950.0
        val shownMaintenance = UnitConverter.displayDistanceValue(maintenance, UnitSystem.METRIC)
        assertEquals(maintenance, UnitConverter.canonicalMilesFromInput(shownMaintenance, UnitSystem.METRIC, maintenance), 0.0)
    }

    @Test
    fun `an edited odometer is converted from the typed value`() {
        val stored = 85_600.0
        val edited = UnitConverter.displayDistanceValue(stored, UnitSystem.METRIC) + 10
        val result = UnitConverter.canonicalMilesFromInput(edited, UnitSystem.METRIC, stored)
        assertEquals(edited.toDouble(), UnitConverter.milesToKm(result), 1e-9)
    }

    @Test
    fun `unchanged volume keeps the stored gallons in every unit system and language`() {
        for (locale in listOf(Locale.US, Locale.GERMANY, Locale.FRANCE)) {
            withLocale(locale) {
                for (system in UnitSystem.entries) {
                    val stored = 10.0
                    val text = UnitConverter.volumeInputText(stored, system)
                    val typed = text.parseToDoubleOrNull()!!
                    assertEquals("$system $locale", stored, UnitConverter.canonicalGallonsFromInput(typed, system, stored), 0.0)
                }
            }
        }
    }

    @Test
    fun `an edited volume is converted from the typed value`() {
        val result = UnitConverter.canonicalGallonsFromInput(40.0, UnitSystem.METRIC, 10.0)
        assertEquals(40.0, UnitConverter.gallonsToLiters(result), 1e-9)
    }

    @Test
    fun `whole-mile ranges keep the stored value when unchanged`() {
        val stored = 251
        val shown = UnitConverter.displayDistanceValue(stored, UnitSystem.METRIC)
        assertEquals(stored, UnitConverter.canonicalWholeMilesFromInput(shown, UnitSystem.METRIC, stored))
        assertEquals(311, UnitConverter.canonicalWholeMilesFromInput(500, UnitSystem.METRIC, stored))
    }

    @Test
    fun `km typed into a form round-trips to the same km`() {
        for (km in listOf(1, 137_760, 250_001)) {
            val miles = UnitConverter.canonicalMilesFromInput(km, UnitSystem.METRIC)
            assertEquals(km, UnitConverter.displayDistanceValue(miles, UnitSystem.METRIC))
            assertEquals(miles, UnitConverter.canonicalMilesFromInput(km, UnitSystem.METRIC, miles), 0.0)
        }
    }

    private val record = FuelRecord(
        id = 7, vehicleId = 1, date = 1_700_000_000_000, mileage = 85_600.0, gallons = 10.0,
        totalCost = 36.0, pricePerGallon = 3.6, uuid = "abc", updatedAt = 1_700_000_000_123,
    )

    private val normalize: (FuelRecord) -> FuelRecord = { it.copy(uuid = "", updatedAt = 0L) }

    @Test
    fun `a form result equal to the record apart from sync stamps is unchanged`() {
        val fromForm = record.copy(uuid = "", updatedAt = 0L)
        assertTrue(isUnchangedEdit(record, fromForm, normalize))
    }

    @Test
    fun `any real edit or a new record is a change`() {
        assertFalse(isUnchangedEdit(record, record.copy(mileage = 85_600.1), normalize))
        assertFalse(isUnchangedEdit(record, record.copy(isFullTank = false), normalize))
        assertFalse(isUnchangedEdit(null, record, normalize))
    }

    @Test
    fun `saveIfChanged skips the save for an untouched record`() {
        var saved: FuelRecord? = null
        var dismissed = false
        saveIfChanged(record, record.copy(uuid = "", updatedAt = 0L), normalize, { saved = it }, { dismissed = true })
        assertTrue(dismissed)
        assertEquals(null, saved)
        saveIfChanged(record, record.copy(totalCost = 40.0), normalize, { saved = it }, { dismissed = false })
        assertEquals(40.0, saved!!.totalCost, 0.0)
    }

    @Test
    fun `mileage rate converts between miles and km and back`() {
        assertEquals(0.4505, UnitConverter.convertRatePerDistance(0.725, UnitSystem.IMPERIAL, UnitSystem.METRIC), 0.0)
        assertEquals(0.725, UnitConverter.convertRatePerDistance(0.4505, UnitSystem.METRIC, UnitSystem.IMPERIAL), 0.0)
        assertEquals(0.4505, UnitConverter.convertRatePerDistance(0.725, UnitSystem.UK_MIXED, UnitSystem.METRIC), 0.0)
        // Same distance unit: untouched.
        assertEquals(0.725, UnitConverter.convertRatePerDistance(0.725, UnitSystem.IMPERIAL, UnitSystem.UK_MIXED), 0.0)
        assertEquals(0.3, UnitConverter.convertRatePerDistance(0.3, UnitSystem.METRIC, UnitSystem.METRIC), 0.0)
    }
}
