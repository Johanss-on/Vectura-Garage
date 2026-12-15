package com.fearmikey.garage.data.remote.lubelogger

import com.fearmikey.garage.data.local.entity.FuelRecord
import com.google.gson.Gson
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Fuel fill-up notes (issue #103): plain text synced both ways with LubeLogger gas records. */
class LubeLoggerFuelNotesTest {

    private val day: Long = Calendar.getInstance().apply { set(2025, Calendar.MARCH, 1, 0, 0, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private val text = "Costco, I-35 exit 12\nTire pressure checked"

    private fun record(notes: String = "", lubeLoggerId: Int? = 7, hash: String? = null) = FuelRecord(
        vehicleId = 1, date = day, mileage = 50000.0, gallons = 12.0, totalCost = 42.0, pricePerGallon = 3.5,
        notes = notes, lubeLoggerId = lubeLoggerId, lubeLoggerSyncHash = hash,
    )

    private fun gasDto(notes: String?) = LubeLoggerGasRecordDto(
        id = 7, date = "2025-03-01", odometer = "50000", fuelConsumed = "12.000", cost = "42.00",
        isFillToFull = "True", missedFuelUp = "False", notes = notes,
    )

    @Test
    fun `push sends Garage notes, and a cleared note clears the server copy`() {
        assertEquals(text, record(text).toLubeLoggerDto(42, remote = gasDto("old server text")).notes)
        assertEquals(text, record(text).toLubeLoggerDto(42, remote = null).notes)
        assertEquals("", record("").toLubeLoggerDto(42, remote = gasDto("old server text")).notes)
    }

    @Test
    fun `pull imports server notes and normalizes windows line endings`() {
        assertEquals(text, gasDto(text).toFuelRecord(5L)!!.notes)
        assertEquals(text, gasDto(text.replace("\n", "\r\n")).toFuelRecord(5L)!!.notes)
        assertEquals("", gasDto(null).toFuelRecord(5L)!!.notes)
    }

    @Test
    fun `notes round-trip unchanged through the mapper and JSON`() {
        val gson = Gson()
        val pushed = gson.fromJson(gson.toJson(record(text).toLubeLoggerDto(42)), LubeLoggerGasRecordDto::class.java)
        val pulled = pushed.copy(id = 7).toFuelRecord(1L, existing = record())!!
        assertEquals(text, pulled.notes)
        assertEquals(record(text).syncFingerprint(), pulled.syncFingerprint())
    }

    @Test
    fun `fingerprint without notes is unchanged so stored hashes stay valid`() {
        val legacy = "2025-03-01|50000|12.00|42.00|true"
        assertEquals(legacy, record().syncFingerprint())
        assertTrue(record("Note").syncFingerprint().startsWith("$legacy|"))
        assertTrue(record("a").syncFingerprint() != record("b").syncFingerprint())
        // Notes come after the missed flag, so a missed fill-up's old hash stays valid as well.
        assertEquals("$legacy|missed", record().copy(missedFuelUp = true).syncFingerprint())
    }

    @Test
    fun `a fill-up linked for the first time keeps its notes when the server has none`() {
        val unlinked = record(text, lubeLoggerId = null)
        assertEquals(text, gasDto("").toFuelRecord(1L, existing = unlinked)!!.notes)
        // Server notes win when both have some, and a linked fill-up follows the server.
        assertEquals("server", gasDto("server").toFuelRecord(1L, existing = unlinked)!!.notes)
        assertEquals("", gasDto("").toFuelRecord(1L, existing = record(text))!!.notes)
    }

    @Test
    fun `withServerNotesIfBlank fills only blank notes`() {
        assertEquals("server", record("").withServerNotesIfBlank("server").notes)
        assertEquals("mine", record("mine").withServerNotesIfBlank("server").notes)
        assertEquals("", record("").withServerNotesIfBlank(null).notes)
    }

    /**
     * Upgrading: a fill-up linked before notes synced, edited in Garage while its LubeLogger copy
     * has notes, is a conflict ("both changed"). Garage wins, but the server notes must survive.
     */
    @Test
    fun `conflict push keeps server notes Garage did not have yet`() = runTest {
        val serverNotes = "Road trip to Austin"
        val oldHash = record().syncFingerprint()
        val editedInGarage = record(hash = oldHash).copy(totalCost = 45.0)
        val server = gasDto(serverNotes)
        var pushed: LubeLoggerGasRecordDto? = null
        var savedLocal: FuelRecord? = null

        syncLubeLoggerRecords(
            localRecords = listOf(editedInGarage),
            remoteRecords = listOf(server),
            pendingDeletes = emptyList(),
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { it.id ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint() },
            getRemoteFingerprint = { it.toFuelRecord(1L)?.syncFingerprint().orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerDto(42, remote = remote) },
            toLocal = { dto, existing -> dto.toFuelRecord(1L, existing = existing) },
            isSameReadingAs = { _, _ -> false },
            addLocal = { },
            updateLocal = { savedLocal = it },
            deleteLocal = { },
            addRemote = { null },
            updateRemote = { pushed = it; true },
            deleteRemote = { true },
            onPendingDeleteProcessed = { },
            withSyncState = { local, remoteId, hash -> local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash) },
            mergeBeforeOverwrite = { local, remote -> local.withServerNotesIfBlank(remote.notes) },
        )

        assertEquals("45.00", pushed!!.cost)
        assertEquals(serverNotes, pushed!!.notes)
        assertEquals(serverNotes, savedLocal!!.notes)
        assertEquals(savedLocal!!.syncFingerprint(), savedLocal!!.lubeLoggerSyncHash)
    }

    /** Notes edited only in LubeLogger change the server fingerprint, so the next sync pulls them. */
    @Test
    fun `server-only note edit is pulled into Garage`() = runTest {
        val synced = record(hash = record().syncFingerprint())
        var savedLocal: FuelRecord? = null

        syncLubeLoggerRecords(
            localRecords = listOf(synced),
            remoteRecords = listOf(gasDto("Added on the web")),
            pendingDeletes = emptyList(),
            getLubeLoggerId = { it.lubeLoggerId },
            getRemoteId = { it.id ?: 0 },
            getStoredHash = { it.lubeLoggerSyncHash },
            getLocalFingerprint = { it.syncFingerprint() },
            getRemoteFingerprint = { it.toFuelRecord(1L)?.syncFingerprint().orEmpty() },
            toDto = { local, remote -> local.toLubeLoggerDto(42, remote = remote) },
            toLocal = { dto, existing -> dto.toFuelRecord(1L, existing = existing) },
            isSameReadingAs = { _, _ -> false },
            addLocal = { },
            updateLocal = { savedLocal = it },
            deleteLocal = { },
            addRemote = { null },
            updateRemote = { error("must not push") },
            deleteRemote = { true },
            onPendingDeleteProcessed = { },
            withSyncState = { local, remoteId, hash -> local.copy(lubeLoggerId = remoteId, lubeLoggerSyncHash = hash) },
            mergeBeforeOverwrite = { local, remote -> local.withServerNotesIfBlank(remote.notes) },
        )

        assertEquals("Added on the web", savedLocal!!.notes)
    }
}
