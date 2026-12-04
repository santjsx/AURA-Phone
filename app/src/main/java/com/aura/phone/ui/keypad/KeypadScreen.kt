@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.aura.phone.ui.keypad

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import androidx.activity.compose.BackHandler
import com.aura.phone.core.telecom.PhoneNumberSanitizer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.DIALPAD_KEYS
import com.aura.phone.core.designsystem.components.KeypadKey
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.model.SimAccount
import com.aura.phone.core.model.T9MatchResult
import com.aura.phone.core.model.T9MatchType
import com.aura.phone.core.search.T9SearchEngine

/**
 * Keypad Screen with Real-Time T9 Search Engine and Apple HIG Aesthetics (DIAL-01, DIAL-02, DIAL-03, DIAL-04).
 */
@Composable
fun KeypadScreen(
    initialNumber: String = "",
    simAccounts: List<SimAccount>,
    t9SearchEngine: T9SearchEngine? = null,
    onPlaceCall: (number: String, simAccount: SimAccount?) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var dialedNumber by androidx.compose.runtime.saveable.rememberSaveable(initialNumber) { mutableStateOf(sanitizeDialedInput(initialNumber)) }
    var selectedSimIndex by remember { mutableStateOf(0) }
    var t9Matches by remember { mutableStateOf<List<T9MatchResult>>(emptyList()) }

    val selectedSim = simAccounts.getOrNull(selectedSimIndex) ?: simAccounts.firstOrNull()

    // Back gesture clears dialed digits if present, or clocks the app if empty
    BackHandler(enabled = dialedNumber.isNotBlank()) {
        dialedNumber = ""
    }

    // Trigger fast T9 lookup as digits change
    LaunchedEffect(dialedNumber, t9SearchEngine) {
        t9Matches = if (t9SearchEngine != null && dialedNumber.isNotBlank()) {
            t9SearchEngine.search(dialedNumber)
        } else {
            emptyList()
        }
    }

    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ViceColors.AmoledBlack)
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 24.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Upper Area: T9 Suggestions & Number Display
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                // T9 Search Suggestions Row
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (t9Matches.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(t9Matches, key = { "${it.contact.id}_${it.matchedPhone.number}" }) { match ->
                                T9MatchChip(
                                    match = match,
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        dialedNumber = match.matchedPhone.number
                                    },
                                    onDirectCall = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onPlaceCall(match.matchedPhone.number, selectedSim)
                                    }
                                )
                            }
                        }
                    }
                }

                // SIM Switcher (Apple HIG Segmented Capsule for Dual SIM, or subtle status badge)
                if (simAccounts.size > 1) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(ViceColors.PrimarySurface)
                            .border(0.65.dp, ViceColors.SubtleOutline, RoundedCornerShape(16.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        simAccounts.forEachIndexed { index, account ->
                            val isSelected = index == selectedSimIndex
                            val label = account.label.ifBlank { "SIM ${index + 1}" }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(if (isSelected) ViceColors.TwilightViolet else Color.Transparent)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        selectedSimIndex = index
                                    }
                                    .padding(horizontal = 14.dp, vertical = 5.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    LineIcon(
                                        iconRes = R.drawable.ic_line_sim,
                                        contentDescription = null,
                                        tint = if (isSelected) Color.White else ViceColors.SecondaryText,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = label,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) Color.White else ViceColors.SecondaryText
                                    )
                                }
                            }
                        }
                    }
                } else if (simAccounts.size == 1) {
                    val label = simAccounts.first().label.ifBlank { "Cellular" }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(ViceColors.DeepAubergine)
                            .padding(horizontal = 10.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_sim,
                            contentDescription = null,
                            tint = ViceColors.MutedText,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            color = ViceColors.SecondaryText,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Formatted Dialed Number Display (EC-011, EC-351..EC-375)
                val formatted = remember(dialedNumber) {
                    val defaultCountry = try {
                        java.util.Locale.getDefault().country.ifBlank { "US" }
                    } catch (_: Throwable) {
                        "US"
                    }
                    PhoneNumberSanitizer.formatDisplayNumber(dialedNumber, defaultCountry)
                }
                val numScroll = rememberScrollState()
                LaunchedEffect(formatted) {
                    if (formatted.isNotEmpty()) {
                        numScroll.scrollTo(numScroll.maxValue)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .horizontalScroll(numScroll),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = formatted.ifBlank { " " },
                        fontSize = when {
                            formatted.length > 14 -> 26.sp
                            formatted.length > 10 -> 32.sp
                            else -> 38.sp
                        },
                        lineHeight = 42.sp,
                        fontWeight = FontWeight.Normal,
                        color = if (formatted.isBlank()) Color.Transparent else ViceColors.PrimaryText,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Fixed 32dp slot for "+ Add Number" so first digit never shifts keypad
                Box(
                    modifier = Modifier.height(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (dialedNumber.isNotBlank()) {
                        Text(
                            text = "Add Number",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = ViceColors.SunsetPeach,
                            modifier = Modifier
                                .clickable {
                                    val insertIntent = Intent(Intent.ACTION_INSERT).apply {
                                        type = ContactsContract.Contacts.CONTENT_TYPE
                                        putExtra(ContactsContract.Intents.Insert.PHONE, dialedNumber)
                                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    context.startActivity(insertIntent)
                                }
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // 3x4 Dialpad (Apple HIG 78dp Frosted Circular Keys)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DIALPAD_KEYS.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        row.forEach { key ->
                            AppleKeypadDigitButton(
                                key = key,
                                onTap = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (dialedNumber.length < 32) {
                                        dialedNumber += key.digit
                                    }
                                },
                                onLongPress = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    when (key.digit) {
                                        '0' -> if (dialedNumber.length < 32) dialedNumber += '+'
                                        '1' -> onPlaceCall("voicemail", selectedSim)
                                        '*' -> if (dialedNumber.length < 32) dialedNumber += ',' // DTMF Pause (EC-024)
                                        '#' -> if (dialedNumber.length < 32) dialedNumber += ';' // DTMF Wait (EC-025)
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Bottom Action Bar: Call Button and Backspace
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Placeholder to keep Call Button perfectly centered
                Spacer(modifier = Modifier.size(56.dp))

                // Apple Green Call Button (74dp Vibrant Green)
                val callDesc = stringResource(R.string.action_place_call)
                Box(
                    modifier = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(ViceColors.AnswerCallGreen)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = Color.White),
                            enabled = dialedNumber.isNotBlank()
                        ) {
                            if (dialedNumber.isNotBlank()) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val targetSim = selectedSim // Capture immutably at tap time (EC-211)
                                onPlaceCall(sanitizeDialedInput(dialedNumber), targetSim)
                            }
                        }
                        .semantics {
                            this.contentDescription = callDesc
                            this.role = Role.Button
                        },
                    contentAlignment = Alignment.Center
                ) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_call_filled,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }

                // Animated Backspace Button (Right side)
                Box(
                    modifier = Modifier.size(56.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (dialedNumber.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .combinedClickable(
                                    role = Role.Button,
                                    onLongClickLabel = "Clear number",
                                    onLongClick = { dialedNumber = "" },
                                    onClick = { dialedNumber = dialedNumber.dropLast(1) }
                                )
                                .semantics {
                                    this.contentDescription = "Delete"
                                    this.role = Role.Button
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            LineIcon(
                                iconRes = R.drawable.ic_line_backspace,
                                contentDescription = "Backspace",
                                tint = ViceColors.SecondaryText,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Individual Dialpad Digit Button with responsive tap animation, bold numbers, and sub-letters.
 */
@Composable
private fun AppleKeypadDigitButton(
    key: KeypadKey,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val description = if (key.letters.isNotBlank()) "${key.digit}, ${key.letters}" else "${key.digit}"

    Box(
        modifier = modifier
            .size(78.dp)
            .clip(CircleShape)
            .background(ViceColors.PrimarySurface)
            .border(0.65.dp, ViceColors.SubtleOutline, CircleShape)
            .combinedClickable(
                role = Role.Button,
                onLongClick = if (key.digit in "01*#") onLongPress else null,
                onClick = onTap
            )
            .semantics {
                this.contentDescription = description
                this.role = Role.Button
            },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = key.digit.toString(),
                fontSize = 34.sp,
                fontWeight = FontWeight.Normal,
                color = ViceColors.PrimaryText,
                lineHeight = 36.sp
            )
            if (key.letters.isNotBlank()) {
                Text(
                    text = key.letters,
                    fontSize = 10.sp,
                    color = ViceColors.SecondaryText,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * T9 live search match chip for Keypad suggestions.
 */
@Composable
private fun T9MatchChip(
    match: T9MatchResult,
    onClick: () -> Unit,
    onDirectCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contact = match.contact
    val isPhoneMatch = match.matchType == T9MatchType.PHONE_NUMBER_MATCH

    val annotatedName = buildAnnotatedString {
        val name = contact.displayName
        if (!isPhoneMatch && match.highlightStart >= 0 && match.highlightLength > 0 && match.highlightStart + match.highlightLength <= name.length) {
            append(name.substring(0, match.highlightStart))
            withStyle(SpanStyle(color = ViceColors.SunsetPeach, fontWeight = FontWeight.Bold)) {
                append(name.substring(match.highlightStart, match.highlightStart + match.highlightLength))
            }
            append(name.substring(match.highlightStart + match.highlightLength))
        } else {
            append(name)
        }
    }

    val annotatedPhone = buildAnnotatedString {
        val phoneStr = match.matchedPhone.number
        if (isPhoneMatch && match.highlightStart >= 0 && match.highlightLength > 0 && match.highlightStart + match.highlightLength <= phoneStr.length) {
            append(phoneStr.substring(0, match.highlightStart))
            withStyle(SpanStyle(color = ViceColors.SunsetPeach, fontWeight = FontWeight.Bold)) {
                append(phoneStr.substring(match.highlightStart, match.highlightStart + match.highlightLength))
            }
            append(phoneStr.substring(match.highlightStart + match.highlightLength))
        } else {
            append(phoneStr)
        }
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ViceColors.PrimarySurface)
            .border(0.65.dp, ViceColors.SubtleOutline, RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(start = 8.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(ViceColors.TwilightViolet),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = contact.displayName.take(1).uppercase(),
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        Column {
            Text(
                text = annotatedName,
                fontSize = 13.sp,
                color = ViceColors.PrimaryText,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = annotatedPhone,
                fontSize = 11.sp,
                color = if (isPhoneMatch) ViceColors.PrimaryText else ViceColors.SecondaryText,
                maxLines = 1
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

                    IconButton(
                        onClick = onDirectCall,
                        modifier = Modifier.size(32.dp)
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_call_filled,
                            contentDescription = "Call ${contact.displayName}",
                            tint = ViceColors.AnswerCallGreen,
                            modifier = Modifier.size(16.dp)
                        )
                    }
    }
}

/**
 * Defensive dialer input sanitizer: strips tabs, newlines, zero-width characters,
 * converts international non-ASCII digits (Full-width, Arabic-Indic, Perso-Arabic, Devanagari, Bengali)
 * to standard digits, converts vanity letters to keypad digits (e.g. 1-800-FLOWERS -> 1-800-3569377),
 * and preserves USSD sequences (*#06#) and DTMF pauses (EC-176, EC-205, EC-206, EC-351..EC-375).
 */
internal fun sanitizeDialedInput(input: String): String = PhoneNumberSanitizer.sanitizePhoneNumber(input)

/**
 * Pure display formatter delegation for dialed telephone strings.
 */
internal fun formatDisplayNumber(dialedNumber: String, countryIso: String = "US"): String =
    PhoneNumberSanitizer.formatDisplayNumber(dialedNumber, countryIso)
