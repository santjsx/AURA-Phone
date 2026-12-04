package com.aura.phone.core.designsystem.components

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aura.phone.R
import com.aura.phone.core.designsystem.theme.AuraPlatformTextStyle
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.model.SimAccount
import java.util.Locale

@Composable
fun SimSelectionDialog(
    accounts: List<SimAccount>,
    currentDefaultSimId: String?,
    subtitle: String? = null,
    hapticEnabled: Boolean = true,
    allowDismissOnClickOutside: Boolean = true,
    onSelectSim: (account: SimAccount, useAsDefault: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalAuraPalette.current
    val haptic = LocalHapticFeedback.current
    var useAsDefault by rememberSaveable { mutableStateOf(false) }
    var lastSelectTapAt by remember { mutableLongStateOf(0L) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = allowDismissOnClickOutside,
            usePlatformDefaultWidth = false
        )
    ) {
        val dialogShape = RoundedCornerShape(22.dp)
        Surface(
            shape = dialogShape,
            color = palette.bottomSheet,
            tonalElevation = 0.dp,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .widthIn(max = 348.dp)
                .fillMaxWidth()
                .border(0.5.dp, palette.subtleOutline, dialogShape)
                .modalTouchBoundary()
                .testTag("sim_selection_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp)
            ) {
                Text(
                    text = "Choose calling SIM",
                    style = TextStyle(
                        fontFamily = EditorialSerifFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 20.sp,
                        lineHeight = 25.sp,
                        letterSpacing = (-0.4).sp,
                        platformStyle = AuraPlatformTextStyle
                    ),
                    color = palette.primaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (!subtitle.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        style = TextStyle(
                            fontFamily = NeutralSansFamily,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontFeatureSettings = "tnum",
                            platformStyle = AuraPlatformTextStyle
                        ),
                        color = palette.secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Unified borderless SIM group with 0.5dp internal hairlines and typographic slot indices
                if (accounts.isEmpty()) {
                    Text(
                        text = "No calling SIM available",
                        style = TextStyle(
                            fontFamily = NeutralSansFamily,
                            fontSize = 14.sp,
                            platformStyle = AuraPlatformTextStyle
                        ),
                        color = palette.secondaryText,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    val groupShape = RoundedCornerShape(14.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(groupShape)
                            .background(palette.primarySurface)
                    ) {
                        accounts.forEachIndexed { index, account ->
                            if (index > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .height(0.5.dp)
                                        .background(palette.subtleOutline)
                                )
                            }
                            val isDefault = account.id == currentDefaultSimId
                            val slotNumber = if (account.slotIndex >= 0) account.slotIndex + 1 else index + 1
                            val formattedSlotIndex = String.format(Locale.ROOT, "%02d", slotNumber)
                            val primaryLabel = account.label.ifBlank { "SIM $slotNumber" }
                            val slotMeta = if (isDefault) "SIM $slotNumber · Default" else "SIM $slotNumber"
                            val rowInteraction = remember(account.id) { MutableInteractionSource() }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp)
                                    .clickable(
                                        interactionSource = rowInteraction,
                                        indication = ripple(color = palette.accentPeach.copy(alpha = 0.16f)),
                                        role = Role.Button,
                                        onClick = {
                                            val now = SystemClock.elapsedRealtime()
                                            if (now - lastSelectTapAt < 400L) return@clickable
                                            lastSelectTapAt = now
                                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectSim(account, useAsDefault)
                                        }
                                    )
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                                    .semantics(mergeDescendants = true) {
                                        // ponytail: single merged semantics node keeps TalkBack concise
                                    }
                                    .testTag("sim_option_${slotNumber}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = formattedSlotIndex,
                                    style = TextStyle(
                                        fontFamily = EditorialSerifFamily,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 15.sp,
                                        fontFeatureSettings = "tnum",
                                        platformStyle = AuraPlatformTextStyle
                                    ),
                                    color = if (isDefault) palette.characterPink else palette.accentPeach,
                                    modifier = Modifier.width(26.dp)
                                )
                                SimOrCarrierIcon(
                                    account = account,
                                    height = 24.dp,
                                    fallbackTint = if (isDefault) palette.characterPink else palette.accentPeach
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = primaryLabel,
                                        style = TextStyle(
                                            fontFamily = NeutralSansFamily,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 16.sp,
                                            lineHeight = 20.sp,
                                            platformStyle = AuraPlatformTextStyle
                                        ),
                                        color = palette.primaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = slotMeta,
                                        style = TextStyle(
                                            fontFamily = NeutralSansFamily,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            platformStyle = AuraPlatformTextStyle
                                        ),
                                        color = palette.tertiaryText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                if (accounts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))

                    // Compact borderless default-SIM toggle (minimum 48dp touch target, single clickable handler)
                    val prefInteraction = remember { MutableInteractionSource() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = prefInteraction,
                                indication = ripple(color = palette.subtleOutline),
                                role = Role.Checkbox,
                                onClick = {
                                    if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    useAsDefault = !useAsDefault
                                }
                            )
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                            .semantics(mergeDescendants = true) {
                                toggleableState = if (useAsDefault) ToggleableState.On else ToggleableState.Off
                                stateDescription = if (useAsDefault) "Checked" else "Unchecked"
                            }
                            .testTag("sim_default_checkbox"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(
                            iconRes = if (useAsDefault) R.drawable.ic_line_checkbox_checked else R.drawable.ic_line_checkbox_unchecked,
                            contentDescription = null,
                            tint = if (useAsDefault) palette.characterPink else palette.tertiaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Use as default SIM",
                                style = TextStyle(
                                    fontFamily = NeutralSansFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    lineHeight = 18.sp,
                                    platformStyle = AuraPlatformTextStyle
                                ),
                                color = palette.primaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Save for future calls",
                                style = TextStyle(
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    platformStyle = AuraPlatformTextStyle
                                ),
                                color = palette.tertiaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // Compact Cancel footer (min 48dp accessible touch height)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    val cancelInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .widthIn(min = 64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                interactionSource = cancelInteraction,
                                indication = ripple(color = palette.subtleOutline),
                                role = Role.Button,
                                onClick = onDismiss
                            )
                            .padding(horizontal = 12.dp)
                            .testTag("sim_cancel_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Cancel",
                            style = TextStyle(
                                fontFamily = NeutralSansFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                platformStyle = AuraPlatformTextStyle
                            ),
                            color = palette.secondaryText
                        )
                    }
                }
            }
        }
    }
}
