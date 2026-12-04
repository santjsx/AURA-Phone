package com.aura.phone.core.designsystem.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.aura.phone.R
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.LocalAuraPalette
import com.aura.phone.core.designsystem.theme.LocalReducedMotion
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceGradients
import com.aura.phone.core.designsystem.theme.segmentedItemShape

@Composable
fun EditorialScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    applyStatusBarPadding: Boolean = true,
    trailingActionContent: @Composable () -> Unit = {},
    onOverflowClick: (() -> Unit)? = null
) {
    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .then(if (applyStatusBarPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = 16.dp)
            .padding(top = 6.dp, bottom = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                fontFamily = EditorialSerifFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 28.sp,
                lineHeight = 32.sp,
                letterSpacing = (-0.5).sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                trailingActionContent()
                if (onOverflowClick != null) {
                    val overflowInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .tactilePressScale(overflowInteraction, reducedMotion, pressedScale = 0.92f)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = overflowInteraction,
                                indication = null,
                                role = Role.Button,
                                onClickLabel = "More options",
                                onClick = onOverflowClick
                            )
                            .semantics { contentDescription = "More options" },
                        contentAlignment = Alignment.Center
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_more_vert,
                            contentDescription = null,
                            tint = palette.secondaryText,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SegmentedSectionLabel(
    title: String,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    val palette = LocalAuraPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontFamily = NeutralSansFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.5.sp,
            letterSpacing = 0.2.sp,
            color = palette.tertiaryText
        )
        trailing?.invoke()
    }
}

@Composable
fun SegmentedSurfaceGroup(
    modifier: Modifier = Modifier,
    gap: Dp = 1.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(gap),
        content = content
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SegmentedListItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    containerColor: Color = LocalAuraPalette.current.primarySurface,
    content: @Composable () -> Unit
) {
    val palette = LocalAuraPalette.current
    val shape = segmentedItemShape(index, count)

    val interactiveModifier = when {
        onLongClick != null -> {
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (pressed) palette.interactiveSurface else containerColor)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onLongClickLabel = onLongClickLabel,
                    onLongClick = onLongClick,
                    onClick = { onClick?.invoke() }
                )
        }
        onClick != null -> {
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (pressed) palette.interactiveSurface else containerColor)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
        }
        else -> {
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(containerColor)
        }
    }

    Box(modifier = interactiveModifier) {
        content()
    }
}

fun Modifier.safeNavigationAndImePadding(): Modifier = composed {
    this.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
}

/**
 * Establishes a Compose modal pointer boundary at this container.
 * Attaches a [PointerInputModifierNode] covering this modal bounds so Compose's sibling
 * hit-testing stops at this layer and never falls through empty/transparent areas to
 * background siblings, while observing [PointerEventPass.Final] without consuming events
 * so descendant LazyColumn/verticalScroll/pinch/click gestures work natively on every device.
 */
fun Modifier.modalTouchBoundary(enabled: Boolean = true): Modifier =
    if (!enabled) {
        this
    } else {
        this.pointerInput(Unit) {
            awaitEachGesture {
                do {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                } while (event.changes.any { it.pressed })
            }
        }
    }

/**
 * Isolates a covered background surface from both pointer dispatch and TalkBack focus
 * while a foreground modal screen or overlay is active.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.isolateBackgroundWhen(isolated: Boolean): Modifier =
    if (!isolated) {
        this
    } else {
        this
            .semantics { invisibleToUser() }
            .pointerInput(Unit) {
                awaitEachGesture {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            }
    }

fun Modifier.tactilePressScale(
    interactionSource: MutableInteractionSource,
    reducedMotion: Boolean = false,
    pressedScale: Float = 0.97f,
    durationMs: Int = 90
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) pressedScale else 1f,
        animationSpec = tween(durationMillis = if (reducedMotion) 1 else durationMs),
        label = "TactilePressScale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun MonochromeSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onSearch: (() -> Unit)? = null
) {
    val palette = LocalAuraPalette.current
    val searchShape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(searchShape)
            .background(palette.primarySurface)
            .then(
                if (query.isNotEmpty()) {
                    Modifier.border(0.75.dp, palette.characterPink.copy(alpha = 0.45f), searchShape)
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LineIcon(
            iconRes = R.drawable.ic_line_search,
            contentDescription = null,
            tint = if (query.isNotEmpty()) palette.characterPink else palette.tertiaryText,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    fontFamily = NeutralSansFamily,
                    fontSize = 15.sp,
                    color = palette.tertiaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            val fieldModifier = if (focusRequester != null) {
                Modifier.fillMaxWidth().focusRequester(focusRequester)
            } else {
                Modifier.fillMaxWidth()
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = NeutralSansFamily,
                    fontSize = 15.sp,
                    color = palette.primaryText
                ),
                cursorBrush = SolidColor(palette.accentPeach),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch?.invoke() }),
                modifier = fieldModifier
            )
        }
        if (query.isNotEmpty()) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { onQueryChange("") }
                    .semantics { contentDescription = "Clear search" },
                contentAlignment = Alignment.Center
            ) {
                LineIcon(
                    iconRes = R.drawable.ic_line_close,
                    contentDescription = null,
                    tint = palette.secondaryText,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

data class MonochromeMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val onClick: () -> Unit,
    @DrawableRes val iconRes: Int? = null
) {
    constructor(
        label: String,
        icon: ImageVector,
        onClick: () -> Unit
    ) : this(label = label, icon = icon, onClick = onClick, iconRes = null)

    constructor(
        label: String,
        @DrawableRes iconRes: Int,
        onClick: () -> Unit
    ) : this(label = label, icon = null, onClick = onClick, iconRes = iconRes)
}

@Composable
fun MonochromePopupMenu(
    expanded: Boolean,
    items: List<MonochromeMenuItem>,
    onDismiss: () -> Unit,
    offset: IntOffset = IntOffset(0, 12)
) {
    val transitionState = remember { MutableTransitionState(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    if (transitionState.targetState != expanded) {
        if (expanded) keyboard?.hide()
        transitionState.targetState = expanded
    }
    if (!transitionState.currentState && !transitionState.targetState) return

    val palette = LocalAuraPalette.current
    val reducedMotion = LocalReducedMotion.current

    Popup(
        alignment = Alignment.TopEnd,
        offset = offset,
        onDismissRequest = onDismiss,
        properties = PopupProperties(
            focusable = true,
            dismissOnBackPress = true,
            dismissOnClickOutside = true
        )
    ) {
        AnimatedVisibility(
            visibleState = transitionState,
            enter = if (reducedMotion) fadeIn(tween(1)) else {
                fadeIn(tween(140)) + scaleIn(
                    initialScale = 0.92f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(160)
                )
            },
            exit = if (reducedMotion) fadeOut(tween(1)) else {
                fadeOut(tween(110)) + scaleOut(
                    targetScale = 0.94f,
                    transformOrigin = TransformOrigin(1f, 0f),
                    animationSpec = tween(110)
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 196.dp, max = 264.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
                    .background(palette.secondarySurface)
                    .modalTouchBoundary()
                    .padding(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items.forEachIndexed { index, item ->
                    SegmentedListItem(
                        index = index,
                        count = items.size,
                        containerColor = palette.elevatedSurface,
                        onClick = {
                            onDismiss()
                            item.onClick()
                        }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.iconRes != null) {
                                LineIcon(
                                    iconRes = item.iconRes,
                                    contentDescription = null,
                                    tint = palette.primaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                            } else if (item.icon != null) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = palette.primaryText,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = item.label,
                                fontFamily = NeutralSansFamily,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Normal,
                                color = palette.primaryText,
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

/**
 * Shared editorial identity header for detail bottom sheets.
 */
@Composable
fun SheetDetailHeader(
    displayName: String,
    photoUri: String?,
    useDotMatrixAvatars: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    isFavorite: Boolean = false
) {
    val palette = LocalAuraPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ContactAvatar(
            displayName = displayName,
            photoUri = photoUri,
            size = 68.dp,
            useDotMatrix = useDotMatrixAvatars
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = displayName,
            fontFamily = EditorialSerifFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 26.sp,
            lineHeight = 31.sp,
            color = palette.primaryText,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (!subtitle.isNullOrBlank() || isFavorite) {
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontFamily = NeutralSansFamily,
                        fontSize = 13.sp,
                        color = palette.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (isFavorite) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_star_filled,
                        contentDescription = "Favorite",
                        tint = palette.accentPeach,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

/**
 * Restrained circular primary action button used across Contact Details and Call Details sheets.
 */
@Composable
fun SheetCircularAction(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = LocalAuraPalette.current.secondarySurface,
    contentColor: Color = LocalAuraPalette.current.primaryText,
    labelColor: Color = LocalAuraPalette.current.secondaryText
) {
    SheetCircularActionImpl(
        label = label,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
        labelColor = labelColor
    ) { fg ->
        LineIcon(
            iconRes = iconRes,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun SheetCircularAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = LocalAuraPalette.current.secondarySurface,
    contentColor: Color = LocalAuraPalette.current.primaryText,
    labelColor: Color = LocalAuraPalette.current.secondaryText
) {
    SheetCircularActionImpl(
        label = label,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        containerColor = containerColor,
        contentColor = contentColor,
        labelColor = labelColor
    ) { fg ->
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun SheetCircularActionImpl(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = LocalAuraPalette.current.secondarySurface,
    contentColor: Color = LocalAuraPalette.current.primaryText,
    labelColor: Color = LocalAuraPalette.current.secondaryText,
    iconContent: @Composable (Color) -> Unit
) {
    val palette = LocalAuraPalette.current
    val resolvedBg = if (enabled) containerColor else palette.primarySurface
    val resolvedIconFg = if (enabled) contentColor else palette.tertiaryText.copy(alpha = 0.45f)
    val resolvedLabelFg = if (enabled) labelColor else palette.tertiaryText.copy(alpha = 0.5f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(resolvedBg),
            contentAlignment = Alignment.Center
        ) {
            iconContent(resolvedIconFg)
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = label,
            fontFamily = NeutralSansFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = resolvedLabelFg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SheetHairlineDivider(
    startIndent: Dp = 50.dp,
    endIndent: Dp = 14.dp
) {
    val palette = LocalAuraPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startIndent, end = endIndent)
            .height(0.5.dp)
            .background(palette.subtleOutline)
    )
}

@Composable
fun SheetGroupedSurface(
    modifier: Modifier = Modifier,
    containerColor: Color = LocalAuraPalette.current.primarySurface,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor),
        content = content
    )
}

@Composable
fun SheetActionRow(
    @DrawableRes iconRes: Int,
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    showChevron: Boolean = false,
    iconTint: Color = LocalAuraPalette.current.secondaryText,
    labelColor: Color = LocalAuraPalette.current.primaryText,
    showDividerAfter: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    SheetActionRowImpl(
        label = label,
        modifier = modifier,
        subtitle = subtitle,
        trailingText = trailingText,
        showChevron = showChevron,
        labelColor = labelColor,
        showDividerAfter = showDividerAfter,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        onClick = onClick
    ) {
        LineIcon(
            iconRes = iconRes,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
fun SheetActionRow(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    showChevron: Boolean = false,
    iconTint: Color = LocalAuraPalette.current.secondaryText,
    labelColor: Color = LocalAuraPalette.current.primaryText,
    showDividerAfter: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    SheetActionRowImpl(
        label = label,
        modifier = modifier,
        subtitle = subtitle,
        trailingText = trailingText,
        showChevron = showChevron,
        labelColor = labelColor,
        showDividerAfter = showDividerAfter,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        onClick = onClick
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(19.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SheetActionRowImpl(
    label: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingText: String? = null,
    showChevron: Boolean = false,
    labelColor: Color = LocalAuraPalette.current.primaryText,
    showDividerAfter: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    onClick: (() -> Unit)? = null,
    iconContent: @Composable () -> Unit
) {
    val palette = LocalAuraPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val clickMod = when {
        onLongClick != null -> Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            onLongClickLabel = onLongClickLabel,
            onLongClick = onLongClick,
            onClick = { onClick?.invoke() }
        )
        onClick != null -> Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick
        )
        else -> Modifier
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .background(if (pressed) palette.interactiveSurface else Color.Transparent)
                .then(clickMod)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            iconContent()
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontFamily = NeutralSansFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    color = labelColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        fontFamily = NeutralSansFamily,
                        fontSize = 12.5.sp,
                        color = palette.secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (!trailingText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = trailingText,
                    fontFamily = NeutralSansFamily,
                    fontSize = 13.sp,
                    color = palette.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showChevron) {
                Spacer(modifier = Modifier.width(6.dp))
                LineIcon(
                    iconRes = R.drawable.ic_line_chevron_right,
                    contentDescription = null,
                    tint = palette.tertiaryText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        if (showDividerAfter) {
            SheetHairlineDivider()
        }
    }
}
