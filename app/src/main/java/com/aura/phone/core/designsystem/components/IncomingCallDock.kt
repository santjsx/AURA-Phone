package com.aura.phone.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aura.phone.R
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceColors

/**
 * Incoming Call Action Dock: Two accessible 72dp buttons for Answer (Green) and Decline (Red).
 */
@Composable
fun IncomingCallDock(
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    modifier: Modifier = Modifier,
    isSimpleMode: Boolean = false
) {
    val buttonSize = if (isSimpleMode) 84.dp else 76.dp
    val iconSize = if (isSimpleMode) 40.dp else 36.dp
    var isActionTaken by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = if (isSimpleMode) 32.dp else 48.dp, vertical = 24.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Decline Button
        val declineDesc = stringResource(R.string.action_decline)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(buttonSize)
                    .clip(CircleShape)
                    .background(ViceColors.EndCallRed)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = Color.White),
                        onClick = {
                            if (!isActionTaken) {
                                isActionTaken = true
                                onDecline()
                            }
                        }
                    )
                    .semantics {
                        this.contentDescription = declineDesc
                        this.role = Role.Button
                    },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_call_end_filled,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(iconSize)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Decline",
                fontFamily = NeutralSansFamily,
                style = if (isSimpleMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                color = ViceColors.PrimaryText,
                fontWeight = if (isSimpleMode) FontWeight.Bold else FontWeight.Medium
            )
        }

        // Answer Button
        val answerDesc = stringResource(R.string.action_answer)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(buttonSize)
                    .clip(CircleShape)
                    .background(ViceColors.AnswerCallGreen)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(color = Color.White),
                        onClick = {
                            if (!isActionTaken) {
                                isActionTaken = true
                                onAnswer()
                            }
                        }
                    )
                    .semantics {
                        this.contentDescription = answerDesc
                        this.role = Role.Button
                    },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_call_filled,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(iconSize)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Answer",
                fontFamily = NeutralSansFamily,
                style = if (isSimpleMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                color = ViceColors.PrimaryText,
                fontWeight = if (isSimpleMode) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}
