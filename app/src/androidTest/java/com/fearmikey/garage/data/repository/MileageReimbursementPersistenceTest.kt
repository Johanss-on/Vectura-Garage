package com.fearmikey.garage.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fearmikey.garage.data.local.PreferencesManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regression test for #104: the mileage reimbursement rate saved through the production
 * repository must reach DataStore. Uses the app's real DataStore, so run it on a test device;
 * the original rate is restored afterwards.
 */
@RunWith(AndroidJUnit4::class)
class MileageReimbursementPersistenceTest {

    @Test
    fun rateSavedThroughRepositoryIsPersisted() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = PreferencesManager(context)
        val repository: PreferencesRepository = PreferencesRepositoryImpl(manager)
        val originalRate = manager.mileageReimbursementRate.first()
        try {
            manager.setMileageReimbursementRate(0.725)
            for (rate in listOf(2.5, 3.0, 0.0)) {
                repository.setMileageReimbursementRate(rate)
                assertEquals(rate, manager.mileageReimbursementRate.first(), 0.0)
                val reopened: PreferencesRepository = PreferencesRepositoryImpl(PreferencesManager(context))
                assertEquals(rate, reopened.mileageReimbursementRate.first(), 0.0)
            }
        } finally {
            manager.setMileageReimbursementRate(originalRate)
        }
    }
}
