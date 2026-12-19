package com.supernova.launcher.mods.gif

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.graphics.drawable.toDrawable
import com.supernova.launcher.R
import com.supernova.launcher.ui.cellSize
import kotlin.math.hypot
import kotlin.math.roundToInt

// Created in code after a document is decoded; no layout inflates this view.
@SuppressLint("ViewConstructor")
internal class GifWidgetView(context: Context, onEdit: () -> Unit) : AppCompatImageView(context) {
    private var still: Bitmap? = null
    private var playing = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var touchX = 0f
    private var touchY = 0f

    init {
        scaleType = ScaleType.FIT_CENTER
        contentDescription = context.getString(R.string.mods_gif)
        setOnLongClickListener {
            onEdit()
            true
        }
        isLongClickable = false
    }

    // Swap within the same laid-out view: a prepared still is never removed
    // while the animation is loading, and the two images are not composited.
    fun showImage(live: Drawable?, frame: Bitmap?, interactive: Boolean) {
        if (live != null) {
            if (drawable !== live) {
                play(false)
                still = null
                setImageDrawable(live)
            }
        } else if (frame != null && still !== frame) {
            play(false)
            still = frame
            setImageDrawable(frame.toDrawable(resources))
        }
        if (isLongClickable != interactive) isLongClickable = interactive
        val importance = if (interactive) IMPORTANT_FOR_ACCESSIBILITY_AUTO else IMPORTANT_FOR_ACCESSIBILITY_NO
        if (importantForAccessibility != importance) importantForAccessibility = importance
    }

    // View handles the accessible long-click. Only cancel a drifting press.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchX = event.x
                touchY = event.y
            }
            MotionEvent.ACTION_MOVE ->
                if (hypot(event.x - touchX, event.y - touchY) > touchSlop) cancelLongPress()
        }
        return super.onTouchEvent(event)
    }

    fun showOn(canvas: View, bounds: GifGridBounds, columns: Int, rows: Int): Boolean {
        val page = canvas.parent as? FrameLayout
        val image = drawable
        if (page == null || image == null) return false
        val imageWidth = image.intrinsicWidth
        val imageHeight = image.intrinsicHeight
        val cellWidth = cellSize(canvas.width, columns)
        val cellHeight = cellSize(canvas.height, rows)
        val boxWidth = bounds.width * cellWidth
        val boxHeight = bounds.height * cellHeight
        val scale = minOf(boxWidth.toFloat() / imageWidth, boxHeight.toFloat() / imageHeight)
        val width = (imageWidth * scale).roundToInt().coerceIn(1, boxWidth)
        val height = (imageHeight * scale).roundToInt().coerceIn(1, boxHeight)
        // Keep the touch target within the image, including on GIFs whose
        // proportions leave blank space inside the selected grid rectangle.
        val left = canvas.left + bounds.column * cellWidth + (boxWidth - width) / 2
        val top = canvas.top + bounds.row * cellHeight + (boxHeight - height) / 2
        val old = layoutParams as? FrameLayout.LayoutParams
        val sameSize = old?.width == width && old.height == height
        val sameOrigin = old?.leftMargin == left && old.topMargin == top
        if (parent !== page || !sameSize || !sameOrigin) {
            @SuppressLint("RtlHardcoded") // Workspace cells count from the left in RTL too.
            val params = FrameLayout.LayoutParams(width, height, Gravity.TOP or Gravity.LEFT).apply {
                leftMargin = left
                topMargin = top
            }
            if (parent === page) {
                layoutParams = params
            } else {
                detach()
                // Above the native canvas, below its drag outline. There is
                // no full-page Mods view taking touches outside the GIF.
                page.addView(this, page.indexOfChild(canvas) + 1, params)
                // This can run in onPreDraw after a pager recenter. The
                // dimensions are already known; paint in this frame, too.
                measure(
                    MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
                )
                layout(left, top, left + width, top + height)
            }
        }
        return true
    }

    fun play(visible: Boolean) {
        if (playing == visible) return
        playing = visible
        val animated = drawable as? AnimatedImageDrawable ?: return
        // Stop in place: the drawable stays attached and can show its last
        // frame while the editor changes the view's size or position.
        if (visible) animated.start() else animated.stop()
    }

    fun detach() {
        play(false)
        (parent as? FrameLayout)?.removeView(this)
    }

    fun release() {
        detach()
        still = null
        setImageDrawable(null)
    }

    override fun onDetachedFromWindow() {
        play(false)
        super.onDetachedFromWindow()
    }
}
