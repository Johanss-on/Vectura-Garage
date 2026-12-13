package com.fearmikey.garage.ui.whatsnew

import com.fearmikey.garage.data.repository.PreferencesRepository
import kotlinx.coroutines.flow.first

/** What to do about the "What's new" dialog on this app start. */
enum class WhatsNewDecision {
    /** Show the entries since the last seen version; record the version once the user dismisses it. */
    SHOW,

    /** Don't show anything, just record the current version now. */
    RECORD_ONLY,

    /** The current version is already recorded. */
    NOTHING,
}

object WhatsNewPolicy {

    /**
     * @param lastSeenVersionCode the stored versionCode, `null` when nothing is stored yet (a fresh
     *   install, or an update from a version that predates this feature).
     * @param isExistingInstall whether the app was already set up before this start (onboarding
     *   completed). Tells an update from a pre-"What's new" version apart from a fresh install,
     *   which gets the onboarding instead.
     * @param hasEntry whether [WhatsNew] has at least one entry newer than the last seen version
     *   and not newer than the current one.
     */
    fun decide(
        currentVersionCode: Int,
        lastSeenVersionCode: Int?,
        isExistingInstall: Boolean,
        hasEntry: Boolean,
    ): WhatsNewDecision = when {
        lastSeenVersionCode == currentVersionCode -> WhatsNewDecision.NOTHING
        lastSeenVersionCode == null && !isExistingInstall -> WhatsNewDecision.RECORD_ONLY
        lastSeenVersionCode != null && lastSeenVersionCode > currentVersionCode -> WhatsNewDecision.RECORD_ONLY
        hasEntry -> WhatsNewDecision.SHOW
        else -> WhatsNewDecision.RECORD_ONLY
    }

    /**
     * Reads the stored state, applies [decide] and records the version right away unless the
     * dialog should be shown. Returns what to show (every skipped version's entries, capped), or `null`.
     */
    suspend fun resolve(
        preferences: PreferencesRepository,
        currentVersionCode: Int,
        currentVersionName: String,
        updateFor: (lastSeenVersionName: String?, currentVersionName: String) -> WhatsNewUpdate? =
            { lastSeen, current -> WhatsNew.updateSince(lastSeen, current) },
    ): WhatsNewUpdate? {
        val lastSeenCode = preferences.lastSeenVersionCode.first()
        if (lastSeenCode == currentVersionCode) return null
        val update = updateFor(preferences.lastSeenVersionName.first(), currentVersionName)
        val decision = decide(
            currentVersionCode = currentVersionCode,
            lastSeenVersionCode = lastSeenCode,
            isExistingInstall = preferences.onboardingCompleted.first(),
            hasEntry = update != null,
        )
        return when (decision) {
            WhatsNewDecision.SHOW -> update
            WhatsNewDecision.RECORD_ONLY -> {
                record(preferences, currentVersionCode, currentVersionName)
                null
            }
            WhatsNewDecision.NOTHING -> null
        }
    }

    /** Stores the running version as seen (code for same/downgrade checks, name for the skipped-version range). */
    suspend fun record(preferences: PreferencesRepository, versionCode: Int, versionName: String) {
        preferences.setLastSeenVersionName(versionName)
        preferences.setLastSeenVersionCode(versionCode)
    }
}
