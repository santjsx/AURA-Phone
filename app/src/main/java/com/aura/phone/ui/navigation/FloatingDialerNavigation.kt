package com.aura.phone.ui.navigation

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.DotGridKeypadIcon
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.tactilePressScale
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.LocalReducedMotion
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.designsystem.theme.ViceGradients

enum class MainDestination(val label: String) {
    RECENTS("Recent"),
    CONTACTS("Contacts")
}

internal enum class MainBackResolution {
    CLOSE_POSTER_STUDIO,
    CLOSE_SETTINGS,
    CLOSE_SPAM_SHIELD,
    CLOSE_REMINDERS,
    CLOSE_SEARCH,
    CLOSE_DIALPAD,
    NAVIGATE_TO_RECENTS,
    PROMPT_EXIT_APP,
    EXIT_APP
}

internal fun resolveMainBackAction(
    showPosterStudio: Boolean,
    showSettingsScreen: Boolean,
    showSpamShield: Boolean,
    showRemindersSheet: Boolean,
    showSearchScreen: Boolean,
    showDialpad: Boolean,
    currentDestination: MainDestination,
    nowMillis: Long,
    lastExitBackMillis: Long,
    exitConfirmWindowMillis: Long = 2000L
): MainBackResolution = when {
    showPosterStudio -> MainBackResolution.CLOSE_POSTER_STUDIO
    showSettingsScreen -> MainBackResolution.CLOSE_SETTINGS
    showSpamShield -> MainBackResolution.CLOSE_SPAM_SHIELD
    showRemindersSheet -> MainBackResolution.CLOSE_REMINDERS
    showSearchScreen -> MainBackResolution.CLOSE_SEARCH
    showDialpad -> MainBackResolution.CLOSE_DIALPAD
    currentDestination != MainDestination.RECENTS -> MainBackResolution.NAVIGATE_TO_RECENTS
    lastExitBackMillis > 0L && (nowMillis - lastExitBackMillis) in 0L..exitConfirmWindowMillis ->
        MainBackResolution.EXIT_APP
    else -> MainBackResolution.PROMPT_EXIT_APP
}

/**
 * Registers Android 14+ predictive back handling and returns a [Modifier] that interactively scales
 * and translates the screen under gesture-navigation back swipes while executing [onBack] cleanly
 * on gesture completion or 3-button Back presses.
 */
@Composable
fun rememberPredictiveBackModifier(
    enabled: Boolean = true,
    onBack: () -> Unit
): Modifier {
    val reducedMotion = LocalReducedMotion.current
    var dragProgress by remember { mutableFloatStateOf(0f) }

    PredictiveBackHandler(enabled = enabled) { progress ->
        try {
            progress.collect { event ->
                dragProgress = event.progress
            }
            dragProgress = 0f
            onBack()
        } catch (e: CancellationException) {
            dragProgress = 0f
            throw e
        }
    }

    return Modifier.graphicsLayer {
        if (!reducedMotion && dragProgress > 0f) {
            val p = dragProgress.coerceIn(0f, 1f)
            val s = 1f - p * 0.055f
            scaleX = s
            scaleY = s
            translationX = size.width * p * 0.14f
        }
    }
}

@Composable
fun FloatingDialerNavigation(
    selectedDestination: MainDestination,
    hapticEnabled: Boolean = true,
    onSelectDestination: (MainDestination) -> Unit,
    onOpenDialpad: () -> Unit,
    onOpenSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    val haptic = LocalHapticFeedback.current
    val bottomBackdrop = remember(palette.callBackground) {
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.45f to palette.callBackground.copy(alpha = 0.68f),
            1.0f to palette.callBackground.copy(alpha = 0.96f)
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(bottomBackdrop)
    ) {
        // Unified lightweight floating bar: Dialpad | Recent / Contacts | Search (zero borders)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .height(54.dp)
                .clip(CircleShape)
                .background(palette.floatingNav)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .testTag("floating_nav_bar"),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Dialpad trigger
            val dialpadInteraction = remember { MutableInteractionSource() }
            val dialpadPressed by dialpadInteraction.collectIsPressedAsState()
            val dialpadBg by animateColorAsState(
                targetValue = if (dialpadPressed) palette.interactiveSurface else Color.Transparent,
                animationSpec = tween(if (reducedMotion) 1 else 90),
                label = "DialpadNavBg"
            )
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .testTag("nav_dialpad_fab")
                    .tactilePressScale(dialpadInteraction, reducedMotion, pressedScale = 0.94f, durationMs = 80)
                    .clip(CircleShape)
                    .background(dialpadBg)
                    .clickable(
                        interactionSource = dialpadInteraction,
                        indication = null,
                        onClick = {
                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenDialpad()
                        }
                    )
                    .semantics {
                        contentDescription = "Open dialpad"
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center
            ) {
                DotGridKeypadIcon(color = palette.primaryText, size = 19.dp)
            }

            // Center destinations: Recent & Contacts
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MainDestination.entries.forEach { dest ->
                    val isSelected = dest == selectedDestination
                    val tabInteraction = remember { MutableInteractionSource() }
                    val pressed by tabInteraction.collectIsPressedAsState()

                    val capsuleColor by animateColorAsState(
                        targetValue = when {
                            isSelected -> palette.selectedNav
                            pressed -> palette.interactiveSurface.copy(alpha = 0.55f)
                            else -> Color.Transparent
                        },
                        animationSpec = tween(if (reducedMotion) 1 else 140),
                        label = "NavCapsuleColor"
                    )
                    val contentTint by animateColorAsState(
                        targetValue = if (isSelected) palette.selectedNavText else palette.tertiaryText,
                        animationSpec = tween(if (reducedMotion) 1 else 140),
                        label = "NavContentTint"
                    )
                    val iconRes = when (dest) {
                        MainDestination.RECENTS -> if (isSelected) R.drawable.ic_line_recent_selected else R.drawable.ic_line_recent
                        MainDestination.CONTACTS -> if (isSelected) R.drawable.ic_line_contacts_selected else R.drawable.ic_line_contacts
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .tactilePressScale(tabInteraction, reducedMotion, pressedScale = 0.97f)
                            .clip(CircleShape)
                            .background(capsuleColor)
                            .clickable(
                                interactionSource = tabInteraction,
                                indication = null,
                                onClick = {
                                    if (!isSelected) {
                                        if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSelectDestination(dest)
                                    }
                                }
                            )
                            .semantics {
                                selected = isSelected
                                role = Role.Tab
                                contentDescription = dest.label
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            LineIcon(
                                iconRes = iconRes,
                                contentDescription = null,
                                tint = if (isSelected) palette.characterPink else contentTint,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = dest.label,
                                fontFamily = NeutralSansFamily,
                                fontSize = 13.5.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = contentTint,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Search trigger
            val searchInteraction = remember { MutableInteractionSource() }
            val searchPressed by searchInteraction.collectIsPressedAsState()
            val searchBg by animateColorAsState(
                targetValue = if (searchPressed) palette.interactiveSurface else Color.Transparent,
                animationSpec = tween(if (reducedMotion) 1 else 90),
                label = "SearchNavBg"
            )
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .testTag("nav_search_fab")
                    .tactilePressScale(searchInteraction, reducedMotion, pressedScale = 0.94f, durationMs = 80)
                    .clip(CircleShape)
                    .background(searchBg)
                    .clickable(
                        interactionSource = searchInteraction,
                        indication = null,
                        onClick = {
                            if (hapticEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenSearch()
                        }
                    )
                    .semantics {
                        contentDescription = "Search contacts and numbers"
                        role = Role.Button
                    },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_search,
                    contentDescription = null,
                    tint = palette.secondaryText,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}
