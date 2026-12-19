package com.supernova.launcher.mods.gif

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import com.supernova.launcher.ui.cellSize
import com.supernova.launcher.ui.dp

internal class GifEditFrame(context: Context) : View(context) {
    private val outline = RectF()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
        color = Color.WHITE
        setShadowLayer(strokeWidth, 0f, 0f, Color.BLACK)
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        setShadowLayer(line.strokeWidth, 0f, 0f, Color.BLACK)
    }
    private val dotRadius = context.dp(DOT_RADIUS_DP).toFloat()
    private val grabRadius = context.dp(GRAB_RADIUS_DP).toFloat()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun showOn(canvas: View, bounds: GifGridBounds, columns: Int, rows: Int) {
        val page = canvas.parent as? FrameLayout ?: return
        if (parent !== page) {
            dismiss()
            page.addView(
                this, page.childCount,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
            )
        }
        val cellWidth = cellSize(canvas.width, columns)
        val cellHeight = cellSize(canvas.height, rows)
        val left = (canvas.left + bounds.column * cellWidth).toFloat()
        val top = (canvas.top + bounds.row * cellHeight).toFloat()
        val right = left + bounds.width * cellWidth
        val bottom = top + bounds.height * cellHeight
        val sameOrigin = outline.left == left && outline.top == top
        val sameEnd = outline.right == right && outline.bottom == bottom
        if (!sameOrigin || !sameEnd) {
            outline.set(left, top, right, bottom)
            invalidate()
        }
    }

    fun cornerAt(x: Float, y: Float): GifGridDrag.Corner? {
        var closest: GifGridDrag.Corner? = null
        var best = grabRadius * grabRadius
        for (corner in GifGridDrag.Corner.entries) {
            val dx = x - cornerX(corner)
            val dy = y - cornerY(corner)
            val distance = dx * dx + dy * dy
            if (distance <= best) {
                best = distance
                closest = corner
            }
        }
        return closest
    }

    fun dismiss() {
        (parent as? FrameLayout)?.removeView(this)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(outline, line)
        for (corner in GifGridDrag.Corner.entries) {
            canvas.drawCircle(cornerX(corner), cornerY(corner), dotRadius, dot)
        }
    }

    private fun cornerX(corner: GifGridDrag.Corner) = if (corner.x < 0) outline.left else outline.right
    private fun cornerY(corner: GifGridDrag.Corner) = if (corner.y < 0) outline.top else outline.bottom

    private companion object {
        const val DOT_RADIUS_DP = 4
        const val GRAB_RADIUS_DP = 24
    }
}
