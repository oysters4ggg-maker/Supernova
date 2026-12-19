package com.supernova.launcher.mods.integration

import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.R
import com.supernova.launcher.databinding.ActivityLauncherBinding
import com.supernova.launcher.mods.GifWidget
import com.supernova.launcher.mods.ModsStore
import com.supernova.launcher.mods.gif.GifEditFrame
import com.supernova.launcher.mods.gif.GifGridBounds
import com.supernova.launcher.mods.gif.GifGridDrag
import com.supernova.launcher.mods.gif.GifWidgetView
import com.supernova.launcher.ui.DesktopLock
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.cellSize
import com.supernova.launcher.ui.screenRect
import com.supernova.launcher.ui.screenScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class GifWorkspaceEditor(
    private val activity: AppCompatActivity,
    private val binding: ActivityLauncherBinding,
    private val store: ModsStore,
    private val viewModel: LauncherViewModel,
    private val widgets: () -> List<GifWidget>
) {
    enum class TouchRoute { PASS, EDIT, CONTROLS }

    private class Edit(val original: GifWidget) {
        var draft = original.bounds
        var saving = false
    }

    private class Drag(
        val start: GifGridBounds,
        val geometry: GifGridDrag,
        val x: Float,
        val y: Float,
        val scaleX: Float,
        val scaleY: Float
    )

    private val controls by lazy { GifEditControls(binding.root, binding.workspacePager, ::apply, { close() }) }
    private val frame by lazy { GifEditFrame(activity) }
    private val frameLocation = IntArray(2)
    private var edit: Edit? = null
    private var canvas: View? = null
    private var picture: GifWidgetView? = null
    private var drag: Drag? = null
    private var touchRoute = TouchRoute.PASS

    val target: GifWidget? get() = edit?.original
    val preview: GifGridBounds? get() = edit?.draft

    fun showMenu(gif: GifWidget) {
        if (edit != null || DesktopLock.refused(activity, viewModel)) return
        val options = intArrayOf(R.string.mods_edit_gif, R.string.mods_remove_gif)
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.mods_gif)
            .setItems(options.map(activity::getString).toTypedArray()) { _, index ->
                if (index == 0) open(gif)
                else if (!DesktopLock.refused(activity, viewModel)) save { store.remove(gif.id) }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    fun open(gif: GifWidget) {
        if (edit != null || DesktopLock.refused(activity, viewModel)) return
        val placement = GifWorkspacePlacement(viewModel.state.value, gif.pageId, widgets())
        if (!placement.canPlace(gif.bounds, gif.id)) return
        edit = Edit(gif)
        controls.show()
        binding.root.invalidate()
    }

    fun render(onCanvas: View, image: GifWidgetView, columns: Int, rows: Int) {
        val current = edit ?: return
        canvas = onCanvas
        picture = image
        controls.align()
        frame.showOn(onCanvas, current.draft, columns, rows)
    }

    fun routeTouch(event: MotionEvent): TouchRoute {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val current = edit
            touchRoute = when {
                current == null -> TouchRoute.PASS
                controls.covers(event.rawX, event.rawY) -> TouchRoute.CONTROLS
                else -> {
                    drag = startDrag(current, event)
                    if (drag == null) TouchRoute.PASS else TouchRoute.EDIT
                }
            }
        }
        // Keep ownership until lift even if the edit was closed mid-gesture.
        val route = touchRoute
        if (route == TouchRoute.EDIT) {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> dragTo(event)
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                    drag?.let { edit?.draft = it.start }
                    drag = null
                    binding.root.invalidate()
                }
            }
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            drag = null
            touchRoute = TouchRoute.PASS
        }
        return route
    }

    private fun startDrag(current: Edit, event: MotionEvent): Drag? {
        val target = canvas?.takeIf { !current.saving && frame.isShown } ?: return null
        frame.getLocationOnScreen(frameLocation)
        val scale = frame.screenScale()
        val x = (event.rawX - frameLocation[0]) / scale.x
        val y = (event.rawY - frameLocation[1]) / scale.y
        val corner = frame.cornerAt(x, y)
        val onPicture = picture?.screenRect()?.contains(event.rawX.toInt(), event.rawY.toInt()) == true
        val prefs = viewModel.state.value.prefs
        val bounds = current.draft
        return if ((corner != null || onPicture) && bounds.fits(prefs.gridCols, prefs.gridRows)) {
            val geometry = GifGridDrag(
                bounds, prefs.gridCols, prefs.gridRows,
                cellSize(target.width, prefs.gridCols), cellSize(target.height, prefs.gridRows),
                corner
            )
            Drag(bounds, geometry, event.rawX, event.rawY, scale.x, scale.y)
        } else {
            null
        }
    }

    private fun dragTo(event: MotionEvent) {
        val current = edit ?: return
        val gesture = drag ?: return
        val candidate = gesture.geometry.at(
            (event.rawX - gesture.x) / gesture.scaleX,
            (event.rawY - gesture.y) / gesture.scaleY
        )
        val gif = current.original
        if (candidate != current.draft &&
            GifWorkspacePlacement(viewModel.state.value, gif.pageId, widgets()).canPlace(candidate, gif.id)
        ) {
            current.draft = candidate
            binding.root.invalidate()
        }
    }

    private fun apply() {
        val current = edit ?: return
        if (current.saving || DesktopLock.refused(activity, viewModel)) return
        val state = viewModel.state.value
        val gif = current.original
        val bounds = current.draft
        val canPlace = GifWorkspacePlacement(state, gif.pageId, widgets()).canPlace(bounds, gif.id)
        when {
            !canPlace -> toast(R.string.mods_spot_blocked)
            bounds == gif.bounds -> close()
            else -> {
                current.saving = true
                controls.setPending(true)
                save {
                    try {
                        // The stored-state update closes the editor after a
                        // successful write. Until then keep showing the draft.
                        val saved = store.place(gif, gif.pageId) { latest ->
                            val currentState = viewModel.state.value
                            val placement = GifWorkspacePlacement(currentState, gif.pageId, latest)
                            bounds.takeIf { !currentState.prefs.desktopLocked && placement.canPlace(it, gif.id) }
                        }
                        if (!saved) toast(R.string.mods_save_error)
                    } finally {
                        if (edit === current) {
                            current.saving = false
                            controls.setPending(false)
                        }
                    }
                }
            }
        }
    }

    fun close(): Boolean {
        if (edit == null) return false
        edit = null
        drag = null
        canvas = null
        picture = null
        frame.dismiss()
        controls.dismiss()
        binding.root.invalidate()
        return true
    }

    private fun save(change: suspend () -> Unit) {
        activity.lifecycleScope.launch {
            try {
                change()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                toast(R.string.mods_save_error)
            }
        }
    }

    private fun toast(@StringRes message: Int) = Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
}
