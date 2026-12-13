package com.fearmikey.garage.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fearmikey.garage.R
import com.fearmikey.garage.data.local.CloudBackupPreferencesManager
import com.fearmikey.garage.data.repository.BackupRepository
import com.fearmikey.garage.data.repository.BackupResult
import com.fearmikey.garage.data.sync.ConflictEntry
import com.fearmikey.garage.data.sync.ConnectLink
import com.fearmikey.garage.data.sync.ConnectLinkInbox
import com.fearmikey.garage.data.sync.GarageConnectionWriter
import com.fearmikey.garage.data.sync.FirstSyncChoice
import com.fearmikey.garage.data.sync.GarageSyncPreferences
import com.fearmikey.garage.data.sync.GarageSyncRepository
import com.fearmikey.garage.data.sync.GarageSyncResult
import com.fearmikey.garage.data.sync.GarageSyncSettings
import com.fearmikey.garage.notification.GarageSyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Transient screen state (settings themselves come from [GarageSyncPreferences]). */
data class GarageSyncUiState(
    val testing: Boolean = false,
    val message: String? = null,
    val pendingChanges: Int = 0,
    val conflicts: List<ConflictEntry>? = null,
    val loadingConflicts: Boolean = false,
    val deletesWaiting: Int = 0,
    /** Writing the local backup before "Replace this phone's data". */
    val backingUp: Boolean = false,
    /** Scan to connect: a valid code waiting for the user's confirmation (nothing saved yet). */
    val scanned: ConnectLink.Payload? = null,
    /** The confirmed code would also set up WebDAV Cloud Sync (it has no server yet). */
    val scannedFillsWebDav: Boolean = false,
    /** Scan to connect saved the settings and the connection test passed: offer to turn sync on. */
    val connectedAfterScan: Boolean = false,
)

@HiltViewModel
class GarageSyncViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: GarageSyncPreferences,
    private val repository: GarageSyncRepository,
    private val backupRepository: BackupRepository,
    private val cloudPreferences: CloudBackupPreferencesManager,
) : ViewModel() {

    val settings: StateFlow<GarageSyncSettings?> = preferences.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val running: StateFlow<Boolean> = repository.running

    private val _ui = MutableStateFlow(GarageSyncUiState())
    val ui: StateFlow<GarageSyncUiState> = _ui.asStateFlow()

    init {
        refreshPending()
        // A tapped vecturagarage://connect link: shown in the same confirmation sheet as a scan.
        viewModelScope.launch {
            ConnectLinkInbox.pending.filterNotNull().collect { ConnectLinkInbox.take()?.let(::onScanResult) }
        }
    }

    fun refreshPending() {
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { repository.pendingChanges() }
            _ui.update { it.copy(pendingChanges = n) }
        }
    }

    fun consumeMessage() = _ui.update { it.copy(message = null) }

    fun save(url: String, username: String, password: String, deviceName: String) {
        viewModelScope.launch {
            // A different server: its first sync asks again instead of pulling from the old cursor.
            GarageConnectionWriter.save(preferences, url, username, password, deviceName, ::resetCursor)
            val s = preferences.current()
            GarageSyncScheduler.scheduleOrCancel(context, s.enabled && s.configured)
            _ui.update { it.copy(message = context.getString(R.string.sync_saved)) }
        }
    }

    private suspend fun resetCursor() {
        withContext(Dispatchers.IO) { repository.resetCursor() }
    }

    /** Scan to connect: the scanner's text (or a tapped link). Valid codes open the confirmation sheet. */
    fun onScanResult(text: String?) {
        when (val r = ConnectLink.parse(text)) {
            is ConnectLink.Result.Ok -> viewModelScope.launch {
                val fillsWebDav = GarageConnectionWriter.webDavIsEmpty(cloudPreferences)
                _ui.update { it.copy(scanned = r.payload, scannedFillsWebDav = fillsWebDav, connectedAfterScan = false) }
            }
            is ConnectLink.Result.Invalid -> _ui.update {
                it.copy(
                    message = context.getString(
                        when (r.reason) {
                            ConnectLink.Reason.NOT_A_CONNECT_CODE -> R.string.sync_scan_not_connect_code
                            ConnectLink.Reason.UNSUPPORTED_VERSION -> R.string.sync_scan_unsupported_version
                            ConnectLink.Reason.BAD_URL -> R.string.sync_scan_bad_url
                            ConnectLink.Reason.MISSING_FIELDS -> R.string.sync_scan_missing_fields
                        },
                    ),
                )
            }
        }
    }

    fun dismissScanned() = _ui.update { it.copy(scanned = null) }

    /**
     * "Connect" in the confirmation sheet: saves the same settings as manual entry, then runs the
     * normal connection test. Sync itself is only turned on from [startSyncAfterScan], which goes
     * through the usual first-sync question.
     */
    fun confirmScanned() {
        val p = _ui.value.scanned ?: return
        _ui.update { it.copy(scanned = null, testing = true) }
        viewModelScope.launch {
            GarageConnectionWriter.applyScanned(p, preferences, cloudPreferences, ::resetCursor)
            val s = preferences.current()
            GarageSyncScheduler.scheduleOrCancel(context, s.enabled && s.configured)
            val r = repository.testConnection(p.serverUrl, p.username, p.password)
            _ui.update {
                it.copy(
                    testing = false,
                    connectedAfterScan = r is GarageSyncResult.Success,
                    message = (r as? GarageSyncResult.Failure)?.message?.let { m -> context.getString(R.string.sync_scan_saved_test_failed, m) },
                )
            }
        }
    }

    fun dismissConnectedAfterScan() = _ui.update { it.copy(connectedAfterScan = false) }

    /** "Turn on sync" after a scan: the same as the switch (first sync asks Replace / Merge as usual). */
    fun startSyncAfterScan() {
        _ui.update { it.copy(connectedAfterScan = false) }
        setEnabled(true)
    }

    fun test(url: String, username: String, password: String) {
        viewModelScope.launch {
            _ui.update { it.copy(testing = true) }
            val pw = password.ifEmpty { preferences.password() }
            val r = repository.testConnection(url, username, pw)
            _ui.update {
                it.copy(
                    testing = false,
                    message = when (r) {
                        is GarageSyncResult.Success -> context.getString(R.string.sync_test_ok)
                        is GarageSyncResult.Failure -> r.message
                        is GarageSyncResult.DeletesNeedConfirmation, is GarageSyncResult.FirstSyncChoiceNeeded -> null
                    },
                )
            }
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val s = preferences.current()
            if (enabled && !s.configured) {
                _ui.update { it.copy(message = context.getString(R.string.sync_setup_first)) }
                return@launch
            }
            preferences.setEnabled(enabled)
            GarageSyncScheduler.scheduleOrCancel(context, enabled)
            if (enabled) syncNow()
        }
    }

    /** "Sync settings": turning it on syncs soon so this phone and the server line up. */
    fun setSyncSettings(enabled: Boolean) {
        viewModelScope.launch {
            preferences.setSyncSettings(enabled)
            val s = preferences.current()
            if (enabled && s.enabled && s.configured) GarageSyncScheduler.syncSoon(context)
        }
    }

    fun syncNow(confirmDeletes: Boolean = false, firstSyncChoice: FirstSyncChoice? = null) {
        viewModelScope.launch {
            if (confirmDeletes) preferences.setAllowMassDelete(true)
            val r = repository.syncNow(firstSyncChoice)
            _ui.update {
                it.copy(
                    deletesWaiting = (r as? GarageSyncResult.DeletesNeedConfirmation)?.deletes ?: 0,
                    message = (r as? GarageSyncResult.Failure)?.message,
                )
            }
            refreshPending()
            if (_ui.value.conflicts != null) loadConflicts()
        }
    }

    /** First sync, "Replace": writes a backup ZIP to [backupUri] first and only replaces if that worked. */
    fun replaceWithServer(backupUri: Uri) {
        viewModelScope.launch {
            _ui.update { it.copy(backingUp = true) }
            val backup = backupRepository.exportBackup(backupUri)
            _ui.update { it.copy(backingUp = false) }
            if (backup is BackupResult.Failure) {
                _ui.update { it.copy(message = context.getString(R.string.sync_first_backup_failed, backup.message)) }
                return@launch
            }
            syncNow(firstSyncChoice = FirstSyncChoice.REPLACE)
        }
    }

    /** First sync, "Merge": keeps both sides and links records that are the same. */
    fun mergeWithServer() = syncNow(firstSyncChoice = FirstSyncChoice.MERGE)

    /** First sync, "Cancel": turns sync off, nothing changes on either side. */
    fun cancelFirstSync() = setEnabled(false)

    fun loadConflicts() {
        viewModelScope.launch {
            _ui.update { it.copy(loadingConflicts = true) }
            val list = runCatching { repository.conflicts() }
            _ui.update {
                it.copy(
                    loadingConflicts = false,
                    conflicts = list.getOrNull() ?: it.conflicts,
                    message = list.exceptionOrNull()?.let { e -> e.message ?: e.javaClass.simpleName },
                )
            }
        }
    }
}
