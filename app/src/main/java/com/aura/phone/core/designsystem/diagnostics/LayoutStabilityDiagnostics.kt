package com.aura.phone.core.designsystem.diagnostics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import java.util.concurrent.ConcurrentHashMap

/**
 * Development-only layout stability diagnostics tracker (Requirement 22).
 * Records settled component bounds (x, y, width, height) before and after interactions
 * so automated tests and debug sessions can assert 0px unintended displacement.
 */
@Stable
data class LayoutBoundsSample(
    val componentId: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val frameTimeMillis: Long,
    val stateLabel: String,
    val interactionSource: String
)

data class LayoutDisplacementViolation(
    val componentId: String,
    val baseline: LayoutBoundsSample,
    val current: LayoutBoundsSample,
    val deltaX: Float,
    val deltaY: Float,
    val deltaWidth: Float,
    val deltaHeight: Float
)

object LayoutStabilityDiagnostics {
    @Volatile
    var isEnabled: Boolean = false

    private val baselineSamples = ConcurrentHashMap<String, LayoutBoundsSample>()
    private val latestSamples = ConcurrentHashMap<String, LayoutBoundsSample>()
    private val violations = java.util.concurrent.CopyOnWriteArrayList<LayoutDisplacementViolation>()

    fun reset() {
        baselineSamples.clear()
        latestSamples.clear()
        violations.clear()
    }

    fun captureBaseline(
        componentId: String,
        rect: Rect,
        stateLabel: String = "",
        interactionSource: String = "baseline"
    ) {
        if (!isEnabled) return
        val sample = LayoutBoundsSample(
            componentId = componentId,
            x = rect.left,
            y = rect.top,
            width = rect.width,
            height = rect.height,
            frameTimeMillis = System.currentTimeMillis(),
            stateLabel = stateLabel,
            interactionSource = interactionSource
        )
        baselineSamples[componentId] = sample
        latestSamples[componentId] = sample
    }

    fun recordAndVerify(
        componentId: String,
        rect: Rect,
        stateLabel: String = "",
        interactionSource: String = "update",
        tolerancePx: Float = 0.5f
    ) {
        if (!isEnabled) return
        val current = LayoutBoundsSample(
            componentId = componentId,
            x = rect.left,
            y = rect.top,
            width = rect.width,
            height = rect.height,
            frameTimeMillis = System.currentTimeMillis(),
            stateLabel = stateLabel,
            interactionSource = interactionSource
        )
        latestSamples[componentId] = current
        val base = baselineSamples.putIfAbsent(componentId, current) ?: return
        val dx = kotlin.math.abs(current.x - base.x)
        val dy = kotlin.math.abs(current.y - base.y)
        val dw = kotlin.math.abs(current.width - base.width)
        val dh = kotlin.math.abs(current.height - base.height)
        if (dx > tolerancePx || dy > tolerancePx || dw > tolerancePx || dh > tolerancePx) {
            violations.add(
                LayoutDisplacementViolation(
                    componentId = componentId,
                    baseline = base,
                    current = current,
                    deltaX = dx,
                    deltaY = dy,
                    deltaWidth = dw,
                    deltaHeight = dh
                )
            )
        }
    }

    fun getViolations(): List<LayoutDisplacementViolation> = violations.toList()

    fun getLatestBounds(componentId: String): LayoutBoundsSample? = latestSamples[componentId]
}

@Composable
fun Modifier.trackLayoutStability(
    componentId: String,
    stateLabel: String = "",
    interactionSource: String = "layout"
): Modifier {
    if (!LayoutStabilityDiagnostics.isEnabled) return this
    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) {
            LayoutStabilityDiagnostics.recordAndVerify(
                componentId = componentId,
                rect = coords.boundsInRoot(),
                stateLabel = stateLabel,
                interactionSource = interactionSource
            )
        }
    }
}
