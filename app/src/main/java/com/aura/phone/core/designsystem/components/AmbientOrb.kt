package com.aura.phone.core.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aura.phone.core.model.CallState
import com.aura.phone.core.poster.model.PosterOrbConfig

/**
 * Ambient Orb: Obsolete visual element removed per user requirement for clean, minimal UI.
 */
@Composable
fun AmbientOrb(
    callState: CallState,
    isMuted: Boolean = false,
    orbConfig: PosterOrbConfig = PosterOrbConfig(),
    size: Dp = 180.dp,
    reducedMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    // Ambient Orb completely removed per user requirements for clean minimal design
}
