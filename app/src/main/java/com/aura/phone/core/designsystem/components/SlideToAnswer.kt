package com.aura.phone.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.designsystem.theme.ViceColors
import kotlin.math.roundToInt

internal fun reachedAnswerThreshold(distancePx: Float, travelPx: Float): Boolean =
    travelPx > 0f && distancePx >= travelPx * 0.72f

@Composable
fun SlideToAnswer(
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val currentAnswer by rememberUpdatedState(onAnswer)
    val direction = LocalLayoutDirection.current
    val answerLabel = stringResource(R.string.action_answer)
    val declineLabel = stringResource(R.string.action_decline)
    val buttonSize = 64.dp

    Row(
        modifier = modifier.fillMaxWidth()
            .clip(CircleShape)
            .background(ViceColors.DeepAubergine.copy(alpha = 0.94f))
            .border(0.85.dp, ViceColors.SubtleOutline, CircleShape)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BoxWithConstraints(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            val travelPx = with(androidx.compose.ui.platform.LocalDensity.current) { (maxWidth - buttonSize).toPx() }
            var offsetPx by remember(travelPx, direction) { mutableFloatStateOf(0f) }
            Text(
                text = stringResource(R.string.slide_to_answer),
                color = ViceColors.PrimaryText,
                fontSize = 15.sp,
                lineHeight = 18.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(start = buttonSize, end = 4.dp)
                    .alpha(1f - (offsetPx / travelPx.coerceAtLeast(1f)).coerceIn(0f, 1f))
                    .clearAndSetSemantics { }
            )
            Box(
                modifier = Modifier.offset { IntOffset(offsetPx.roundToInt(), 0) }
                    .size(buttonSize).clip(CircleShape).background(ViceColors.AnswerCallGreen)
                    .pointerInput(travelPx, direction) {
                        if (travelPx <= 0f) return@pointerInput
                        var answered = false
                        detectHorizontalDragGestures(
                            onDragStart = { answered = false },
                            onDragEnd = { offsetPx = 0f },
                            onDragCancel = { offsetPx = 0f },
                            onHorizontalDrag = { _, delta ->
                                val forward = if (direction == LayoutDirection.Rtl) -delta else delta
                                offsetPx = (offsetPx + forward).coerceIn(0f, travelPx)
                                if (!answered && reachedAnswerThreshold(offsetPx, travelPx)) {
                                    answered = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    currentAnswer()
                                }
                            }
                        )
                    }
                    .semantics {
                        role = Role.Button
                        contentDescription = answerLabel
                        onClick(label = answerLabel) { currentAnswer(); true }
                    },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(iconRes = R.drawable.ic_line_call_filled, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }

        Spacer(Modifier.padding(horizontal = 6.dp).width(1.dp).height(32.dp).background(ViceColors.SubtleOutline))
        Box(
            modifier = Modifier.size(buttonSize).clip(CircleShape).background(ViceColors.EndCallRed)
                .clickable(role = Role.Button, onClick = onDecline),
            contentAlignment = Alignment.Center
        ) {
            LineIcon(iconRes = R.drawable.ic_line_call_end_filled, contentDescription = declineLabel, tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}
