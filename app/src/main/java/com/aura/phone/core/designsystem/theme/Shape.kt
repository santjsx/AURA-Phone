package com.aura.phone.core.designsystem.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

val AuraShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

val CapsuleShape: Shape = CircleShape
val SuggestedCardShape: Shape = RoundedCornerShape(14.dp)
val CallerCardShape: Shape = RoundedCornerShape(20.dp)
val BottomSheetTopShape: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
val CallPanelTopShape: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
val CallControlShape: Shape = CircleShape

/**
 * Restrained grouped container radii: 14dp outer group corners, 4dp inner corners.
 */
fun segmentedItemShape(index: Int, count: Int): Shape {
    if (count <= 1) return RoundedCornerShape(14.dp)
    return when (index) {
        0 -> RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
        count - 1 -> RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 14.dp, bottomEnd = 14.dp)
        else -> RoundedCornerShape(4.dp)
    }
}
