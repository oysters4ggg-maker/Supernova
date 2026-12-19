package com.supernova.launcher.mods.integration

import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.updatePadding
import com.google.android.material.button.MaterialButton
import com.supernova.launcher.R
import com.supernova.launcher.ui.dp
import com.supernova.launcher.ui.screenRect

// Put the buttons in a strip reserved above the pager's content. Even a
// full-grid GIF cannot get behind the buttons, and the dock stays in place.
internal class GifEditControls(
    private val root: ViewGroup,
    private val pager: View,
    onApply: () -> Unit,
    onCancel: () -> Unit
) {
    private val apply = MaterialButton(root.context).apply {
        setText(R.string.mods_apply_edit)
        setOnClickListener { onApply() }
    }
    private val cancel = MaterialButton(root.context).apply {
        setText(android.R.string.cancel)
        setOnClickListener { onCancel() }
    }
    private val row = LinearLayout(root.context).apply {
        gravity = Gravity.CENTER
        addView(cancel, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = context.dp(BUTTON_SPACING_DP) })
        addView(apply)
    }
    private val height = root.context.dp(BAR_HEIGHT_DP)
    private var originalTop: Int? = null

    fun show() {
        if (originalTop != null) return
        val top = pager.paddingTop
        originalTop = top
        pager.updatePadding(top = top + height)
        setPending(false)
        root.addView(row, CoordinatorLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, height).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        })
        align()
    }

    fun align() {
        originalTop?.let { row.translationY = (pager.top + it).toFloat() }
    }

    fun covers(x: Float, y: Float): Boolean =
        row.isShown && row.screenRect().contains(x.toInt(), y.toInt())

    fun setPending(pending: Boolean) {
        apply.isEnabled = !pending
        cancel.isEnabled = !pending
    }

    fun dismiss() {
        val top = originalTop ?: return
        originalTop = null
        root.removeView(row)
        pager.updatePadding(top = top)
    }

    private companion object {
        const val BAR_HEIGHT_DP = 56
        const val BUTTON_SPACING_DP = 8
    }
}
