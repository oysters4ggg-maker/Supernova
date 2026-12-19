package com.supernova.launcher.mods.gif

import kotlinx.serialization.Serializable

// Placement for this prototype. The GIF source and decoder do not depend on
// the grid, so a later layout can store a different kind of placement.
@Serializable
internal data class GifGridBounds(val column: Int, val row: Int, val width: Int, val height: Int) {
    fun fits(columns: Int, rows: Int): Boolean {
        val validOrigin = column >= 0 && row >= 0
        val validSize = width in 1..columns && height in 1..rows
        val withinGrid = column <= columns - width && row <= rows - height
        return validOrigin && validSize && withinGrid
    }

    fun overlaps(other: GifGridBounds): Boolean =
        column < other.column + other.width && other.column < column + width &&
            row < other.row + other.height && other.row < row + height
}
