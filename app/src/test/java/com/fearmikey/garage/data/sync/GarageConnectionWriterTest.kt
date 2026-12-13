package com.fearmikey.garage.data.sync

import android.content.Context
import android.content.ContextWrapper
import com.fearmikey.garage.data.local.CloudBackupPreferencesManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scan to connect writes exactly what manual entry writes, and only fills an empty WebDAV target. */
class GarageConnectionWriterTest {

    private class TestContext : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
    }

    private data class Saved(val url: String, val username: String, val password: String, val deviceName: String)

    /** Mirrors GarageSyncPreferences.saveConnection's return value (true = a different, previously set server). */
    private class FakeSyncPreferences(private var current: GarageSyncSettings) : GarageSyncPreferences(TestContext()) {
        val saved = mutableListOf<Saved>()
        override val settings: Flow<GarageSyncSettings> get() = MutableStateFlow(current)
        override suspend fun current(): GarageSyncSettings = current
        override suspend fun saveConnection(url: String, username: String, password: String, deviceName: String): Boolean {
            saved += Saved(url, username, password, deviceName)
            val changed = current.serverUrl.isNotBlank() && current.serverUrl.trimEnd('/') != url.trim().trimEnd('/')
            current = current.copy(serverUrl = url.trim(), username = username.trim(), deviceName = deviceName)
            return changed
        }
    }

    private class FakeCloud(url: String = "") : CloudBackupPreferencesManager(TestContext()) {
        val url = MutableStateFlow(url)
        var username: String? = null
        var password: String? = null
        var enabled: Boolean? = null
        override val webdavUrl: Flow<String> get() = url
        override suspend fun setWebdavUrl(url: String) { this.url.value = url }
        override suspend fun setWebdavUsername(username: String) { this.username = username }
        override suspend fun setWebdavPassword(password: String) { this.password = password }
        override suspend fun setCloudSyncEnabled(enabled: Boolean) { this.enabled = enabled }
    }

    private val payload = ConnectLink.Payload("http://192.168.50.10:18900", "anna", "pw-123")

    @Test
    fun scannedCodeWritesTheSameSettingsAsManualEntry() = runTest {
        val start = GarageSyncSettings(deviceName = "Pixel 9")
        val manual = FakeSyncPreferences(start)
        var manualResets = 0
        GarageConnectionWriter.save(manual, "http://192.168.50.10:18900", "anna", "pw-123", "Pixel 9") { manualResets++ }

        val scanned = FakeSyncPreferences(start)
        var scanResets = 0
        GarageConnectionWriter.applyScanned(payload, scanned, FakeCloud("https://nextcloud.example/remote.php/dav/files/anna/")) { scanResets++ }

        assertEquals(manual.saved, scanned.saved)
        assertEquals(manualResets, scanResets)
        assertEquals(0, scanResets) // first server: nothing to reset
    }

    @Test
    fun scanningAnotherServerResetsTheCursorLikeManualEntry() = runTest {
        val prefs = FakeSyncPreferences(GarageSyncSettings(serverUrl = "https://old.example", username = "anna", deviceName = "Pixel 9"))
        var resets = 0
        GarageConnectionWriter.applyScanned(payload, prefs, FakeCloud("x")) { resets++ }
        assertEquals(1, resets)
        assertEquals(Saved("http://192.168.50.10:18900", "anna", "pw-123", "Pixel 9"), prefs.saved.single())
    }

    @Test
    fun fillsWebDavOnlyWhenItIsEmpty() = runTest {
        val empty = FakeCloud("")
        assertTrue(GarageConnectionWriter.webDavIsEmpty(empty))
        assertTrue(GarageConnectionWriter.applyScanned(payload, FakeSyncPreferences(GarageSyncSettings()), empty) {})
        assertEquals("http://192.168.50.10:18900/dav/", empty.url.value)
        assertEquals("anna", empty.username)
        assertEquals("pw-123", empty.password)
        assertEquals(null, empty.enabled) // filled in, backups not switched on

        val nextcloud = FakeCloud("https://nextcloud.example/remote.php/dav/files/anna/")
        assertFalse(GarageConnectionWriter.webDavIsEmpty(nextcloud))
        assertFalse(GarageConnectionWriter.applyScanned(payload, FakeSyncPreferences(GarageSyncSettings()), nextcloud) {})
        assertEquals("https://nextcloud.example/remote.php/dav/files/anna/", nextcloud.url.value)
        assertEquals(null, nextcloud.username)
        assertEquals(null, nextcloud.password)
        assertEquals(null, nextcloud.enabled)
    }
}
