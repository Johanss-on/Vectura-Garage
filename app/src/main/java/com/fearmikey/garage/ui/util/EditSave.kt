package com.fearmikey.garage.ui.util

/**
 * True when an edit form's result is the record it was opened with: nothing to save. [normalize]
 * blanks fields the form doesn't carry (sync uuid/updatedAt, filled in by database triggers), so
 * only real edits count. Saving an unchanged record would still bump updatedAt and queue a sync.
 */
fun <T> isUnchangedEdit(initial: T?, edited: T, normalize: (T) -> T): Boolean =
    (initial != null) && (normalize(initial) == normalize(edited))

/** Calls [onSave] with [edited], or [onUnchanged] when [isUnchangedEdit] says nothing changed. */
inline fun <T> saveIfChanged(
    initial: T?,
    edited: T,
    noinline normalize: (T) -> T,
    onSave: (T) -> Unit,
    onUnchanged: () -> Unit,
) {
    if (isUnchangedEdit(initial, edited, normalize)) onUnchanged() else onSave(edited)
}
