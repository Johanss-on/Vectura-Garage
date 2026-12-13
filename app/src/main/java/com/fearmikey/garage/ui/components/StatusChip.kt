package com.fearmikey.garage.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import com.fearmikey.garage.R
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.fearmikey.garage.data.repository.ReminderStatus
import com.fearmikey.garage.ui.theme.GarageTheme
import com.fearmikey.garage.ui.theme.StatusOk
import com.fearmikey.garage.ui.theme.StatusOverdue
import com.fearmikey.garage.ui.theme.StatusUpcoming

/** Small colored pill summarizing a [ReminderStatus] (Overdue / Upcoming / OK / Done). */
@Composable
fun StatusChip(status: ReminderStatus, modifier: Modifier = Modifier) {
    val (label, color) = when (status) {
        ReminderStatus.OVERDUE -> stringResource(R.string.status_overdue) to StatusOverdue
        ReminderStatus.UPCOMING -> stringResource(R.string.status_upcoming) to StatusUpcoming
        ReminderStatus.OK -> stringResource(R.string.status_on_track) to StatusOk
        ReminderStatus.COMPLETED -> stringResource(R.string.status_done) to MaterialTheme.colorScheme.outline
    }
    AssistChip(
        onClick = {},
        enabled = false,
        modifier = modifier,
        label = { ChipLabel(label) },
        leadingIcon = {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color)
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            disabledLabelColor = MaterialTheme.colorScheme.onSurface,
            disabledLeadingIconContentColor = color,
        ),
    )
}

/**
 * One-line chip label. Chips placed in a Row next to other content otherwise get squeezed and
 * wrap one letter per line ("Parti/al", "H/o/m/e"); this keeps the word whole and ellipsizes
 * only if a single chip is wider than the screen. Put such chips in a FlowRow.
 */
@Composable
fun ChipLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

@Preview(showBackground = true)
@Composable
private fun StatusChipPreview() {
    GarageTheme {
        Row {
            StatusChip(ReminderStatus.OVERDUE)
            StatusChip(ReminderStatus.UPCOMING)
            StatusChip(ReminderStatus.OK)
            StatusChip(ReminderStatus.COMPLETED)
        }
    }
}
