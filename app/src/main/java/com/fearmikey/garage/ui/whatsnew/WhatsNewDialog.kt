package com.fearmikey.garage.ui.whatsnew

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fearmikey.garage.R

/** Single-release form, used by Settings to reopen the latest entry. */
@Composable
fun WhatsNewDialog(
    entry: WhatsNewEntry,
    onDismiss: () -> Unit,
    onSeeAllChanges: () -> Unit,
) = WhatsNewDialog(WhatsNewUpdate(listOf(entry)), onDismiss, onSeeAllChanges)

/**
 * The "What's new" dialog: the headlines of every version in [update] (newest first, grouped by
 * version when there are several), "Got it" and "See all changes" (opens [WhatsNewUpdate.seeAllUrl]).
 * Dismissing it in any way counts as seen.
 */
@Composable
fun WhatsNewDialog(
    update: WhatsNewUpdate,
    onDismiss: () -> Unit,
    onSeeAllChanges: () -> Unit,
) {
    val grouped = update.shown.size > 1
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.Celebration,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = if (grouped) {
                    stringResource(R.string.whats_new_title_multi)
                } else {
                    stringResource(R.string.whats_new_title, update.shown.single().versionName)
                },
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                update.shown.forEach { entry ->
                    if (grouped) {
                        Text(
                            text = stringResource(R.string.whats_new_version_header, entry.versionName),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { heading() },
                        )
                    }
                    entry.items.forEach { item -> WhatsNewRow(item) }
                }
                if (update.earlier.isNotEmpty()) {
                    Text(
                        text = stringResource(
                            R.string.whats_new_earlier_versions,
                            update.earlier.joinToString(", "),
                            stringResource(R.string.whats_new_see_all),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.whats_new_got_it))
            }
        },
        dismissButton = {
            TextButton(onClick = onSeeAllChanges) {
                Text(stringResource(R.string.whats_new_see_all))
            }
        },
    )
}

@Composable
private fun WhatsNewRow(item: WhatsNewItem) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top,
        // One TalkBack stop per headline: title, then description. The icon only decorates.
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(22.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(item.title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(item.description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
