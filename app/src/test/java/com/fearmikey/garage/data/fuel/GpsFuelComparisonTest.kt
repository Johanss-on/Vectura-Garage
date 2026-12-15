package com.fearmikey.garage.data.fuel

import com.fearmikey.garage.data.local.entity.FuelRecord
import com.fearmikey.garage.data.local.entity.TripCategory
import com.fearmikey.garage.data.local.entity.TripRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GpsFuelComparisonTest {
    private fun fill(id: Long, miles: Double, gallons: Double, full: Boolean = true, missed: Boolean = false) =
        FuelRecord(id = id, vehicleId = 1, date = id * 1000, mileage = miles,
            gallons = gallons, totalCost = gallons * 3, pricePerGallon = 3.0,
            isFullTank = full, missedFuelUp = missed)

    private fun trip(start: Long, end: Long, miles: Double?, vehicle: Long = 1) =
        TripRecord(vehicleId = vehicle, startDate = start, endDate = end,
            startOdometer = 0.0, endOdometer = 0.0, calculatedDistance = 999.0,
            category = TripCategory.PERSONAL, reimbursementRate = 0.0,
            tollExpense = 0.0, parkingExpense = 0.0, notes = "", isReimbursed = false,
            gpsDistanceMeters = miles?.times(1609.344))

    private val segment = FuelEconomyCalculator.entriesFor(listOf(
        fill(1, 1000.0, 15.0),
        fill(2, 1150.0, 4.0, full = false),
        fill(3, 1300.0, 6.0),
    )).single()

    @Test
    fun `raw GPS meters and partial fuel volumes produce a distinct comparison`() {
        val result = checkNotNull(GpsFuelComparisonCalculator.compare(segment, listOf(
            trip(1000, 1900, 100.0), trip(2000, 3000, 170.0),
            trip(1100, 1800, null), trip(1100, 1800, 800.0, vehicle = 2),
            trip(0, 1000, 500.0), trip(3000, 4000, 500.0),
        )))
        assertEquals(270.0, result.gpsMiles, 0.0001)
        assertEquals(27.0, result.gpsMpg, 0.0001)
        assertEquals(-10.0, result.deviationPercent, 0.0001)
        assertEquals(30.0, segment.mpg, 0.0001)
    }

    @Test
    fun `distance greater than odometer produces positive deviation`() {
        val result = checkNotNull(GpsFuelComparisonCalculator.compare(segment, listOf(trip(1000, 3000, 330.0))))
        assertEquals(10.0, result.deviationPercent, 0.0001)
    }

    @Test
    fun `manual and legacy trips cannot supply GPS estimates`() {
        assertNull(GpsFuelComparisonCalculator.compare(segment, listOf(trip(1000, 3000, null))))
        assertNull(GpsFuelComparisonCalculator.compare(segment, emptyList()))
    }

    @Test
    fun `overlapping and boundary-crossing trips are ambiguous`() {
        assertNull(GpsFuelComparisonCalculator.compare(segment, listOf(trip(1000, 2000, 100.0), trip(1900, 3000, 120.0))))
        assertNull(GpsFuelComparisonCalculator.compare(segment, listOf(trip(900, 2000, 100.0))))
        assertNull(GpsFuelComparisonCalculator.compare(segment, listOf(trip(2000, 3100, 100.0))))
    }

    @Test
    fun `invalid GPS and fill-up dates cannot produce a result`() {
        assertNull(GpsFuelComparisonCalculator.compare(segment, listOf(trip(1000, 3000, Double.NaN))))
        assertNull(GpsFuelComparisonCalculator.compare(segment, listOf(trip(1000, 3000, 0.0))))
        assertNull(GpsFuelComparisonCalculator.compare(segment.copy(record = segment.record.copy(date = 1000)), listOf(trip(1000, 3000, 270.0))))
    }

    @Test
    fun `missed fill-up never supplies a GPS segment`() {
        assertEquals(0, FuelEconomyCalculator.entriesFor(listOf(
            fill(1, 1000.0, 10.0), fill(2, 1300.0, 10.0, missed = true)
        )).size)
    }
}
