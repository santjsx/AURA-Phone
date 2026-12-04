package com.aura.phone.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.model.AudioRoute

private data class CallAction(val label: String, val icon: Int, val enabled: Boolean, val click: () -> Unit,
    val selected: Boolean = false, val state: String? = null)

@Composable
fun CallActionDock(
    isMuted: Boolean,
    isOnHold: Boolean,
    audioRoute: AudioRoute,
    onMuteToggle: () -> Unit,
    onAudioRouteToggle: () -> Unit,
    onKeypadToggle: () -> Unit,
    onHoldToggle: () -> Unit,
    modifier: Modifier = Modifier,
    canHold: Boolean = true,
    canMute: Boolean = true,
    canUseKeypad: Boolean = true
) {
    val audioRes = when (audioRoute) {
        AudioRoute.BLUETOOTH -> R.drawable.ic_line_bluetooth
        AudioRoute.HEADSET -> R.drawable.ic_line_headset
        AudioRoute.EARPIECE, AudioRoute.STREAMING -> R.drawable.ic_line_earpiece
        AudioRoute.SPEAKER -> R.drawable.ic_line_speaker
    }
    val actions = listOf(
        CallAction(if (isMuted) "Unmute" else "Mute", if (isMuted) R.drawable.ic_line_mic_off else R.drawable.ic_line_mic,
            canMute, onMuteToggle, isMuted),
        CallAction(if (audioRoute == AudioRoute.EARPIECE) "Audio" else audioRoute.displayName,
            audioRes, true, onAudioRouteToggle, state = audioRoute.displayName),
        CallAction("Keypad", R.drawable.ic_line_keypad, canUseKeypad, onKeypadToggle),
        CallAction(if (isOnHold) "Resume" else "Hold", if (isOnHold) R.drawable.ic_line_resume else R.drawable.ic_line_hold,
            canHold, onHoldToggle, isOnHold)
    )
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        val perRow = if (maxWidth < 296.dp || LocalDensity.current.fontScale > 1.4f) 2 else 4
        Column {
            actions.chunked(perRow).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    group.forEach { action ->
                        val tint = when {
                            !action.enabled -> Color(0xFFABB1BA)
                            action.selected -> Color(0xFF8FEED5)
                            else -> Color.White
                        }
                        Column(Modifier.weight(1f).height(64.dp)
                            .clickable(enabled = action.enabled, role = Role.Button, onClick = action.click)
                            .semantics { action.state?.let { stateDescription = it } }.padding(horizontal = 4.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(painterResource(action.icon), null, tint = tint, modifier = Modifier.size(23.dp))
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = action.label,
                                color = tint,
                                fontSize = 12.sp,
                                lineHeight = 15.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(14.dp)
                                    .height(2.dp)
                                    .clip(CircleShape)
                                    .background(if (action.selected && action.enabled) tint else Color.Transparent)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EndCallButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.width(156.dp).height(50.dp).clip(CircleShape).background(Color(0xFFD6324B))
        .clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_line_call_end_filled), stringResource(R.string.action_end_call),
            tint = Color.White, modifier = Modifier.size(24.dp))
    }
}
