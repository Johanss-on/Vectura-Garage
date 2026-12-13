package com.fearmikey.garage.ui.whatsnew

import com.fearmikey.garage.data.repository.PreferencesRepository
import com.fearmikey.garage.ui.util.AppCurrency
import com.fearmikey.garage.ui.util.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class WhatsNewPolicyTest {

    private fun decide(current: Int, lastSeen: Int?, existing: Boolean = true, hasEntry: Boolean = true) =
        WhatsNewPolicy.decide(current, lastSeen, existing, hasEntry)

    @Test
    fun freshInstall_recordsWithoutShowing() {
        assertEquals(WhatsNewDecision.RECORD_ONLY, decide(current = 39, lastSeen = null, existing = false, hasEntry = true))
        assertEquals(WhatsNewDecision.RECORD_ONLY, decide(current = 39, lastSeen = null, existing = false, hasEntry = false))
    }

    @Test
    fun updateWithEntry_shows() {
        assertEquals(WhatsNewDecision.SHOW, decide(current = 39, lastSeen = 38, hasEntry = true))
        // Skipping versions still shows the current one.
        assertEquals(WhatsNewDecision.SHOW, decide(current = 45, lastSeen = 38, hasEntry = true))
    }

    @Test
    fun updateWithoutEntry_recordsSilently() {
        assertEquals(WhatsNewDecision.RECORD_ONLY, decide(current = 40, lastSeen = 39, hasEntry = false))
    }

    @Test
    fun updateFromVersionBeforeTheFeature_countsAsUpdate() {
        // Nothing stored yet, but onboarding was completed by the older version.
        assertEquals(WhatsNewDecision.SHOW, decide(current = 39, lastSeen = null, existing = true, hasEntry = true))
        assertEquals(WhatsNewDecision.RECORD_ONLY, decide(current = 39, lastSeen = null, existing = true, hasEntry = false))
    }

    @Test
    fun sameVersion_doesNothing() {
        assertEquals(WhatsNewDecision.NOTHING, decide(current = 39, lastSeen = 39, hasEntry = true))
        assertEquals(WhatsNewDecision.NOTHING, decide(current = 39, lastSeen = 39, existing = false, hasEntry = false))
    }

    @Test
    fun downgrade_recordsWithoutShowing() {
        assertEquals(WhatsNewDecision.RECORD_ONLY, decide(current = 39, lastSeen = 40, hasEntry = true))
        assertEquals(WhatsNewDecision.RECORD_ONLY, decide(current = 39, lastSeen = 40, hasEntry = false))
    }

    private val entry = WhatsNewEntry("9.9.0", emptyList())
    private val update = WhatsNewUpdate(listOf(entry))

    @Test
    fun resolve_freshInstall_storesVersionAndShowsNothing() = runTest {
        val prefs = FakePrefs(lastSeen = null, onboardingCompleted = false)
        assertNull(WhatsNewPolicy.resolve(prefs, 50, "9.9.0") { _, _ -> update })
        assertEquals(50, prefs.lastSeenFlow.value)
        assertEquals("9.9.0", prefs.lastSeenNameFlow.value)
    }

    @Test
    fun resolve_updateWithEntry_returnsItAndWaitsForDismissToStore() = runTest {
        val prefs = FakePrefs(lastSeen = 49, lastSeenName = "9.8.0", onboardingCompleted = true)
        var askedWith: Pair<String?, String>? = null
        assertSame(update, WhatsNewPolicy.resolve(prefs, 50, "9.9.0") { last, current -> askedWith = last to current; update })
        assertEquals("9.8.0" to "9.9.0", askedWith)
        assertEquals(49, prefs.lastSeenFlow.value)
        assertEquals("9.8.0", prefs.lastSeenNameFlow.value)
    }

    @Test
    fun resolve_updateWithoutEntry_storesVersion() = runTest {
        val prefs = FakePrefs(lastSeen = 49, onboardingCompleted = true)
        assertNull(WhatsNewPolicy.resolve(prefs, 50, "9.9.1") { _, _ -> null })
        assertEquals(50, prefs.lastSeenFlow.value)
        assertEquals("9.9.1", prefs.lastSeenNameFlow.value)
    }

    @Test
    fun resolve_sameVersion_leavesStoreAlone() = runTest {
        val prefs = FakePrefs(lastSeen = 50, onboardingCompleted = true)
        assertNull(WhatsNewPolicy.resolve(prefs, 50, "9.9.0") { _, _ -> update })
        assertEquals(1, prefs.reads)
        assertEquals(0, prefs.writes)
    }

    @Test
    fun resolve_downgrade_storesCurrentVersion() = runTest {
        val prefs = FakePrefs(lastSeen = 51, lastSeenName = "9.10.0", onboardingCompleted = true)
        assertNull(WhatsNewPolicy.resolve(prefs, 50, "9.9.0") { _, _ -> update })
        assertEquals(50, prefs.lastSeenFlow.value)
        assertEquals("9.9.0", prefs.lastSeenNameFlow.value)
    }

    @Test
    fun record_storesCodeAndName() = runTest {
        val prefs = FakePrefs(lastSeen = 40, lastSeenName = "1.6.0", onboardingCompleted = true)
        WhatsNewPolicy.record(prefs, 42, "1.8.0")
        assertEquals(42, prefs.lastSeenFlow.value)
        assertEquals("1.8.0", prefs.lastSeenNameFlow.value)
    }

    // --- Skipped versions ---------------------------------------------------------------------

    private fun fake(version: String) = WhatsNewEntry(version, emptyList())
    private val history = listOf(fake("1.10.0"), fake("1.9.0"), fake("1.8.0"), fake("1.7.0"), fake("1.6.0"), fake("1.5.0"))

    private fun since(lastSeen: String?, current: String) =
        WhatsNew.entriesSince(lastSeen, current, history).map { it.versionName }

    @Test
    fun entriesSince_listsEverySkippedVersionNewestFirst() {
        assertEquals(listOf("1.8.0", "1.7.0", "1.6.0"), since("1.5.2", "1.8.0"))
        assertEquals(listOf("1.7.0"), since("1.6.0", "1.7.0"))
        // Numeric order: 1.10.0 is newer than 1.9.0.
        assertEquals(listOf("1.10.0", "1.9.0"), since("1.8.0", "1.10.0"))
    }

    @Test
    fun entriesSince_currentWithoutEntry_stillShowsSkippedOnes() {
        // 1.7.1 is silent, but the user skipped 1.7.0.
        assertEquals(listOf("1.7.0"), since("1.6.0", "1.7.1"))
        assertEquals(emptyList<String>(), since("1.7.0", "1.7.1"))
    }

    @Test
    fun entriesSince_unknownLastSeen_onlyTheCurrentVersion() {
        // Updates from versions that stored no versionName (before multi-version What's new).
        assertEquals(listOf("1.8.0"), since(null, "1.8.0"))
        assertEquals(listOf("1.8.0"), since("garbage", "1.8.0-debug"))
        assertEquals(emptyList<String>(), since(null, "1.8.1"))
    }

    @Test
    fun entriesSince_neverIncludesNewerThanCurrent_orDowngrades() {
        assertEquals(emptyList<String>(), since("1.9.0", "1.8.0"))
        assertEquals(emptyList<String>(), since("1.8.0", "1.8.0"))
        assertEquals(emptyList<String>(), since("1.5.0", "not a version"))
    }

    @Test
    fun updateSince_capsAtTwoVersions_andNamesTheRest() {
        val update = WhatsNew.updateSince("1.5.0", "1.9.0", entries = history)!!
        assertEquals(listOf("1.9.0", "1.8.0"), update.shown.map { it.versionName })
        assertEquals(listOf("1.7.0", "1.6.0"), update.earlier)
        assertEquals(WhatsNew.RELEASES_URL, update.seeAllUrl)
    }

    @Test
    fun updateSince_singleVersion_linksItsRelease() {
        val update = WhatsNew.updateSince("1.8.0", "1.9.0", entries = history)!!
        assertEquals(listOf("1.9.0"), update.shown.map { it.versionName })
        assertEquals(emptyList<String>(), update.earlier)
        assertEquals("https://github.com/fearmikey/Vectura-Garage/releases/tag/v1.9.0", update.seeAllUrl)
        assertNull(WhatsNew.updateSince("1.9.0", "1.9.1", entries = history))
    }

    @Test
    fun updateSince_twoVersions_linksTheReleasesList() {
        val update = WhatsNew.updateSince("1.7.0", "1.9.0", entries = history)!!
        assertEquals(listOf("1.9.0", "1.8.0"), update.shown.map { it.versionName })
        assertEquals(WhatsNew.RELEASES_URL, update.seeAllUrl)
    }

    @Test
    fun entryFor_ignoresBuildSuffixes() {
        val first = WhatsNew.entries.first()
        assertSame(first, WhatsNew.entryFor(first.versionName))
        assertSame(first, WhatsNew.entryFor("${first.versionName}-debug"))
        assertNull(WhatsNew.entryFor("0.0.1"))
    }

    @Test
    fun latestUpTo_picksNewestEntryAtOrBelowTheVersion() {
        val v160 = WhatsNew.entryFor("1.6.0")
        assertSame(v160, WhatsNew.latestUpTo("1.6.0"))
        // Numeric, not text order: 1.10.0 is newer than 1.6.0.
        assertNotNull(WhatsNew.latestUpTo("1.10.0"))
        assertNull(WhatsNew.latestUpTo("1.5.9"))
        assertNull(WhatsNew.latestUpTo("not a version"))
    }

    private class FakePrefs(
        lastSeen: Int?,
        onboardingCompleted: Boolean,
        lastSeenName: String? = null,
    ) : PreferencesRepository {
        val lastSeenFlow = MutableStateFlow(lastSeen)
        val lastSeenNameFlow = MutableStateFlow(lastSeenName)
        var reads = 0
        var writes = 0

        override val lastSeenVersionCode: Flow<Int?>
            get() = lastSeenFlow.also { reads++ }

        override val lastSeenVersionName: Flow<String?>
            get() = lastSeenNameFlow.also { reads++ }

        override suspend fun setLastSeenVersionCode(versionCode: Int) {
            writes++
            lastSeenFlow.value = versionCode
        }

        override suspend fun setLastSeenVersionName(versionName: String) {
            writes++
            lastSeenNameFlow.value = versionName
        }

        override val unitsType: Flow<String> = MutableStateFlow("metric")
        override val unitSystem: Flow<UnitSystem> = MutableStateFlow(UnitSystem.METRIC)
        override val currencyCode: Flow<String> = MutableStateFlow("USD")
        override val appCurrency: Flow<AppCurrency> = MutableStateFlow(AppCurrency.USD)
        override val themeType: Flow<String> = MutableStateFlow("system")
        override val onboardingCompleted: Flow<Boolean> = MutableStateFlow(onboardingCompleted)
        override val defaultVehicleId: Flow<Long?> = MutableStateFlow(null)
        override val maintenanceMileageWindow: Flow<Int> = MutableStateFlow(500)
        override val appOpenCount: Flow<Int> = MutableStateFlow(0)
        override val buyMeACoffeeDontAskAgain: Flow<Boolean> = MutableStateFlow(false)
        override val buyMeACoffeeNextPromptOpenCount: Flow<Int> = MutableStateFlow(2)

        override suspend fun setUnitsType(units: String) {}
        override suspend fun setCurrencyCode(currencyCode: String) {}
        override suspend fun setThemeType(theme: String) {}
        override suspend fun setOnboardingCompleted(completed: Boolean) {}
        override suspend fun setDefaultVehicleId(vehicleId: Long?) {}
        override suspend fun setMaintenanceMileageWindow(miles: Int) {}
        override suspend fun incrementAppOpenCount(): Int = 1
        override suspend fun setBuyMeACoffeeDontAskAgain(dontAskAgain: Boolean) {}
        override suspend fun setBuyMeACoffeeNextPromptOpenCount(openCount: Int) {}
    }
}
