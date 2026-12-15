package com.fearmikey.garage.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.fearmikey.garage.data.local.PreferencesManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DefaultHiddenTabsPersistenceTest {

    // Run on a disposable test device with sync disabled: this uses the real app DataStore.
    @Test
    fun defaultHiddenTabsAreSavedThroughRepository() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = PreferencesManager(context)
        val repository: PreferencesRepository = PreferencesRepositoryImpl(manager)

        withTimeout(10_000) {
            val original = manager.defaultHiddenTabs.first()
            try {
                // Seed directly so the regression cannot pass by accident.
                manager.setDefaultHiddenTabs("")
                assertEquals("", repository.defaultHiddenTabs.first())

                for (raw in listOf("MODS,TRIPS", "RECALLS", "")) {
                    repository.setDefaultHiddenTabs(raw)

                    assertEquals(raw, manager.defaultHiddenTabs.first())
                    val reopened: PreferencesRepository =
                        PreferencesRepositoryImpl(PreferencesManager(context))
                    assertEquals(raw, reopened.defaultHiddenTabs.first())
                }
            } finally {
                manager.setDefaultHiddenTabs(original)
            }
        }
    }
}
