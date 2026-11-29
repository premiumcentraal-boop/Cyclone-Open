package com.cyclone.open.core

internal enum class DisplayRotation { ZERO, CLOCKWISE_90, HALF, CLOCKWISE_270 }

internal data class GuestPoint(val x: Int, val y: Int)
internal enum class PointerAction { DOWN, MOVE, UP }

internal data class ViewerPointer(
    val envelope: InputEnvelope, val pointerId: Int, val action: PointerAction, val x: Double, val y: Double
) {
    init { require(pointerId in 0..31) }
}

internal data class RoutedPointer(
    val envelope: InputEnvelope, val pointerId: Int, val action: PointerAction, val point: GuestPoint
)

internal data class ViewerGeometry(
    val viewWidth: Int,
    val viewHeight: Int,
    val guestWidth: Int,
    val guestHeight: Int,
    val rotation: DisplayRotation
) {
    init { require(viewWidth > 0 && viewHeight > 0 && guestWidth > 0 && guestHeight > 0) }

    fun toGuest(x: Double, y: Double): GuestPoint? {
        val sideways = rotation == DisplayRotation.CLOCKWISE_90 || rotation == DisplayRotation.CLOCKWISE_270
        val width = if (sideways) guestHeight else guestWidth
        val height = if (sideways) guestWidth else guestHeight
        val scale = minOf(viewWidth.toDouble() / width, viewHeight.toDouble() / height)
        val left = (viewWidth - width * scale) / 2
        val top = (viewHeight - height * scale) / 2
        val u = (x - left) / (width * scale)
        val v = (y - top) / (height * scale)
        if (!u.isFinite() || !v.isFinite() || u < 0 || u >= 1 || v < 0 || v >= 1) return null
        val (horizontal, vertical) = when (rotation) {
            DisplayRotation.ZERO -> u to v
            DisplayRotation.CLOCKWISE_90 -> v to (1 - u)
            DisplayRotation.HALF -> (1 - u) to (1 - v)
            DisplayRotation.CLOCKWISE_270 -> (1 - v) to u
        }
        return GuestPoint(minOf((horizontal * guestWidth).toInt(), guestWidth - 1),
            minOf((vertical * guestHeight).toInt(), guestHeight - 1))
    }
}
