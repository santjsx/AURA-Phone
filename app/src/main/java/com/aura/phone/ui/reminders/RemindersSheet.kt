package com.aura.phone.ui.reminders

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.SegmentedListItem
import com.aura.phone.core.designsystem.theme.BottomSheetTopShape
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.reminders.ReminderRepository
import com.aura.phone.core.reminders.model.CallReminder
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemindersBottomSheet(
    reminderRepository: ReminderRepository,
    onCallClick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val reminders by reminderRepository.getActiveReminders().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bottomSheet,
        shape = BottomSheetTopShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_reminder,
                        contentDescription = null,
                        tint = palette.primaryText,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Reminders (${reminders.size})",
                        fontFamily = EditorialSerifFamily,
                        fontSize = 24.sp,
                        color = palette.primaryText
                    )
                }

                TextButton(onClick = onDismiss) {
                    Text("Close", fontFamily = NeutralSansFamily, color = palette.secondaryText)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (reminders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.primarySurface)
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No pending callback reminders.",
                        fontFamily = NeutralSansFamily,
                        fontSize = 14.sp,
                        color = palette.secondaryText
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    itemsIndexed(reminders, key = { _, r -> r.id }) { idx, reminder ->
                        SegmentedListItem(index = idx, count = reminders.size) {
                            ReminderRow(
                                reminder = reminder,
                                onCall = {
                                    scope.launch {
                                        reminderRepository.markCompleted(reminder.id)
                                        onCallClick(reminder.number)
                                        onDismiss()
                                    }
                                },
                                onComplete = {
                                    scope.launch { reminderRepository.markCompleted(reminder.id) }
                                },
                                onDelete = {
                                    scope.launch { reminderRepository.deleteReminder(reminder.id) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(
    reminder: CallReminder,
    onCall: () -> Unit,
    onComplete: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val dateStr = remember(reminder.scheduledTimeMillis) {
        val diff = reminder.scheduledTimeMillis - System.currentTimeMillis()
        if (diff > 0) {
            val mins = (diff / (60 * 1000L)).coerceAtLeast(1)
            if (mins < 60) "In $mins min"
            else SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(reminder.scheduledTimeMillis))
        } else {
            "Due now"
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = reminder.contactName ?: reminder.number,
                fontFamily = NeutralSansFamily,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = palette.primaryText
            )
            if (reminder.contactName != null) {
                Text(reminder.number, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
            }
            if (!reminder.note.isNullOrBlank()) {
                Text("· ${reminder.note}", fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.secondaryText)
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(dateStr, fontFamily = NeutralSansFamily, fontSize = 12.sp, color = palette.tertiaryText)
        }

        Row {
            IconButton(onClick = onCall, modifier = Modifier.size(40.dp)) {
                LineIcon(R.drawable.ic_line_call, contentDescription = "Call", tint = palette.callGreen, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onComplete, modifier = Modifier.size(40.dp)) {
                LineIcon(R.drawable.ic_line_check, contentDescription = "Complete", tint = palette.primaryText, modifier = Modifier.size(19.dp))
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                LineIcon(R.drawable.ic_line_delete, contentDescription = "Delete", tint = palette.missedCallRed, modifier = Modifier.size(19.dp))
            }
        }
    }
}
