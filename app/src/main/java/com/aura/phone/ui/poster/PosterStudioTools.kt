package com.aura.phone.ui.poster

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.annotation.DrawableRes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.phone.R
import com.aura.phone.core.designsystem.components.LineIcon
import com.aura.phone.core.designsystem.theme.NeutralSansFamily
import com.aura.phone.core.designsystem.theme.ViceColors
import com.aura.phone.core.poster.model.ContactPoster
import com.aura.phone.core.poster.model.FontCatalog
import com.aura.phone.core.poster.model.FontCategory
import com.aura.phone.core.poster.model.PosterBackground
import com.aura.phone.core.poster.model.PosterColorSwatch
import com.aura.phone.core.poster.model.PosterCuratedPalette
import com.aura.phone.core.poster.model.PosterPresets
import com.aura.phone.core.poster.model.PosterTypography
import com.aura.phone.core.poster.model.safeParseHexColor
import kotlin.math.roundToInt

@Composable
private fun Options(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun SegmentedChoiceBar(
    options: List<Pair<String, Boolean>>,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ViceColors.PrimarySurface)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        options.forEachIndexed { index, (label, selected) ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) ViceColors.InteractiveSurface else Color.Transparent)
                    .selectable(selected = selected, role = Role.RadioButton) { onSelect(index) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontFamily = NeutralSansFamily,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) studioAccent else studioInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ActionChipButton(
    label: String,
    @DrawableRes iconRes: Int? = null,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (highlighted) ViceColors.InteractiveSurface else ViceColors.PrimarySurface
    Row(
        modifier = Modifier
            .heightIn(min = 42.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (iconRes != null) {
            LineIcon(
                iconRes = iconRes,
                contentDescription = null,
                tint = if (highlighted) studioAccent else ViceColors.SecondaryText,
                modifier = Modifier.size(16.dp)
            )
        }
        Text(
            text = label,
            fontFamily = NeutralSansFamily,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            color = ViceColors.PrimaryText
        )
    }
}

/**
 * Refined slim 3dp track + circular thumb slider preserving full 44dp vertical touch target
 * and TalkBack adjustable progress semantics.
 */
@Composable
private fun Adjustment(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    finish: () -> Unit,
    change: (Float) -> Unit
) {
    val clamped = value.coerceIn(range)
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-5f)
    val fraction = ((clamped - range.start) / span).coerceIn(0f, 1f)
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }

    fun valueForX(x: Float): Float {
        val f = (x / trackWidthPx).coerceIn(0f, 1f)
        return (range.start + f * span).coerceIn(range)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontFamily = NeutralSansFamily,
                color = ViceColors.SecondaryText,
                fontSize = 12.5.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = display,
                style = TextStyle(
                    fontFamily = NeutralSansFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum"
                ),
                color = studioAccent,
                textAlign = TextAlign.End
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .semantics(mergeDescendants = true) {
                    contentDescription = label
                    stateDescription = display
                    progressBarRangeInfo = ProgressBarRangeInfo(clamped, range)
                    setProgress { target ->
                        change(target.coerceIn(range))
                        finish()
                        true
                    }
                }
                .pointerInput(range) {
                    detectTapGestures { offset ->
                        change(valueForX(offset.x))
                        finish()
                    }
                }
                .pointerInput(range) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            change(valueForX(offset.x))
                        },
                        onDragEnd = {
                            isDragging = false
                            finish()
                        },
                        onDragCancel = {
                            isDragging = false
                            finish()
                        }
                    ) { changeEvent, _ ->
                        changeEvent.consume()
                        change(valueForX(changeEvent.position.x))
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Inactive slim track
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(ViceColors.SubtleOutline)
            )
            // Active track fill
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceAtLeast(0.01f))
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(studioAccent.copy(alpha = 0.85f))
            )
            // Positioned circular thumb
            val thumbSize = if (isDragging) 16.dp else 13.dp
            val thumbPx = with(LocalDensity.current) { thumbSize.toPx() }
            val maxOffset = (trackWidthPx - thumbPx).roundToInt().coerceAtLeast(0)
            Box(
                modifier = Modifier
                    .offset { IntOffset((maxOffset * fraction).roundToInt().coerceIn(0, maxOffset), 0) }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(ViceColors.PrimaryText)
                    .border(1.5.dp, studioAccent, CircleShape)
            )
        }
    }
}

@Composable
private fun CuratedColorEditor(
    label: String,
    swatches: List<PosterColorSwatch>,
    currentHex: String,
    change: (String) -> Unit
) {
    var entry by remember(currentHex) { mutableStateOf(currentHex.removePrefix("#")) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontFamily = NeutralSansFamily,
                color = ViceColors.SecondaryText,
                fontSize = 12.5.sp
            )
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(ViceColors.PrimarySurface)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("#", color = ViceColors.MutedText, fontSize = 12.5.sp)
                BasicTextField(
                    value = entry,
                    onValueChange = { value ->
                        val digits = value.removePrefix("#").uppercase()
                        if (digits.length <= 6 && digits.all { it in "0123456789ABCDEF" }) {
                            entry = digits
                            if (digits.length == 6) change("#$digits")
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = studioInk,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum"
                    ),
                    cursorBrush = SolidColor(studioAccent),
                    modifier = Modifier
                        .width(62.dp)
                        .semantics { contentDescription = "$label hex" }
                )
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items(swatches, key = { it.hex }) { swatch ->
                val selected = swatch.hex.equals(currentHex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable(onClickLabel = "Use ${swatch.label}") { change(swatch.hex) }
                        .semantics {
                            contentDescription = "${swatch.label} ${swatch.hex}"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (selected) 30.dp else 24.dp)
                            .clip(CircleShape)
                            .then(
                                if (selected) {
                                    Modifier.border(2.dp, studioAccent, CircleShape).padding(3.dp)
                                } else Modifier
                            )
                            .clip(CircleShape)
                            .background(safeParseHexColor(swatch.hex, ViceColors.PrimaryText))
                    )
                }
            }
        }
    }
}

@Composable
internal fun PhotoTools(poster: ContactPoster, vm: PosterStudioViewModel, pick: () -> Unit) {
    val bg = poster.background as? PosterBackground.Photo
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Options {
            ActionChipButton(
                label = if (bg == null) "Choose photo" else "Replace photo",
                iconRes = R.drawable.ic_line_photo,
                highlighted = bg == null,
                onClick = pick
            )
            if (bg != null) {
                ActionChipButton(
                    label = "Rotate 90°",
                    iconRes = R.drawable.ic_line_rotate,
                    onClick = {
                        val nextRot = (((bg.rotation + 90f) + 540f) % 360f) - 180f
                        vm.edit(
                            poster.copy(
                                presetId = "custom",
                                background = bg.copy(
                                    rotation = nextRot,
                                    focalX = bg.focalX ?: 0.5f,
                                    focalY = bg.focalY ?: 0.5f
                                )
                            )
                        )
                    }
                )
                ActionChipButton(
                    label = "Reset crop",
                    iconRes = R.drawable.ic_line_reset,
                    onClick = {
                        vm.edit(
                            poster.copy(
                                presetId = "custom",
                                background = bg.copy(
                                    scale = 1f,
                                    rotation = 0f,
                                    panX = 0f,
                                    panY = 0f,
                                    focalX = 0.5f,
                                    focalY = 0.5f
                                )
                            )
                        )
                    }
                )
                ActionChipButton(
                    label = "Remove photo",
                    onClick = {
                        vm.edit(
                            poster.copy(
                                presetId = "vice_city",
                                background = PosterPresets.VICE_CITY.poster.background
                            )
                        )
                    }
                )
            }
        }

        if (bg == null) {
            Text(
                text = "Select a personal photograph to frame, pan, and zoom.",
                fontFamily = NeutralSansFamily,
                fontSize = 12.5.sp,
                color = ViceColors.SecondaryText
            )
        } else {
            fun framed(x: Float = bg.focalX ?: 0.5f, y: Float = bg.focalY ?: 0.5f) =
                bg.copy(focalX = x, focalY = y)
            Adjustment(
                label = "Zoom",
                value = bg.scale,
                range = 1f..4f,
                display = "%.1f×".format(bg.scale),
                finish = vm::finishGesture
            ) {
                vm.edit(poster.copy(presetId = "custom", background = framed().copy(scale = it)), true)
            }
            Adjustment(
                label = "Horizontal focus",
                value = bg.focalX ?: 0.5f,
                range = 0f..1f,
                display = percent(bg.focalX ?: 0.5f),
                finish = vm::finishGesture
            ) {
                vm.edit(poster.copy(presetId = "custom", background = framed(x = it)), true)
            }
            Adjustment(
                label = "Vertical focus",
                value = bg.focalY ?: 0.5f,
                range = 0f..1f,
                display = percent(bg.focalY ?: 0.5f),
                finish = vm::finishGesture
            ) {
                vm.edit(poster.copy(presetId = "custom", background = framed(y = it)), true)
            }
        }
    }
}

@Composable
internal fun BackgroundTools(poster: ContactPoster, vm: PosterStudioViewModel, pick: () -> Unit) {
    val bg = poster.background
    fun set(value: PosterBackground, continuous: Boolean = false) =
        vm.edit(poster.copy(background = value, presetId = "custom"), continuous)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SegmentedChoiceBar(
                modifier = Modifier.weight(1f),
                options = listOf(
                    "Solid" to (bg is PosterBackground.Monogram),
                    "Gradient" to (bg is PosterBackground.Gradient),
                    "Photo" to (bg is PosterBackground.Photo)
                ),
                onSelect = { idx ->
                    when (idx) {
                        0 -> if (bg !is PosterBackground.Monogram) set(PosterBackground.Monogram("#100D17"))
                        1 -> if (bg !is PosterBackground.Gradient) set(PosterBackground.Gradient("#291B49", "#161022", "#09090E"))
                        2 -> pick()
                    }
                }
            )
            Box(
                modifier = Modifier
                    .heightIn(min = 38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) {
                        vm.edit(
                            PosterPresets.VICE_CITY.poster.copy(
                                id = poster.id,
                                contactLookupKey = poster.contactLookupKey,
                                contactId = poster.contactId,
                                contactLookupUri = poster.contactLookupUri,
                                associatedNumbers = poster.associatedNumbers
                            )
                        )
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Reset",
                    fontFamily = NeutralSansFamily,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (poster.presetId == "vice_city") ViceColors.MutedText else studioAccent
                )
            }
        }

        when (bg) {
            is PosterBackground.Monogram -> {
                CuratedColorEditor(
                    label = "Colour",
                    swatches = PosterCuratedPalette.BACKGROUND_SWATCHES,
                    currentHex = bg.backgroundColorHex
                ) { set(bg.copy(backgroundColorHex = it)) }
            }
            is PosterBackground.Gradient -> {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(PosterCuratedPalette.GRADIENT_PAIRS, key = { it.first }) { (name, colors, _) ->
                        val top = safeParseHexColor(colors.first, ViceColors.DeepAubergine)
                        val mid = safeParseHexColor(colors.second, ViceColors.MidnightInk)
                        val bot = safeParseHexColor(colors.third, ViceColors.AmoledBlack)
                        val active = bg.topColorHex.equals(colors.first, true) &&
                            bg.midColorHex.equals(colors.second, true) &&
                            bg.bottomColorHex.equals(colors.third, true)
                        Column(
                            modifier = Modifier
                                .width(72.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(role = Role.RadioButton) {
                                    set(
                                        bg.copy(
                                            topColorHex = colors.first,
                                            midColorHex = colors.second,
                                            bottomColorHex = colors.third
                                        )
                                    )
                                }
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 44.dp, height = 46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Brush.verticalGradient(listOf(top, mid, bot)))
                                    .then(
                                        if (active) {
                                            Modifier.border(2.dp, studioAccent, RoundedCornerShape(10.dp))
                                        } else Modifier
                                    )
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = name,
                                fontFamily = NeutralSansFamily,
                                fontSize = 10.5.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (active) studioAccent else ViceColors.SecondaryText,
                                maxLines = 2,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
                var stop by rememberSaveable { mutableIntStateOf(0) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Position",
                        fontFamily = NeutralSansFamily,
                        fontSize = 11.5.sp,
                        color = ViceColors.MutedText
                    )
                    SegmentedChoiceBar(
                        options = listOf("Top" to (stop == 0), "Middle" to (stop == 1), "Bottom" to (stop == 2)),
                        onSelect = { stop = it }
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Direction",
                        fontFamily = NeutralSansFamily,
                        fontSize = 11.5.sp,
                        color = ViceColors.MutedText
                    )
                    SegmentedChoiceBar(
                        options = listOf("Vertical" to !bg.horizontal, "Horizontal" to bg.horizontal),
                        onSelect = { set(bg.copy(horizontal = it == 1)) }
                    )
                }
                CuratedColorEditor(
                    label = "Stop colour",
                    swatches = PosterCuratedPalette.BACKGROUND_SWATCHES,
                    currentHex = listOf(bg.topColorHex, bg.midColorHex, bg.bottomColorHex)[stop]
                ) {
                    set(
                        when (stop) {
                            0 -> bg.copy(topColorHex = it)
                            1 -> bg.copy(midColorHex = it)
                            else -> bg.copy(bottomColorHex = it)
                        }
                    )
                }
            }
            is PosterBackground.Photo -> {
                Options {
                    listOf("Original", "Noir", "Chrome", "Warm", "Cool", "Vintage").forEach { label ->
                        StudioChoice(label, bg.filterPreset.equals(label, ignoreCase = true)) {
                            set(bg.copy(filterPreset = label.uppercase()))
                        }
                    }
                }
                Adjustment(
                    label = "Overlay darkness",
                    value = bg.scrimAlpha,
                    range = 0f..0.85f,
                    display = percent(bg.scrimAlpha),
                    finish = vm::finishGesture
                ) { set(bg.copy(scrimAlpha = it), true) }
            }
        }
    }
}

@Composable
internal fun AdjustTools(poster: ContactPoster, vm: PosterStudioViewModel, pick: () -> Unit) {
    val bg = poster.background
    if (bg !is PosterBackground.Photo) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Fine image adjustments apply when a photo is selected.",
                fontFamily = NeutralSansFamily,
                fontSize = 12.5.sp,
                color = ViceColors.SecondaryText
            )
            ActionChipButton(
                label = "Choose photo",
                iconRes = R.drawable.ic_line_photo,
                highlighted = true,
                onClick = pick
            )
        }
        return
    }
    fun update(next: PosterBackground.Photo, continuous: Boolean = true) =
        vm.edit(poster.copy(presetId = "custom", background = next), continuous)

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            ActionChipButton(
                label = "Reset adjustments",
                iconRes = R.drawable.ic_line_reset,
                onClick = {
                    update(
                        bg.copy(
                            brightness = 0f,
                            contrast = 1f,
                            saturation = 1f,
                            scrimAlpha = 0.35f,
                            filterPreset = "ORIGINAL"
                        ),
                        continuous = false
                    )
                }
            )
        }
        Adjustment(
            label = "Brightness",
            value = bg.brightness,
            range = -0.35f..0.35f,
            display = "%+d%%".format((bg.brightness * 100).roundToInt()),
            finish = vm::finishGesture
        ) { update(bg.copy(brightness = it)) }
        Adjustment(
            label = "Contrast",
            value = bg.contrast,
            range = 0.7f..1.45f,
            display = "${(bg.contrast * 100).roundToInt()}%",
            finish = vm::finishGesture
        ) { update(bg.copy(contrast = it)) }
        Adjustment(
            label = "Saturation",
            value = bg.saturation,
            range = 0f..1.6f,
            display = "${(bg.saturation * 100).roundToInt()}%",
            finish = vm::finishGesture
        ) { update(bg.copy(saturation = it)) }
        Adjustment(
            label = "Overlay",
            value = bg.scrimAlpha,
            range = 0f..0.85f,
            display = percent(bg.scrimAlpha),
            finish = vm::finishGesture
        ) { update(bg.copy(scrimAlpha = it)) }
    }
}

@Composable
internal fun TextTools(poster: ContactPoster, vm: PosterStudioViewModel) {
    val t = poster.typography
    fun set(type: PosterTypography, continuous: Boolean = false) =
        vm.edit(poster.copy(typography = type, presetId = "custom"), continuous)

    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(FontCategory.ALL) }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ViceColors.PrimarySurface)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LineIcon(
                iconRes = R.drawable.ic_line_search,
                contentDescription = null,
                tint = ViceColors.MutedText,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text("Search typefaces", color = ViceColors.MutedText, fontSize = 13.5.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = studioInk, fontSize = 14.sp),
                    cursorBrush = SolidColor(studioAccent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Search typefaces" }
                )
            }
        }

        Options {
            FontCategory.entries.forEach { cat ->
                StudioChoice(cat.label, category == cat) { category = cat }
            }
        }

        val fonts = remember(query, category) {
            FontCatalog.FONTS.filter { font ->
                (category == FontCategory.ALL || font.category == category) &&
                    font.name.contains(query, ignoreCase = true)
            }
        }
        if (fonts.isEmpty()) {
            Text("No matching typefaces", color = ViceColors.SecondaryText, fontSize = 12.5.sp)
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(fonts, key = { it.name }) { font ->
                    val selected = font.name.equals(t.fontName, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .heightIn(min = 42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) ViceColors.InteractiveSurface else ViceColors.PrimarySurface)
                            .clickable(role = Role.RadioButton) {
                                set(
                                    t.copy(
                                        fontName = font.name,
                                        weight = font.defaultWeight,
                                        letterSpacingSp = font.defaultLetterSpacingSp
                                    )
                                )
                            }
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = font.name,
                            fontFamily = FontCatalog.getFontFamily(font.name),
                            fontSize = 14.5.sp,
                            color = if (selected) studioAccent else studioInk,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        CuratedColorEditor(
            label = "Colour",
            swatches = PosterCuratedPalette.INK_SWATCHES,
            currentHex = t.textColorHex
        ) { set(t.copy(textColorHex = it)) }

        Adjustment("Size", t.fontSizeSp, 20f..72f, "${t.fontSizeSp.roundToInt()} sp", vm::finishGesture) {
            set(t.copy(fontSizeSp = it), true)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button) { advancedExpanded = !advancedExpanded }
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Advanced typography",
                fontFamily = NeutralSansFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = ViceColors.SecondaryText
            )
            LineIcon(
                iconRes = R.drawable.ic_line_chevron_down,
                contentDescription = if (advancedExpanded) "Collapse advanced typography" else "Expand advanced typography",
                tint = ViceColors.MutedText,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(if (advancedExpanded) 180f else 0f)
            )
        }

        AnimatedVisibility(
            visible = advancedExpanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Adjustment("Weight", t.weight.toFloat(), 100f..900f, t.weight.toString(), vm::finishGesture) {
                    set(t.copy(weight = (it / 100).roundToInt() * 100), true)
                }
                Adjustment("Tracking", t.letterSpacingSp, -2f..8f, "%.1f sp".format(t.letterSpacingSp), vm::finishGesture) {
                    set(t.copy(letterSpacingSp = it), true)
                }
                Adjustment("Tilt", t.rotationDegrees, -45f..45f, "${t.rotationDegrees.roundToInt()}°", vm::finishGesture) {
                    set(t.copy(rotationDegrees = it), true)
                }
            }
        }
    }
}

private fun percent(value: Float) = "${(value * 100).roundToInt()}%"

@Composable
internal fun LayoutTools(poster: ContactPoster, vm: PosterStudioViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "Alignment",
            fontFamily = NeutralSansFamily,
            fontSize = 12.sp,
            color = ViceColors.MutedText
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple("Left", 0f, Alignment.CenterStart),
                Triple("Center", 0.5f, Alignment.Center),
                Triple("Right", 1f, Alignment.CenterEnd)
            ).forEach { (label, pos, boxAlign) ->
                val selected = kotlin.math.abs(poster.nameX - pos) < 0.04f
                LayoutThumbnailOption(
                    label = label,
                    selected = selected,
                    indicatorAlignment = boxAlign,
                    onClick = { vm.edit(poster.copy(nameX = pos)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Text(
            text = "Vertical position",
            fontFamily = NeutralSansFamily,
            fontSize = 12.sp,
            color = ViceColors.MutedText
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                Triple("Top", 0.16f, Alignment.TopCenter),
                Triple("Balanced", 0.42f, Alignment.Center),
                Triple("Lower", 0.72f, Alignment.BottomCenter)
            ).forEach { (label, pos, boxAlign) ->
                val selected = kotlin.math.abs(poster.nameY - pos) < 0.04f
                LayoutThumbnailOption(
                    label = label,
                    selected = selected,
                    indicatorAlignment = boxAlign,
                    onClick = { vm.edit(poster.copy(nameY = pos)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Adjustment("Across", poster.nameX, 0f..1f, percent(poster.nameX), vm::finishGesture) {
            vm.edit(poster.copy(nameX = it), true)
        }
        Adjustment("Down", poster.nameY, 0f..1f, percent(poster.nameY), vm::finishGesture) {
            vm.edit(poster.copy(nameY = it), true)
        }
        Adjustment("Text contrast", poster.contrastStrength, 0f..1f, percent(poster.contrastStrength), vm::finishGesture) {
            vm.edit(poster.copy(contrastStrength = it), true)
        }
    }
}

@Composable
private fun LayoutThumbnailOption(
    label: String,
    selected: Boolean,
    indicatorAlignment: Alignment,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ViceColors.InteractiveSurface else ViceColors.PrimarySurface)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 28.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(ViceColors.MidnightInk.copy(alpha = 0.65f))
                .padding(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(indicatorAlignment)
                    .size(width = 18.dp, height = 3.dp)
                    .clip(CircleShape)
                    .background(if (selected) studioAccent else ViceColors.SecondaryText)
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = label,
            fontFamily = NeutralSansFamily,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) studioAccent else studioInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
