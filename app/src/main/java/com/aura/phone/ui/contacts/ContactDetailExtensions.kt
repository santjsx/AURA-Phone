package com.aura.phone.ui.contacts

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.calllog.CallLogRepository
import com.aura.phone.core.contacts.ContactDetailsFull
import com.aura.phone.core.contacts.ContactQrGenerator
import com.aura.phone.core.contacts.ContactsRepository
import com.aura.phone.core.contacts.VcfContactService
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.SegmentedSectionLabel
import com.aura.phone.core.designsystem.components.SheetGroupedSurface
import com.aura.phone.core.designsystem.components.SheetHairlineDivider
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.theme.BottomSheetTopShape
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.model.CallDirection
import com.aura.phone.core.model.CallRecord
import com.aura.phone.core.model.ContactItem
import com.aura.phone.core.model.formatCallDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal fun formatTimelineDayHeading(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    if (timestampMillis <= 0L) return "Earlier"
    val now = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val target = Calendar.getInstance().apply { timeInMillis = timestampMillis }
    if (now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Today"
    }
    val yesterday = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (yesterday.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
        yesterday.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    ) {
        return "Yesterday"
    }
    return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestampMillis))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactCallHistorySheet(
    contact: ContactItem,
    callLogRepository: CallLogRepository,
    onCallClick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var records by remember(contact.id) { mutableStateOf<List<CallRecord>>(emptyList()) }
    var loaded by remember(contact.id) { mutableStateOf(false) }

    LaunchedEffect(contact.id, contact.phones) {
        records = callLogRepository.getCallsForNumbers(contact.phones.map { it.number })
        loaded = true
    }

    val stats = remember(records) {
        val total = records.size
        val incoming = records.count { it.direction == CallDirection.INCOMING }
        val outgoing = records.count { it.direction == CallDirection.OUTGOING }
        val missed = records.count { it.direction == CallDirection.MISSED || it.direction == CallDirection.REJECTED }
        val durationSec = records.sumOf { it.durationSeconds }
        listOf(
            "Total calls" to total.toString(),
            "Outgoing" to outgoing.toString(),
            "Incoming" to incoming.toString(),
            "Missed" to missed.toString(),
            "Duration" to formatCallDuration(durationSec)
        )
    }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val groupedRecords = remember(records) {
        records.groupBy { formatTimelineDayHeading(it.timestampMillis) }.entries.toList()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.bottomSheet,
        shape = BottomSheetTopShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .modalTouchBoundary()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.displayName,
                        fontFamily = EditorialSerifFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 24.sp,
                        color = palette.primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Call history",
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText
                    )
                }
                IconButton(onClick = onDismiss) {
                    LineIcon(R.drawable.ic_line_close, contentDescription = "Close", tint = palette.primaryText)
                }
            }

            Spacer(Modifier.height(14.dp))

            SheetGroupedSurface {
                stats.forEachIndexed { idx, (label, value) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.secondaryText)
                        Text(
                            text = value,
                            style = androidx.compose.ui.text.TextStyle(
                                fontFamily = NeutralSansFamily,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum"
                            ),
                            color = palette.primaryText
                        )
                    }
                    if (idx < stats.lastIndex) {
                        SheetHairlineDivider(startIndent = 16.dp, endIndent = 16.dp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (!loaded) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Loading call history…", fontFamily = NeutralSansFamily, fontSize = 14.sp, color = palette.secondaryText)
                }
            } else if (records.isEmpty()) {
                SheetGroupedSurface {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No recorded calls with ${contact.displayName}",
                            fontFamily = NeutralSansFamily,
                            fontSize = 14.sp,
                            color = palette.secondaryText
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 340.dp),
                    contentPadding = PaddingValues(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    groupedRecords.forEach { (dayLabel, dayRecords) ->
                        item(key = "day_$dayLabel") {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                SegmentedSectionLabel(dayLabel)
                                SheetGroupedSurface {
                                    dayRecords.forEachIndexed { idx, record ->
                                        val dirIconRes = when (record.direction) {
                                            CallDirection.OUTGOING -> R.drawable.ic_line_call_outgoing
                                            CallDirection.MISSED, CallDirection.REJECTED -> R.drawable.ic_line_call_missed
                                            CallDirection.BLOCKED -> R.drawable.ic_line_block
                                            else -> R.drawable.ic_line_call_incoming
                                        }
                                        val dirLabel = when (record.direction) {
                                            CallDirection.OUTGOING -> "Outgoing call"
                                            CallDirection.INCOMING -> "Incoming call"
                                            CallDirection.MISSED -> "Missed call"
                                            CallDirection.REJECTED -> "Declined call"
                                            CallDirection.BLOCKED -> "Blocked call"
                                        }
                                        val dirTint = when (record.direction) {
                                            CallDirection.MISSED -> palette.missedCallRed
                                            CallDirection.REJECTED -> palette.declinedAmber
                                            CallDirection.OUTGOING -> palette.outgoingLavender
                                            CallDirection.INCOMING -> palette.incomingMint
                                            CallDirection.BLOCKED -> palette.blockedMauve
                                        }
                                        val timeStr = if (record.timestampMillis > 0L) timeFmt.format(Date(record.timestampMillis)) else ""
                                        val durStr = if (record.durationSeconds > 0L) formatCallDuration(record.durationSeconds) else ""
                                        val metaRight = listOfNotNull(
                                            timeStr.takeIf { it.isNotBlank() },
                                            durStr.takeIf { it.isNotBlank() }
                                        ).joinToString(" · ")
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .then(
                                                    if (record.number.isNotBlank()) {
                                                        Modifier.clickable(role = Role.Button) { onCallClick(record.number) }
                                                    } else Modifier
                                                )
                                                .padding(horizontal = 16.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            LineIcon(dirIconRes, contentDescription = dirLabel, tint = dirTint, modifier = Modifier.size(17.dp))
                                            Spacer(Modifier.width(12.dp))
                                            Text(
                                                text = dirLabel,
                                                fontFamily = NeutralSansFamily,
                                                fontSize = 14.5.sp,
                                                color = if (record.direction == CallDirection.MISSED) palette.missedCallRed else palette.primaryText,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = metaRight,
                                                style = androidx.compose.ui.text.TextStyle(
                                                    fontFamily = NeutralSansFamily,
                                                    fontSize = 12.5.sp,
                                                    fontFeatureSettings = "tnum"
                                                ),
                                                color = palette.secondaryText
                                            )
                                            if (record.number.isNotBlank()) {
                                                Spacer(Modifier.width(8.dp))
                                                LineIcon(
                                                    iconRes = R.drawable.ic_line_call,
                                                    contentDescription = "Call back",
                                                    tint = palette.tertiaryText,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        if (idx < dayRecords.lastIndex) {
                                            SheetHairlineDivider(startIndent = 45.dp, endIndent = 14.dp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ContactQrShareDialog(
    contact: ContactItem,
    contactsRepository: ContactsRepository,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var qrBitmap by remember(contact.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(contact.id) {
        val loaded: ContactDetailsFull? = withContext(Dispatchers.IO) {
            contactsRepository.loadFullContactDetails(contact.id)
        }
        val payload = ContactQrGenerator.buildQrVcardPayload(contact, loaded)
        qrBitmap = withContext(Dispatchers.Default) {
            ContactQrGenerator.generateQrBitmap(payload = payload, sizePx = 560)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.bottomSheet,
        title = {
            Text(
                text = contact.displayName,
                fontFamily = EditorialSerifFamily,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(230.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Color.White)
                        .padding(14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = qrBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "QR vCard for ${contact.displayName}",
                            modifier = Modifier.size(200.dp)
                        )
                    } else {
                        Text("Generating QR…", fontFamily = NeutralSansFamily, color = androidx.compose.ui.graphics.Color.Black)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Scan to save contact via vCard QR",
                    fontFamily = NeutralSansFamily,
                    fontSize = 12.sp,
                    color = palette.secondaryText
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(palette.primarySurface)
                        .clickable(role = Role.Button) {
                            scope.launch {
                                val uri = VcfContactService.createShareVcfUri(context, contact, contactsRepository)
                                if (uri != null) {
                                    VcfContactService.launchShareVcfIntent(context, uri, contact.displayName)
                                }
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LineIcon(R.drawable.ic_line_share, contentDescription = null, tint = palette.primaryText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Share .vcf file", fontFamily = NeutralSansFamily, fontSize = 13.sp, color = palette.primaryText)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = palette.primaryText, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}
