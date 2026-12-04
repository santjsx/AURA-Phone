package com.aura.phone.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.onClick
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceColors

data class KeypadKey(val digit: Char, val letters: String = "")

val DIALPAD_KEYS = listOf(
    listOf(KeypadKey('1', ""), KeypadKey('2', "ABC"), KeypadKey('3', "DEF")),
    listOf(KeypadKey('4', "GHI"), KeypadKey('5', "JKL"), KeypadKey('6', "MNO")),
    listOf(KeypadKey('7', "PQRS"), KeypadKey('8', "TUV"), KeypadKey('9', "WXYZ")),
    listOf(KeypadKey('*', ""), KeypadKey('0', "+"), KeypadKey('#', ""))
)

/**
 * In-call DTMF Dialpad Sheet for entering numbers into automated IVR systems.
 */
@Composable
fun DtmfDialpadSheet(
    onDigitPress: (Char) -> Unit,
    onDigitRelease: (Char) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dialedDigits by remember { mutableStateOf("") }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to ViceColors.DeepAubergine.copy(alpha = 0.84f),
                    1f to ViceColors.MidnightInk
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Sheet Header: Fixed 40dp row for Title, Scrollable Live Dialed Display, and Hide Button
        val digitScroll = rememberScrollState()
        androidx.compose.runtime.LaunchedEffect(dialedDigits) {
            if (dialedDigits.isNotEmpty()) digitScroll.scrollTo(digitScroll.maxValue)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Keypad",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = ViceColors.PrimaryText
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
                    .horizontalScroll(digitScroll),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = dialedDigits.ifBlank { " " },
                    maxLines = 1,
                    softWrap = false,
                    fontSize = 20.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (dialedDigits.isBlank()) Color.Transparent else ViceColors.SunsetPeach,
                    letterSpacing = 2.sp
                )
            }

            TextButton(onClick = onClose) {
                Text(
                    text = "Hide",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = ViceColors.SunsetPeach
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3x4 Grid of Apple-style Dialpad Buttons
        DIALPAD_KEYS.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                row.forEach { key ->
                    DtmfDialpadButton(
                        key = key,
                        onPress = {
                            dialedDigits = (dialedDigits + key.digit).takeLast(32)
                            onDigitPress(key.digit)
                        },
                        onRelease = { onDigitRelease(key.digit) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))


    }
}

@Composable
fun DtmfDialpadButton(
    key: KeypadKey,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val description = if (key.letters.isNotBlank()) "${key.digit}, ${key.letters}" else "${key.digit}"

    Box(
        modifier = modifier
            .size(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(key.digit) {
                detectTapGestures(
                    onPress = {
                        onPress()
                        try { tryAwaitRelease() } finally { onRelease() }
                    }
                )
            }
            .semantics {
                onClick { onPress(); onRelease(); true }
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
                fontFamily = EditorialSerifFamily,
                fontSize = 26.sp,
                fontWeight = FontWeight.Medium,
                color = ViceColors.PrimaryText,
                lineHeight = 28.sp
            )
            if (key.letters.isNotBlank()) {
                Text(
                    text = key.letters,
                    fontFamily = NeutralSansFamily,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    color = ViceColors.SecondaryText,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}
