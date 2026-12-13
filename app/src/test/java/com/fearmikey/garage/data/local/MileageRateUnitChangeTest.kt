package com.fearmikey.garage.data.local

import com.fearmikey.garage.data.local.PreferencesManager.Companion.mileageRateAfterUnitChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MileageRateUnitChangeTest {

    @Test
    fun `switching miles to km converts the stored rate`() {
        assertEquals(0.4505, mileageRateAfterUnitChange("imperial", "metric", 0.725)!!, 0.0)
        assertEquals(0.4505, mileageRateAfterUnitChange("uk_mixed", "metric", 0.725)!!, 0.0)
    }

    @Test
    fun `switching back restores the typed rate`() {
        val km = mileageRateAfterUnitChange("imperial", "metric", 0.725)!!
        assertEquals(0.725, mileageRateAfterUnitChange("metric", "imperial", km)!!, 0.0)
    }

    @Test
    fun `no stored units or rate means the imperial default`() {
        // Fresh install picking metric during onboarding: the default per-mile rate becomes per km.
        assertEquals(0.4505, mileageRateAfterUnitChange(null, "metric", null)!!, 0.0)
    }

    @Test
    fun `same distance unit keeps the rate`() {
        assertNull(mileageRateAfterUnitChange("imperial", "uk_mixed", 0.725))
        assertNull(mileageRateAfterUnitChange("metric", "metric", 0.30))
        assertNull(mileageRateAfterUnitChange(null, "imperial", 0.725))
    }
}
