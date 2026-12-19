package com.supernova.launcher.mods.integration

// Positions are physical adapter slots: two copies of a logical page in
// loop mode share bitmaps, but each needs its own view.
internal fun gifPageWindow(
    selected: Int, visible: IntRange, moving: Boolean, itemCount: Int
): List<Int> {
    // A long jump can select its destination before the viewport gets
    // there. Keep the viewport warm, including the next slot in its path.
    val center = if (visible.isEmpty()) selected else selected.coerceIn(visible)
    val awaitingLayout = center != selected
    val nearby = listOf(center, center + 1, center - 1).filter { it in 0 until itemCount }
    return if (moving || awaitingLayout) nearby.sortedBy { it !in visible } else nearby
}
