package com.fearmikey.garage.data.sync

import com.fearmikey.garage.data.local.CloudBackupPreferencesManager
import kotlinx.coroutines.flow.first

/**
 * Writes a Vectura Garage Server connection. Manual **Save** and **Scan to connect** both go
 * through [save], so a scanned code ends up exactly like typed-in settings (same stores, same
 * cursor reset when the server changes).
 */
object GarageConnectionWriter {

    /** Returns true when the server address changed and the cursor was reset (next sync is a first sync). */
    suspend fun save(
        preferences: GarageSyncPreferences,
        url: String,
        username: String,
        password: String,
        deviceName: String,
        resetCursor: suspend () -> Unit,
    ): Boolean {
        val changed = preferences.saveConnection(url, username, password, deviceName)
        if (changed) resetCursor()
        return changed
    }

    /**
     * Scan to connect, after the user confirmed: the sync connection (device name kept), plus the
     * WebDAV Cloud Sync address and app password for the same server when WebDAV isn't set up yet
     * (returns true then; WebDAV backups are not switched on).
     * An existing WebDAV target (e.g. Nextcloud) is never replaced.
     */
    suspend fun applyScanned(
        payload: ConnectLink.Payload,
        preferences: GarageSyncPreferences,
        cloud: CloudBackupPreferencesManager,
        resetCursor: suspend () -> Unit,
    ): Boolean {
        save(preferences, payload.serverUrl, payload.username, payload.password, preferences.current().deviceName, resetCursor)
        return fillWebDavIfEmpty(cloud, payload)
    }

    /** True when WebDAV Cloud Sync has no server yet, so Scan to connect would set it up too. */
    suspend fun webDavIsEmpty(cloud: CloudBackupPreferencesManager): Boolean = cloud.webdavUrl.first().isBlank()

    private suspend fun fillWebDavIfEmpty(cloud: CloudBackupPreferencesManager, payload: ConnectLink.Payload): Boolean {
        if (!webDavIsEmpty(cloud)) return false
        // Filled in only: the backup switch stays as it was (off on a fresh install). Turning it on
        // here would upload a backup at once, before the user has decided about sync, and a backup
        // upload lands on the server's dashboard as a new snapshot.
        cloud.setWebdavUrl(payload.webDavUrl)
        cloud.setWebdavUsername(payload.username)
        cloud.setWebdavPassword(payload.password)
        return true
    }
}
