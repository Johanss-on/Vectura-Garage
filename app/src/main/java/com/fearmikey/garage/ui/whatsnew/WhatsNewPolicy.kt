package com.fearmikey.garage.ui.whatsnew

import com.fearmikey.garage.data.repository.PreferencesRepository
import kotlinx.coroutines.flow.first

/** What to do about the "What's new" dialog on this app start. */
enum class WhatsNewDecision {
    /** Show the current version's entry; record the version once the user dismisses it. */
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
     * @param hasEntry whether [WhatsNew] has a curated entry for the current version.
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
     * dialog should be shown. Returns the entry to show, or `null`.
     */
    suspend fun resolve(
        preferences: PreferencesRepository,
        currentVersionCode: Int,
        currentVersionName: String,
        entryFor: (String) -> WhatsNewEntry? = WhatsNew::entryFor,
    ): WhatsNewEntry? {
        val entry = entryFor(currentVersionName)
        val decision = decide(
            currentVersionCode = currentVersionCode,
            lastSeenVersionCode = preferences.lastSeenVersionCode.first(),
            isExistingInstall = preferences.onboardingCompleted.first(),
            hasEntry = entry != null,
        )
        return when (decision) {
            WhatsNewDecision.SHOW -> entry
            WhatsNewDecision.RECORD_ONLY -> {
                preferences.setLastSeenVersionCode(currentVersionCode)
                null
            }
            WhatsNewDecision.NOTHING -> null
        }
    }
}
