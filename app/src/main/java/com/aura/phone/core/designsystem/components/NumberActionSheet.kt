package com.aura.phone.core.designsystem.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.annotation.DrawableRes
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.aura.phone.R
import com.aura.phone.core.designsystem.theme.BottomSheetTopShape
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.screening.SpamShieldRepository
import com.aura.phone.core.screening.model.ScreeningAction
import com.aura.phone.core.screening.model.ScreeningLogEntry
import com.aura.phone.core.screening.model.ScreeningReason
import java.util.UUID

fun copyPhoneNumberToClipboard(context: Context, number: String): Boolean {
    val clean = number.trim()
    if (clean.isBlank()) return false
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText("Phone number", clean))
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, "Number copied", Toast.LENGTH_SHORT).show()
    }
    return true
}

suspend fun blockOrReportNumber(
    spamShieldRepository: SpamShieldRepository,
    number: String,
    reason: String,
    reportAsSpam: Boolean
): Boolean {
    val cleanNumber = number.replace("\u0000", "").trim()
    if (cleanNumber.isBlank()) return false
    val cleanReason = reason.replace("\u0000", "").trim().ifBlank { "Blocked by user" }
    return if (reportAsSpam) {
        spamShieldRepository.reportSpam(cleanNumber, cleanReason, alsoBlock = true)
    } else {
        spamShieldRepository.blockNumber(cleanNumber, cleanReason)
    }
}

private data class NumberActionItem(
    val label: String,
    @DrawableRes val iconRes: Int,
    val tint: Color,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NumberActionSheet(
    title: String,
    number: String,
    onDismiss: () -> Unit,
    onEditBeforeCall: (() -> Unit)? = null,
    onBlockOrReport: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    val palette = LocalAuraPalette.current
    val context = LocalContext.current
    val cleanNumber = number.trim()
    val hasNumber = cleanNumber.isNotBlank()

    val actions = buildList {
        if (hasNumber) {
            add(
                NumberActionItem(
                    label = "Copy number",
                    iconRes = R.drawable.ic_line_copy,
                    tint = palette.primaryText,
                    onClick = {
                        copyPhoneNumberToClipboard(context, cleanNumber)
                        onDismiss()
                    }
                )
            )
            if (onEditBeforeCall != null) {
                add(
                    NumberActionItem(
                        label = "Edit number before call",
                        iconRes = R.drawable.ic_line_edit,
                        tint = palette.primaryText,
                        onClick = {
                            onDismiss()
                            onEditBeforeCall()
                        }
                    )
                )
            }
            if (onBlockOrReport != null) {
                add(
                    NumberActionItem(
                        label = "Block or report",
                        iconRes = R.drawable.ic_line_block,
                        tint = palette.missedCallRed,
                        onClick = {
                            onDismiss()
                            onBlockOrReport()
                        }
                    )
                )
            }
        }
        if (onDelete != null) {
            add(
                NumberActionItem(
                    label = "Delete",
                    iconRes = R.drawable.ic_line_delete,
                    tint = palette.missedCallRed,
                    onClick = {
                        onDismiss()
                        onDelete()
                    }
                )
            )
        }
    }

    if (actions.isEmpty()) {
        onDismiss()
        return
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.bottomSheet,
        shape = BottomSheetTopShape
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = title.ifBlank { cleanNumber.ifBlank { "Number options" } },
                fontFamily = EditorialSerifFamily,
                fontSize = 24.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (hasNumber && title != cleanNumber) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = cleanNumber,
                    fontFamily = NeutralSansFamily,
                    fontSize = 13.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                actions.forEachIndexed { idx, action ->
                    SegmentedListItem(
                        index = idx,
                        count = actions.size,
                        containerColor = palette.primarySurface,
                        onClick = action.onClick
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            LineIcon(
                                iconRes = action.iconRes,
                                contentDescription = null,
                                tint = action.tint,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = action.label,
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = action.tint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlockOrReportDialog(
    displayName: String,
    number: String,
    onDismiss: () -> Unit,
    onConfirm: (reason: String, reportAsSpam: Boolean) -> Unit
) {
    val palette = LocalAuraPalette.current
    var reportAsSpam by remember(number) { mutableStateOf(true) }
    val categories = remember {
        listOf("Spam / Telemarketer", "Scam / Fraud", "Robocall", "Unwanted")
    }
    var selectedCategory by remember(number) { mutableStateOf(categories.first()) }
    val targetLabel = displayName.ifBlank { number }.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = true),
        containerColor = palette.bottomSheet,
        title = {
            Text(
                text = "Block or report $targetLabel?",
                fontFamily = EditorialSerifFamily,
                color = palette.primaryText
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = if (number.isNotBlank() && targetLabel != number) {
                        "Future calls from $number will be blocked by Spam Shield."
                    } else {
                        "Future calls from this number will be blocked by Spam Shield."
                    },
                    fontFamily = NeutralSansFamily,
                    fontSize = 13.5.sp,
                    color = palette.secondaryText
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(CircleShape)
                        .background(palette.primarySurface)
                        .border(0.75.dp, palette.subtleOutline.copy(alpha = 0.55f), CircleShape)
                        .clickable(role = Role.Checkbox) { reportAsSpam = !reportAsSpam }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LineIcon(
                        iconRes = if (reportAsSpam) R.drawable.ic_line_checkbox_checked else R.drawable.ic_line_checkbox_unchecked,
                        contentDescription = null,
                        tint = palette.primaryText,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Report call as spam",
                        fontFamily = NeutralSansFamily,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.primaryText
                    )
                }

                Text(
                    text = if (reportAsSpam) {
                        "Report is saved locally on this device (no remote Google/cloud database is configured)."
                    } else {
                        "Only blocks calls locally on this device."
                    },
                    fontFamily = NeutralSansFamily,
                    fontSize = 11.5.sp,
                    color = palette.tertiaryText
                )

                if (reportAsSpam) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        categories.forEach { category ->
                            val isSelected = selectedCategory == category
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isSelected) palette.primaryText else palette.primarySurface)
                                    .border(
                                        0.75.dp,
                                        if (isSelected) palette.primaryText else palette.subtleOutline.copy(alpha = 0.55f),
                                        CircleShape
                                    )
                                    .clickable { selectedCategory = category }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = category,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) palette.background else palette.secondaryText
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val reason = if (reportAsSpam) selectedCategory else "Blocked by user"
                onConfirm(reason, reportAsSpam)
            }) {
                Text(
                    text = if (reportAsSpam) "Block & report" else "Block",
                    color = palette.missedCallRed,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.secondaryText)
            }
        }
    )
}
