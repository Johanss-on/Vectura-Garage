package com.fearmikey.garage.ui.whatsnew

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.ui.graphics.vector.ImageVector
import com.fearmikey.garage.R

/** One headline in the "What's new" dialog. */
data class WhatsNewItem(
    val icon: ImageVector,
    @param:StringRes val title: Int,
    @param:StringRes val description: Int,
)

/** The curated headlines for one release, keyed by its versionName (e.g. "1.6.0"). */
data class WhatsNewEntry(
    val versionName: String,
    val items: List<WhatsNewItem>,
) {
    /** Full release notes: the GitHub release for this version's tag. */
    val releaseNotesUrl: String
        get() = "https://github.com/fearmikey/Vectura-Garage/releases/tag/v$versionName"
}

/**
 * Curated "What's new" entries, shown once after updating to a version listed here
 * (see [WhatsNewPolicy]). Versions without an entry update silently.
 *
 * To add a release: add an entry keyed by its exact versionName with 3-6 items, and put the
 * title/description strings in strings_whatsnew.xml of every values folder (13 locales; WhatsNewEntriesTest
 * checks that). Pick the headlines from that version's CHANGELOG section.
 */
object WhatsNew {

    val entries: List<WhatsNewEntry> = listOf(
        WhatsNewEntry(
            versionName = "1.6.0",
            items = listOf(
                WhatsNewItem(Icons.Filled.AutoAwesome, R.string.whats_new_160_name_title, R.string.whats_new_160_name_desc),
                WhatsNewItem(Icons.Filled.CloudSync, R.string.whats_new_160_server_title, R.string.whats_new_160_server_desc),
                WhatsNewItem(Icons.Filled.Widgets, R.string.whats_new_160_widgets_title, R.string.whats_new_160_widgets_desc),
                WhatsNewItem(Icons.Filled.LocalGasStation, R.string.whats_new_160_missed_title, R.string.whats_new_160_missed_desc),
                WhatsNewItem(Icons.Filled.PictureAsPdf, R.string.whats_new_160_pdf_title, R.string.whats_new_160_pdf_desc),
                WhatsNewItem(Icons.Filled.EventRepeat, R.string.whats_new_160_costs_title, R.string.whats_new_160_costs_desc),
            ),
        ),
    )

    /** The entry for [versionName], ignoring any suffix such as "-debug" or " (beta)". The popup uses only this. */
    fun entryFor(versionName: String): WhatsNewEntry? {
        val bare = bare(versionName)
        return entries.firstOrNull { it.versionName == bare }
    }

    /**
     * The newest entry for [versionName] or an older version, for Settings: a release without its
     * own entry still lets the user reopen the last one.
     */
    fun latestUpTo(versionName: String): WhatsNewEntry? {
        val current = parseVersion(versionName) ?: return null
        return entries
            .mapNotNull { entry -> parseVersion(entry.versionName)?.let { entry to it } }
            .filter { (_, version) -> compareVersions(version, current) <= 0 }
            .maxWithOrNull { a, b -> compareVersions(a.second, b.second) }
            ?.first
    }

    private fun bare(versionName: String) = versionName.trim().substringBefore('-').substringBefore(' ')

    private fun parseVersion(versionName: String): List<Int>? =
        bare(versionName).split('.').map { it.toIntOrNull() ?: return null }

    private fun compareVersions(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }
}
