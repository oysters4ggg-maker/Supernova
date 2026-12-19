package com.supernova.launcher.mods.integration

import android.content.Intent
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.widget.ViewPager2
import com.supernova.launcher.R
import com.supernova.launcher.databinding.ActivityLauncherBinding
import com.supernova.launcher.mods.ModsState
import com.supernova.launcher.mods.ModsStore
import com.supernova.launcher.ui.LauncherUiState
import com.supernova.launcher.ui.LauncherViewModel
import com.supernova.launcher.ui.WorkspacePagerAdapter
import com.supernova.launcher.ui.watchTreeWhileInWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

internal class ModsWorkspace(
    private val activity: AppCompatActivity,
    binding: ActivityLauncherBinding,
    store: ModsStore,
    private val viewModel: LauncherViewModel,
    private val adapter: WorkspacePagerAdapter,
    private val desktopInFront: () -> Boolean
) : DefaultLifecycleObserver {
    private val root = binding.root
    private val pager = binding.workspacePager
    private val pages = GifWorkspacePages(pager, adapter)
    private var selection: ModsState? = null
    private val gifs get() = selection?.takeIf { it.enabled }?.gifs.orEmpty()
    val editor = GifWorkspaceEditor(activity, binding, store, viewModel) { gifs }
    private val decoder = Mutex()
    private val animations = GifPagePictures(activity, root, decoder)
    private val stills = GifFirstFrames(activity, root, decoder)
    private val views = GifWorkspaceViews(animations, stills, editor) { id ->
        if (desktopInFront()) gifs.firstOrNull { it.id == id }?.let(editor::showMenu)
    }
    private var liveCanvas: View? = null
    private var livePageId: String? = null
    private var pendingEditId: String? = null
    private var resumed = false
    private var observer: ViewTreeObserver? = null

    // Follow the workspace's draws rather than polling every controller or
    // starting another frame clock of our own.
    private val frame = ViewTreeObserver.OnPreDrawListener {
        updatePicture()
        true
    }
    private val windowFocus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
        if (focused) root.invalidate() else {
            editor.close()
            animations.pause()
            stills.pause()
            views.pause()
        }
    }
    private val scrollState = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageScrollStateChanged(state: Int) {
            if (observer == null) return
            if (state != ViewPager2.SCROLL_STATE_IDLE) {
                animations.pause()
                views.pause()
            }
            root.invalidate()
        }
    }

    init {
        root.watchTreeWhileInWindow(
            add = {
                pager.registerOnPageChangeCallback(scrollState)
                watchFrames()
            },
            remove = {
                pager.unregisterOnPageChangeCallback(scrollState)
                watchFrames(watch = false)
                clearPictures()
            }
        )
        activity.lifecycle.addObserver(this)
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    store.migrate(viewModel.state.first { it.loaded }.model)
                    store.state.collect { state ->
                        selection = state
                        if (editor.target?.let { it !in gifs } == true) editor.close()
                        if (gifs.isEmpty()) clearPictures()
                        watchFrames()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    selection = ModsState(false, emptyList())
                    clearPictures()
                    watchFrames()
                    Toast.makeText(activity, R.string.mods_save_error, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onResume(owner: LifecycleOwner) {
        resumed = true
        watchFrames()
    }

    override fun onPause(owner: LifecycleOwner) {
        resumed = false
        pendingEditId = null
        watchFrames()
        clearPictures()
    }

    override fun onStop(owner: LifecycleOwner) {
        selection = null
    }

    fun requestEdit(intent: Intent): Boolean {
        val id = intent.getStringExtra(EXTRA_EDIT_GIF) ?: return false
        intent.removeExtra(EXTRA_EDIT_GIF)
        pendingEditId = id
        watchFrames()
        return true
    }

    fun cancelEdit(): Boolean {
        val pending = pendingEditId != null
        pendingEditId = null
        if (pending) watchFrames()
        return editor.close() || pending
    }

    private fun watchFrames(watch: Boolean = true) {
        val needed = gifs.isNotEmpty() || pendingEditId != null
        val active = resumed && needed && root.isAttachedToWindow
        val current = if (watch && active) root.viewTreeObserver else null
        if (observer !== current) {
            observer?.takeIf { it.isAlive }?.let {
                it.removeOnPreDrawListener(frame)
                it.removeOnWindowFocusChangeListener(windowFocus)
            }
            current?.let {
                it.addOnPreDrawListener(frame)
                it.addOnWindowFocusChangeListener(windowFocus)
            }
            observer = current
        }
        if (current != null) root.invalidate()
    }

    private fun updatePicture() {
        val state = viewModel.state.value
        val position = pager.currentItem
        val focused = root.hasWindowFocus() && root.windowVisibility == View.VISIBLE
        val moving = pager.scrollState != ViewPager2.SCROLL_STATE_IDLE
        val inFront = desktopInFront()
        if (!inFront || gifs.isEmpty()) {
            clearPictures()
            if (focused && inFront && !moving) navigateForEdit(state, adapter.realPage(position))
            return
        }
        val (window, settled) = pages.window(state, gifs, moving)
        updateAnimations(window, settled, focused)
        if (focused && settled != null) navigateForEdit(state, adapter.realPage(position))
        val staticPages = if (moving) window else window.sortedBy { it === settled }
        val frames = staticPages.flatMap { page -> page.gifs.map { it.firstFrame } }.distinct()
        stills.update(frames, active = focused && editor.target == null)
        views.show(window, liveCanvas, interactive = focused && settled != null)
    }

    private fun updateAnimations(
        window: List<GifWorkspacePages.Page>, settled: GifWorkspacePages.Page?, focused: Boolean
    ) {
        // Keep the outgoing drawable frozen until the pager settles. A
        // cancelled swipe can then restart it without another decode.
        val owner = settled ?: window.firstOrNull { it.id == livePageId && it.canvas === liveCanvas }
        if (owner?.id != livePageId) animations.clear()
        livePageId = owner?.id
        liveCanvas = owner?.canvas
        val target = editor.target
        if (target != null) {
            val valid = settled?.gifs?.any { it.widget == target } == true
            if (!valid || viewModel.state.value.prefs.desktopLocked) editor.close()
        }
        animations.load(
            owner?.animationRequests().orEmpty(), editing = editor.target != null, active = settled != null && focused
        )
    }

    private fun navigateForEdit(state: LauncherUiState, currentPage: Int) {
        val id = pendingEditId ?: return
        if (!state.loaded || selection == null) return
        val gif = gifs.firstOrNull { it.id == id }
        val placement = gif?.let { GifWorkspacePlacement(state, it.pageId, gifs) }
        when {
            gif == null || placement == null || !placement.canPlace(gif.bounds, id) -> {
                pendingEditId = null
                Toast.makeText(activity, R.string.mods_spot_blocked, Toast.LENGTH_SHORT).show()
                watchFrames()
            }
            placement.page != currentPage && placement.page < adapter.realPageCount ->
                pager.setCurrentItem(adapter.centerPosition(placement.page), false)
            livePageId == gif.pageId && animations.drawable(gif) != null -> {
                pendingEditId = null
                editor.open(gif)
            }
            livePageId == gif.pageId && animations.failed(gif) -> pendingEditId = null
        }
    }

    private fun clearPictures() {
        editor.close()
        views.clear()
        animations.clear()
        stills.clear()
        liveCanvas = null
        livePageId = null
    }

    companion object {
        const val EXTRA_EDIT_GIF = "com.supernova.launcher.mods.EDIT_GIF"
    }
}
