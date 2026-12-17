package com.congthiep.ignorepointer.domain.model

import kotlinx.serialization.Serializable

enum class ZoneShape { RECT, ROUNDED, OVAL, CIRCLE }

enum class ZoneStyle {
    /** Colored fill with [BlockZone.opacity]. */
    TINT,

    /** Blurs what is under the zone (needs cross-window blur); frosted fill where unsupported. */
    BLUR,

    /** Draws nothing; touches are still blocked. */
    INVISIBLE,
}

/**
 * A block zone. Bounds are fractions (0f..1f) of the display bounds, so zones survive resolution and
 * density changes. For [ZoneShape.OVAL]/[ZoneShape.CIRCLE]/[ZoneShape.ROUNDED] only the shape itself
 * blocks touches (Android 14+); older versions block the bounding rectangle.
 */
@Serializable
data class BlockZone(
    val id: String,
    val label: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val enabled: Boolean = true,
    val shape: ZoneShape = ZoneShape.RECT,
    val style: ZoneStyle = ZoneStyle.TINT,
    /** Opaque RGB color as 0xFFRRGGBB. */
    val color: Int = DEFAULT_COLOR,
    val opacity: Float = DEFAULT_OPACITY,
) {
    /** Clamps to 0..1, swaps inverted corners and enforces a minimum size so `left < right`, `top < bottom`. */
    fun normalized(): BlockZone {
        val (l, r) = span(left, right)
        val (t, b) = span(top, bottom)
        return copy(left = l, top = t, right = r, bottom = b, opacity = opacity.coerceIn(0f, 1f))
    }

    companion object {
        const val MIN_SIZE = 0.02f
        const val FULL_SCREEN_ID = "__full__"
        const val DEFAULT_COLOR = 0xFFE53935.toInt()
        const val DEFAULT_OPACITY = 0.35f

        fun fullScreen() = BlockZone(FULL_SCREEN_ID, "Full screen", 0f, 0f, 1f, 1f, opacity = 0.2f)

        private fun span(a: Float, b: Float): Pair<Float, Float> {
            val lo = minOf(a, b).coerceIn(0f, 1f)
            val hi = maxOf(a, b).coerceIn(0f, 1f)
            return when {
                hi - lo >= MIN_SIZE -> lo to hi
                lo + MIN_SIZE <= 1f -> lo to lo + MIN_SIZE
                else -> 1f - MIN_SIZE to 1f
            }
        }
    }
}
