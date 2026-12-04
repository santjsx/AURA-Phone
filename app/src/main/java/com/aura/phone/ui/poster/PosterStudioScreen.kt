package com.aura.phone.ui.poster

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.annotation.DrawableRes
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.CallActionDock
import com.aura.phone.core.designsystem.components.EndCallButton
import com.aura.phone.core.designsystem.components.IncomingCallDock
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.components.PosterSurface
import com.aura.phone.core.designsystem.components.modalTouchBoundary
import com.aura.phone.core.designsystem.components.prewarmPosterImage
import com.aura.phone.core.designsystem.theme.EditorialSerifFamily
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.model.AudioRoute
import com.aura.phone.core.poster.PhotoFrame
import com.aura.phone.core.poster.PosterRepository
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.PosterBackground
import java.util.UUID

private enum class Tool(@DrawableRes val iconRes: Int) {
    Photo(R.drawable.ic_line_photo),
    Background(R.drawable.ic_line_contact_poster),
    Text(R.drawable.ic_line_text),
    Layout(R.drawable.ic_line_layout),
    Adjust(R.drawable.ic_line_adjust)
}

private enum class LivePreviewCallMode(val label: String) {
    INCOMING("Incoming"),
    OUTGOING("Outgoing"),
    ONGOING("Ongoing")
}

private val desk = ViceColors.MidnightInk
internal val studioInk = ViceColors.PrimaryText
internal val studioAccent = ViceColors.SunsetPeach

@Composable
fun PosterStudioScreen(
    posterRepository: PosterRepository,
    initialPoster: ContactPoster? = null,
    contactLookupKey: String? = null,
    contactName: String = "Default poster",
    contactId: Long? = null,
    contactLookupUri: String? = null,
    contactNumbers: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onSaved: () -> Unit
) {
    val session = rememberSaveable(contactLookupKey, contactId) { UUID.randomUUID().toString() }
    val vm: PosterStudioViewModel = viewModel(key = session)
    val state by vm.state.collectAsStateWithLifecycle()

    LaunchedEffect(session, contactLookupKey, contactId, contactLookupUri, contactNumbers) {
        vm.open(
            session = session,
            repo = posterRepository,
            key = contactLookupKey,
            initial = initialPoster,
            contactId = contactId,
            contactLookupUri = contactLookupUri,
            associatedNumbers = contactNumbers
        )
    }

    var tool by rememberSaveable(session) { mutableStateOf<Tool?>(null) }
    var preview by rememberSaveable(session) { mutableStateOf(false) }
    var previewMode by rememberSaveable(session) { mutableStateOf(LivePreviewCallMode.INCOMING) }
    var saving by rememberSaveable(session) { mutableStateOf(false) }
    var reset by rememberSaveable(session) { mutableStateOf(false) }
    var showDiscardPrompt by rememberSaveable(session) { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(vm::importPhoto)
    }

    val studioContext = LocalContext.current
    LaunchedEffect(session, state.finished) {
        if (state.session == session && state.finished) {
            if (saving) {
                prewarmPosterImage(studioContext, state.baseline)
                onSaved()
            } else {
                onDismiss()
            }
        }
    }

    val requestExit: () -> Unit = {
        when {
            state.busy -> Unit
            preview -> preview = false
            tool != null -> tool = null
            state.hasUnsavedChanges -> showDiscardPrompt = true
            else -> {
                saving = false
                vm.close(save = false)
            }
        }
    }

    BackHandler(onBack = requestExit)

    val poster = state.draft
    if (state.session != session || poster == null) {
        Box(
            Modifier
                .fillMaxSize()
                .background(desk)
                .modalTouchBoundary(),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = ViceColors.Orchid)
        }
        return
    }

    val photo = poster.background as? PosterBackground.Photo
    var sourceSize by remember(photo?.localFilePath) { mutableStateOf(IntSize.Zero) }
    val allowPhotoGestures = (tool == Tool.Photo || tool == Tool.Background || tool == Tool.Adjust || tool == null) &&
        photo != null && !preview
    val artworkGesture = if (allowPhotoGestures) {
        Modifier.pointerInput(photo?.localFilePath) {
            awaitEachGesture {
                awaitFirstDown()
                do {
                    val event = awaitPointerEvent()
                    val draft = vm.state.value.draft ?: break
                    val bg = draft.background as? PosterBackground.Photo ?: break
                    val pan = event.calculatePan()
                    val zoom = event.calculateZoom()
                    val spin = event.calculateRotation()
                    if (pan.getDistance() > 0 || zoom != 1f || spin != 0f) {
                        if (sourceSize.width <= 0 || sourceSize.height <= 0) continue
                        val frame = PhotoFrame.fit(
                            size.width.toFloat(),
                            size.height.toFloat(),
                            sourceSize.width.toFloat(),
                            sourceSize.height.toFloat(),
                            bg.scale,
                            bg.rotation
                        )
                        val (x, y) = frame.pan(bg.focalX ?: 0.5f, bg.focalY ?: 0.5f, pan.x, pan.y)
                        val next = bg.copy(
                            scale = (bg.scale * zoom).coerceIn(1f, 4f),
                            rotation = ((bg.rotation + spin + 540f) % 360f) - 180f,
                            focalX = x,
                            focalY = y
                        )
                        vm.edit(draft.copy(background = next, presetId = "custom"), true)
                        event.changes.forEach { it.consume() }
                    }
                } while (event.changes.any { it.pressed })
                vm.finishGesture()
            }
        }
    } else Modifier

    if (preview) {
        // Full-Screen Live Call Preview (isolated from real Telecom operations)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(desk)
                .modalTouchBoundary()
        ) {
            PosterSurface(
                poster = poster,
                name = if (contactLookupKey == null) "Caller name" else contactName,
                onPhotoSize = { sourceSize = it },
                status = { captionInk ->
                    val statusText = when (previewMode) {
                        LivePreviewCallMode.INCOMING -> "Incoming call"
                        LivePreviewCallMode.OUTGOING -> "Calling…"
                        LivePreviewCallMode.ONGOING -> "00:24 · On call"
                    }
                    Text(
                        text = statusText,
                        fontFamily = NeutralSansFamily,
                        color = captionInk,
                        fontSize = 14.sp
                    )
                }
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics { }
                        .testTag("poster_live_preview_controls")
                ) {
                    when (previewMode) {
                        LivePreviewCallMode.INCOMING -> {
                            IncomingCallDock({}, {}, Modifier.padding(24.dp))
                        }
                        LivePreviewCallMode.OUTGOING, LivePreviewCallMode.ONGOING -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CallActionDock(false, false, AudioRoute.EARPIECE, {}, {}, {}, {})
                                EndCallButton({}, Modifier.padding(top = 8.dp, bottom = 14.dp))
                            }
                        }
                    }
                    Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { } })
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(ViceColors.MidnightInk.copy(alpha = 0.84f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { preview = false },
                    modifier = Modifier.size(44.dp)
                ) {
                    LineIcon(
                        iconRes = R.drawable.ic_line_close,
                        contentDescription = "Close preview",
                        tint = studioInk
                    )
                }
                Spacer(Modifier.weight(1f))
                LivePreviewCallMode.entries.forEach { mode ->
                    StudioChoice(mode.label, previewMode == mode) { previewMode = mode }
                }
            }
        }
    } else {
        // 3-Region Workspace: Top Toolbar -> Proportional Poster Preview -> Dock & Contextual Controls
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(desk)
                .modalTouchBoundary()
        ) {
            val panelHeight = (maxHeight * 0.36f).coerceIn(220.dp, 320.dp)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // 1. Minimal Top Toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = requestExit,
                        enabled = !state.busy,
                        modifier = Modifier.size(44.dp)
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_close,
                            contentDescription = "Discard edits",
                            tint = studioInk
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = if (contactLookupKey == null) "Default poster" else "Contact poster",
                            fontFamily = EditorialSerifFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 16.5.sp,
                            color = studioInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (contactLookupKey != null) {
                            Text(
                                text = contactName,
                                fontFamily = NeutralSansFamily,
                                fontSize = 11.5.sp,
                                color = ViceColors.SecondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(CircleShape)
                            .background(ViceColors.PrimarySurface)
                            .clickable(enabled = !state.busy, role = Role.Button) { preview = true }
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Preview",
                            fontFamily = NeutralSansFamily,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = studioInk
                        )
                    }

                    IconButton(
                        onClick = vm::undo,
                        enabled = state.canUndo && !state.busy,
                        modifier = Modifier.size(38.dp)
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_undo,
                            contentDescription = "Undo",
                            tint = studioInk.copy(alpha = if (state.canUndo) 1f else 0.30f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = vm::redo,
                        enabled = state.canRedo && !state.busy,
                        modifier = Modifier.size(38.dp)
                    ) {
                        LineIcon(
                            iconRes = R.drawable.ic_line_redo,
                            contentDescription = "Redo",
                            tint = studioInk.copy(alpha = if (state.canRedo) 1f else 0.30f),
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .clip(CircleShape)
                            .background(
                                if (state.hasUnsavedChanges) studioAccent else ViceColors.PrimarySurface
                            )
                            .clickable(enabled = !state.busy, role = Role.Button) {
                                saving = true
                                vm.close(save = true)
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Save",
                            fontFamily = NeutralSansFamily,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.hasUnsavedChanges) ViceColors.MidnightInk else studioInk
                        )
                    }
                }

                // 2. Proportional Poster Preview Frame (fixed 9:19 virtual phone bounds scaled uniformly to avoid text wrap or crop drift)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val aspect = 9f / 19f
                    val baseW = maxWidth
                    val baseH = baseW / aspect
                    val frameH = minOf(maxHeight, maxWidth / aspect)
                    val frameW = frameH * aspect
                    val previewScale = (frameH / baseH).coerceIn(0.25f, 1f)
                    Box(
                        modifier = Modifier
                            .size(width = frameW, height = frameH)
                            .clip(RoundedCornerShape(24.dp))
                            .border(0.75.dp, ViceColors.SubtleOutline, RoundedCornerShape(24.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .requiredSize(width = baseW, height = baseH)
                                .graphicsLayer {
                                    scaleX = previewScale
                                    scaleY = previewScale
                                }
                        ) {
                            PosterSurface(
                                poster = poster,
                                name = if (contactLookupKey == null) "Caller name" else contactName,
                                artworkModifier = artworkGesture,
                                applySystemBarsPadding = false,
                                onPhotoSize = { sourceSize = it },
                                onSelectName = { tool = Tool.Text },
                                onMoveName = { x, y ->
                                    vm.state.value.draft?.let {
                                        vm.edit(
                                            it.copy(
                                                nameX = (it.nameX + x).coerceIn(0f, 1f),
                                                nameY = (it.nameY + y).coerceIn(0f, 1f)
                                            ),
                                            true
                                        )
                                    }
                                },
                                onMoveFinished = vm::finishGesture,
                                status = { captionInk ->
                                    Text(
                                        text = if (contactLookupKey == null) "Default poster" else "Incoming call",
                                        fontFamily = NeutralSansFamily,
                                        color = captionInk,
                                        fontSize = 13.5.sp
                                    )
                                }
                            ) {}
                        }
                    }
                }

                // 3. Dock & Contextual Editing Panel
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(ViceColors.DeepAubergine)
                        .navigationBarsPadding()
                ) {
                    AnimatedVisibility(
                        visible = state.error != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        state.error?.let { msg ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ViceColors.PrimarySurface)
                                    .clickable(role = Role.Button) { vm.dismissError() }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = msg,
                                    fontFamily = NeutralSansFamily,
                                    fontSize = 12.5.sp,
                                    color = ViceColors.EndCallRed,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                LineIcon(
                                    iconRes = R.drawable.ic_line_close,
                                    contentDescription = "Dismiss error",
                                    tint = ViceColors.SecondaryText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = tool != null,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        tool?.let { selected ->
                            AnimatedContent(
                                targetState = selected,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                label = "StudioToolPanel"
                            ) { currentTool ->
                                key(currentTool) {
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = panelHeight)
                                            .verticalScroll(rememberScrollState())
                                            .padding(horizontal = 18.dp, vertical = 12.dp)
                                    ) {
                                        when (currentTool) {
                                            Tool.Photo -> PhotoTools(poster, vm) {
                                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            }
                                            Tool.Background -> BackgroundTools(poster, vm) {
                                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            }
                                            Tool.Text -> TextTools(poster, vm)
                                            Tool.Layout -> {
                                                LayoutTools(poster, vm)
                                                if (contactLookupKey != null || contactId != null) {
                                                    Spacer(Modifier.height(6.dp))
                                                    StudioChoice("Use default poster", false) { reset = true }
                                                }
                                            }
                                            Tool.Adjust -> AdjustTools(poster, vm) {
                                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Tool.entries.forEach { item ->
                            StudioDockToolItem(
                                label = item.name,
                                iconRes = item.iconRes,
                                selected = tool == item,
                                onClick = { tool = if (tool == item) null else item },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (state.busy) {
                LinearProgressIndicator(
                    color = studioAccent,
                    trackColor = ViceColors.DeepAubergine,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .fillMaxWidth()
                )
            }
        }
    }

    if (reset) {
        AlertDialog(
            onDismissRequest = { reset = false },
            containerColor = ViceColors.DeepAubergine,
            title = { Text("Use the default poster?", color = ViceColors.PrimaryText, fontFamily = EditorialSerifFamily) },
            text = { Text("This removes the saved poster for $contactName.", color = ViceColors.SecondaryText, fontFamily = NeutralSansFamily) },
            confirmButton = {
                TextButton({
                    reset = false
                    saving = true
                    vm.close(save = true, inheritDefault = true)
                }) {
                    Text("Use default", color = studioAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton({ reset = false }) {
                    Text("Cancel", color = ViceColors.SecondaryText)
                }
            }
        )
    }

    if (showDiscardPrompt) {
        AlertDialog(
            onDismissRequest = { showDiscardPrompt = false },
            containerColor = ViceColors.DeepAubergine,
            title = { Text("Save changes to poster?", color = ViceColors.PrimaryText, fontFamily = EditorialSerifFamily) },
            text = { Text("Your poster edits for $contactName haven't been saved yet.", color = ViceColors.SecondaryText, fontFamily = NeutralSansFamily) },
            confirmButton = {
                TextButton({
                    showDiscardPrompt = false
                    saving = true
                    vm.close(save = true)
                }) {
                    Text("Save", color = studioAccent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({
                        showDiscardPrompt = false
                        saving = false
                        vm.close(save = false)
                    }) {
                        Text("Discard", color = ViceColors.EndCallRed)
                    }
                    TextButton({ showDiscardPrompt = false }) {
                        Text("Keep editing", color = ViceColors.SecondaryText)
                    }
                }
            }
        )
    }
}

@Composable
private fun StudioDockToolItem(
    label: String,
    @DrawableRes iconRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) ViceColors.InteractiveSurface else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .semantics {
                stateDescription = if (selected) "Selected" else "Not selected"
            }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LineIcon(
            iconRes = iconRes,
            contentDescription = null,
            tint = if (selected) studioAccent else ViceColors.SecondaryText,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            fontFamily = NeutralSansFamily,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) studioAccent else studioInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun StudioChoice(label: String, selected: Boolean, action: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ViceColors.InteractiveSurface else Color.Transparent)
            .selectable(selected, role = Role.RadioButton, onClick = action)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (selected) studioAccent else studioInk,
            fontFamily = NeutralSansFamily,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 12.5.sp,
            maxLines = 1
        )
    }
}
