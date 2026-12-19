package com.supernova.launcher.mods.gif

import kotlin.math.roundToInt

// Keep gesture math separate from the renderer and from the stored item.
// The opposite corner stays anchored while a single scale follows the
// finger's projection onto the screen-space diagonal.
internal class GifGridDrag(
    private val start: GifGridBounds,
    private val columns: Int,
    private val rows: Int,
    private val cellWidth: Int,
    private val cellHeight: Int,
    private val corner: Corner?
) {
    enum class Corner(val x: Int, val y: Int) {
        TOP_LEFT(-1, -1), TOP_RIGHT(1, -1), BOTTOM_LEFT(-1, 1), BOTTOM_RIGHT(1, 1)
    }

    fun at(dx: Float, dy: Float): GifGridBounds {
        val handle = corner ?: return start.copy(
            column = (start.column + (dx / cellWidth).roundToInt()).coerceIn(0, columns - start.width),
            row = (start.row + (dy / cellHeight).roundToInt()).coerceIn(0, rows - start.height)
        )
        val fromLeft = handle.x < 0
        val fromTop = handle.y < 0
        val oppositeX = start.column + if (fromLeft) start.width else 0
        val oppositeY = start.row + if (fromTop) start.height else 0
        val roomX = if (fromLeft) oppositeX else columns - oppositeX
        val roomY = if (fromTop) oppositeY else rows - oppositeY

        val diagonalX = (start.width * cellWidth * handle.x).toFloat()
        val diagonalY = (start.height * cellHeight * handle.y).toFloat()
        val lengthSquared = diagonalX * diagonalX + diagonalY * diagonalY
        val scale = 1f + (dx * diagonalX + dy * diagonalY) / lengthSquared
        val limit = minOf(roomX.toFloat() / start.width, roomY.toFloat() / start.height)
        val bounded = scale.coerceIn(0f, limit)
        // Whole cells approximate the scale; the GIF itself is always fitted
        // proportionally inside the resulting rectangle.
        val width = (start.width * bounded).roundToInt().coerceIn(1, roomX)
        val height = (start.height * bounded).roundToInt().coerceIn(1, roomY)
        val column = if (fromLeft) oppositeX - width else oppositeX
        val row = if (fromTop) oppositeY - height else oppositeY
        return GifGridBounds(column, row, width, height)
    }
}
