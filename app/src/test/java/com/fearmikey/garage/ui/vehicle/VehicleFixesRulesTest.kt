package com.fearmikey.garage.ui.vehicle

import com.fearmikey.garage.R
import com.fearmikey.garage.data.local.entity.CustomSpec
import com.fearmikey.garage.data.local.entity.MaintenanceCategory
import com.fearmikey.garage.data.local.entity.MaintenanceRecord
import com.fearmikey.garage.data.local.entity.Vehicle
import com.fearmikey.garage.data.local.entity.VehicleSpecs
import com.fearmikey.garage.data.remote.lubelogger.ODOMETER_CHECK_IN_TASK
import com.fearmikey.garage.ui.components.OdometerReadings
import com.fearmikey.garage.ui.maintenance.isOdometerOnlyEntry
import com.fearmikey.garage.ui.navigation.Destinations
import com.fearmikey.garage.ui.navigation.startDestinationFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Pure rules behind the vehicle/onboarding fixes (VIN changes, checks, odometer, EV wording). */
class VehicleFixesRulesTest {

    // --- decode overwrite rules ---

    @Test
    fun `a decode of another VIN replaces stale values, a first decode doesn't`() {
        assertTrue(VehicleFormRules.replacesStaleValues(baselineVin = "1HGCM82633A004352", decodedVin = "1FTFW1ET5DFC10312"))
        assertFalse(VehicleFormRules.replacesStaleValues(baselineVin = "1HGCM82633A004352", decodedVin = "1HGCM82633A004352"))
        // New vehicle (or no VIN before): a typed trim survives a decode without one.
        assertFalse(VehicleFormRules.replacesStaleValues(baselineVin = "", decodedVin = "1FTFW1ET5DFC10312"))
    }

    @Test
    fun `blank decoded text clears only stale values`() {
        assertEquals("XLT", VehicleFormRules.decodedText("XLT", "EX-V6", replaceStale = false))
        assertEquals("", VehicleFormRules.decodedText("", "EX-V6", replaceStale = true))
        assertEquals("", VehicleFormRules.decodedText(null, "EX-V6", replaceStale = true))
        assertEquals("EX-V6", VehicleFormRules.decodedText(" ", "EX-V6", replaceStale = false))
    }

    // --- specs to save ---

    private val existing = VehicleSpecs(
        vehicleId = 7,
        displacementL = "2.998832712",
        customSpecs = listOf(CustomSpec("Chain", "520")),
        uuid = "u-7",
    )
    private val decodedF150 = VehicleSpecs(vehicleId = 0, displacementL = "3.5", fuelType = "Gasoline")

    @Test
    fun `new VIN with a matching decode replaces specs but keeps custom rows and uuid`() {
        val saved = VehicleFormRules.specsToSave(7, existing, decodedF150, "F150VIN", "ACCORDVIN", "F150VIN", "Gasoline")
        assertEquals("3.5", saved.displacementL)
        assertEquals(7L, saved.vehicleId)
        assertEquals(existing.customSpecs, saved.customSpecs)
        assertEquals("u-7", saved.uuid)
    }

    @Test
    fun `changed VIN with a decode for another VIN drops the stale specs`() {
        // Decoded the F-150, then edited the VIN again without decoding.
        val saved = VehicleFormRules.specsToSave(7, existing, decodedF150, "F150VIN", "ACCORDVIN", "OTHERVIN", null)
        assertNull(saved.displacementL)
        assertNull(saved.fuelType)
        assertEquals(existing.customSpecs, saved.customSpecs)
    }

    @Test
    fun `unchanged VIN keeps the stored specs even after a re-decode`() {
        val saved = VehicleFormRules.specsToSave(7, existing, decodedF150, "ACCORDVIN", "ACCORDVIN", "ACCORDVIN", "Gasoline")
        assertEquals("2.998832712", saved.displacementL)
        assertEquals("Gasoline", saved.fuelType)
    }

    @Test
    fun `new vehicle uses the decode only for the VIN being saved`() {
        assertEquals("3.5", VehicleFormRules.specsToSave(9, null, decodedF150, "F150VIN", "", "F150VIN", " ").displacementL)
        assertNull(VehicleFormRules.specsToSave(9, null, decodedF150, "F150VIN", "", "F150VI", "").displacementL)
        assertNull(VehicleFormRules.specsToSave(9, null, decodedF150, "F150VIN", "", "F150VIN", " ").fuelType)
    }

    // --- checks before saving ---

    private val vehicles = listOf(
        Vehicle(id = 1, vin = "1HGCM82633A004352", year = 2003, make = "Honda", model = "Accord"),
        Vehicle(id = 2, vin = "", make = "Old", model = "Bike"),
    )

    @Test
    fun `short VIN is flagged but a blank one isn't`() {
        assertTrue(VehicleFormRules.isNonStandardVin("ABC123"))
        assertFalse(VehicleFormRules.isNonStandardVin(""))
        assertFalse(VehicleFormRules.isNonStandardVin("1FTFW1ET5DFC10312"))
        assertEquals(6, VehicleFormRules.saveCheckFor("ABC123", "", vehicles, selfId = -1)?.nonStandardVinLength)
    }

    @Test
    fun `duplicate VIN names the other vehicle, never the vehicle itself`() {
        val check = VehicleFormRules.saveCheckFor("1HGCM82633A004352", "", vehicles, selfId = -1)
        assertEquals("2003 Honda Accord", check?.duplicateVehicleName)
        assertNull(check?.nonStandardVinLength)
        assertNull(VehicleFormRules.duplicateVinVehicle("1HGCM82633A004352", vehicles, selfId = 1))
        // Blank VINs never count as duplicates.
        assertNull(VehicleFormRules.duplicateVinVehicle("", vehicles, selfId = -1))
    }

    @Test
    fun `an unchanged VIN is not questioned again`() {
        assertNull(VehicleFormRules.saveCheckFor("ABC123", "ABC123", vehicles, selfId = 3))
        assertNull(VehicleFormRules.saveCheckFor("", "1HGCM82633A004352", vehicles, selfId = 1))
    }

    // --- odometer ---

    @Test
    fun `known mileage falls back to the initial mileage`() {
        assertEquals(85_000.0, OdometerReadings.knownMileage(null, 85_000.0)!!, 0.0)
        assertEquals(85_950.0, OdometerReadings.knownMileage(85_950.0, 85_000.0)!!, 0.0)
        assertNull(OdometerReadings.knownMileage(null, null))
        assertNull(OdometerReadings.knownMileage(0.0, 0.0))
    }

    @Test
    fun `a reading below the latest one is flagged, within rounding it isn't`() {
        assertTrue(OdometerReadings.isBelowLatest(80_000.0, 85_950.0))
        assertFalse(OdometerReadings.isBelowLatest(86_000.0, 85_950.0))
        assertFalse(OdometerReadings.isBelowLatest(85_949.7, 85_950.0)) // km input rounding
        assertFalse(OdometerReadings.isBelowLatest(10.0, null))
    }

    @Test
    fun `only zero-cost odometer entries hide their cost`() {
        val update = MaintenanceRecord(vehicleId = 1, date = 0, mileage = 50_800.0, description = "Odometer Update", cost = 0.0, category = MaintenanceCategory.OTHER)
        val checkIn = MaintenanceRecord(vehicleId = 1, date = 0, mileage = 50_900.0, description = "Odometer check-in", cost = 0.0, category = MaintenanceCategory.INSPECTION, taskName = ODOMETER_CHECK_IN_TASK)
        assertTrue(update.isOdometerOnlyEntry)
        assertTrue(checkIn.isOdometerOnlyEntry)
        assertFalse(update.copy(cost = 12.5).isOdometerOnlyEntry)
        assertFalse(update.copy(description = "Oil change").isOdometerOnlyEntry)
    }

    // --- EV wording ---

    @Test
    fun `pure EVs get a Charging tab`() {
        assertEquals(R.string.tab_charging, EvWording.tabTitleRes(VehicleTab.FUEL, isPureEv = true))
        assertEquals(R.string.tab_fuel, EvWording.tabTitleRes(VehicleTab.FUEL, isPureEv = false))
        assertEquals(R.string.tab_specs, EvWording.tabTitleRes(VehicleTab.SPECS, isPureEv = true))
    }

    @Test
    fun `expenses say charging without fill-ups`() {
        assertTrue(EvWording.usesChargingWording(isPureEv = true, fuelFillUps = 0, chargingSessions = 1))
        assertTrue(EvWording.usesChargingWording(isPureEv = true, fuelFillUps = 0, chargingSessions = 0))
        assertTrue(EvWording.usesChargingWording(isPureEv = false, fuelFillUps = 0, chargingSessions = 3))
        // Plug-in hybrid with both kinds keeps "Fuel".
        assertFalse(EvWording.usesChargingWording(isPureEv = false, fuelFillUps = 2, chargingSessions = 3))
        assertFalse(EvWording.usesChargingWording(isPureEv = false, fuelFillUps = 0, chargingSessions = 0))
        assertEquals(R.string.cost_charging_spent, EvWording.energySpentTitleRes(charging = true))
        assertEquals(R.plurals.cost_charging_sessions, EvWording.energyCountRes(charging = true))
        assertEquals(R.plurals.cost_fillups, EvWording.energyCountRes(charging = false))
    }

    @Test
    fun `electric fuel type counts as a pure EV`() {
        val tesla = Vehicle(id = 1, vin = "5YJ3E1EA7KF317000", make = "TESLA", model = "Model 3")
        assertTrue(tesla.isPureEv(VehicleSpecs(vehicleId = 1, fuelType = "Electric")))
    }

    // --- displacement ---

    @Test
    fun `decoded displacement is rounded to one decimal, locale-aware`() {
        assertEquals("3.0 L", SpecUnits.formatDisplacement("2.998832712", isMotorcycle = false, locale = Locale.US))
        assertEquals("3,0 L", SpecUnits.formatDisplacement("2.998832712", isMotorcycle = false, locale = Locale.GERMANY))
        assertEquals("5.7 L", SpecUnits.formatDisplacement("5.7", isMotorcycle = false, locale = Locale.US))
        assertEquals("2.0 L", SpecUnits.formatDisplacement("2", isMotorcycle = false, locale = Locale.US))
        assertEquals("998 cc", SpecUnits.formatDisplacement("0.998", isMotorcycle = true, locale = Locale.US))
    }

    // --- onboarding ---

    @Test
    fun `start destination follows onboarding state`() {
        assertEquals(Destinations.STARTUP, startDestinationFor(onboardingCompleted = false))
        assertEquals(Destinations.DASHBOARD, startDestinationFor(onboardingCompleted = true))
    }
}
