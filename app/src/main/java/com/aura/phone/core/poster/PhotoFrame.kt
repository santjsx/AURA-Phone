package com.aura.phone.core.poster

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Source-image coordinates after scaling to cover the rotated viewport. */
internal data class PhotoFrame(
    val width: Float, val height: Float, val halfViewWidth: Float, val halfViewHeight: Float,
    val cosine: Float, val sine: Float
) {
    fun centerX(focal: Float) = (width * focal).coerceIn(halfViewWidth, maxOf(halfViewWidth, width - halfViewWidth))
    fun centerY(focal: Float) = (height * focal).coerceIn(halfViewHeight, maxOf(halfViewHeight, height - halfViewHeight))

    fun pan(x: Float, y: Float, dx: Float, dy: Float) = Pair(
        centerX((centerX(x) - dx * cosine - dy * sine) / width) / width,
        centerY((centerY(y) + dx * sine - dy * cosine) / height) / height
    )

    companion object {
        fun fit(viewWidth: Float, viewHeight: Float, imageWidth: Float, imageHeight: Float,
            zoom: Float, degrees: Float): PhotoFrame {
            val angle = Math.toRadians(degrees.toDouble())
            val c = cos(angle).toFloat()
            val s = sin(angle).toFloat()
            val w = viewWidth * abs(c) + viewHeight * abs(s)
            val h = viewWidth * abs(s) + viewHeight * abs(c)
            val scale = maxOf(w / imageWidth, h / imageHeight) * zoom.coerceIn(1f, 4f)
            return PhotoFrame(imageWidth * scale, imageHeight * scale, w / 2, h / 2, c, s)
        }
    }
}
