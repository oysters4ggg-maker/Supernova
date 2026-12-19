package com.supernova.launcher.mods.integration

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.supernova.launcher.LauncherActivity
import com.supernova.launcher.R
import com.supernova.launcher.mods.GifWidget
import com.supernova.launcher.mods.ModsStore
import com.supernova.launcher.mods.gif.GifDecoder
import com.supernova.launcher.ui.DesktopLock
import com.supernova.launcher.ui.LauncherViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ModsSettings(
    private val activity: AppCompatActivity,
    private val store: ModsStore,
    private val viewModel: LauncherViewModel
) {
    private var dialog: AlertDialog? = null
    private var replacingId = activity.savedStateRegistry.consumeRestoredStateForKey(PICK_STATE)?.getString(PICK_STATE)
    private val pickGif: ActivityResultLauncher<Array<String>> = activity.registerForActivityResult(
        object : ActivityResultContracts.OpenDocument() {
            override fun createIntent(context: Context, input: Array<String>): Intent =
                super.createIntent(context, input).putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        }
    ) { uri ->
        val id = replacingId
        replacingId = null
        if (uri != null) pickResult(uri, id)
    }

    init {
        activity.savedStateRegistry.registerSavedStateProvider(PICK_STATE) {
            Bundle().apply { putString(PICK_STATE, replacingId) }
        }
    }

    fun show(): Unit = runAction {
        val state = viewModel.state.first { it.loaded }
        store.migrate(state.model)
        val mods = store.state.first()
        val rows = mods.gifs.map { gif ->
            val placement = GifWorkspacePlacement(state, gif.pageId, mods.gifs)
            val canEdit = placement.canPlace(gif.bounds, gif.id)
            ModsListDialog.Row(
                gif, gif.name ?: displayName(gif.source.toUri()),
                pageLabel(activity, placement.page),
                canEdit,
                needsPlacement = placement.page >= 0 && !canEdit
            )
        }
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@runAction
        dialog?.dismiss()
        dialog = ModsListDialog(activity).show(
            mods.enabled, rows,
            setEnabled = { enabled -> runAction { store.setEnabled(enabled) } },
            add = { pick() },
            onAction = ::onItemAction
        ).also { shown ->
            shown.setOnDismissListener { if (dialog === shown) dialog = null }
        }
    }

    private fun onItemAction(action: ModsListDialog.Action, gif: GifWidget) {
        if (DesktopLock.refused(activity, viewModel)) return
        when (action) {
            ModsListDialog.Action.EDIT -> {
                dialog?.dismiss()
                activity.startActivity(
                    Intent(activity, LauncherActivity::class.java).putExtra(ModsWorkspace.EXTRA_EDIT_GIF, gif.id)
                )
            }
            ModsListDialog.Action.MOVE -> choosePage { pageId ->
                runAction {
                    if (DesktopLock.refused(activity, viewModel)) return@runAction
                    val saved = store.place(gif, pageId) { current ->
                        GifWorkspacePlacement(viewModel.state.value, pageId, current).findSpot(gif)
                    }
                    toast(if (saved) R.string.mods_placed else R.string.mods_no_room)
                    if (saved) show()
                }
            }
            ModsListDialog.Action.REPLACE -> pick(gif.id)
            ModsListDialog.Action.REMOVE -> runAction {
                store.remove(gif.id)
                show()
            }
        }
    }

    private fun pick(id: String? = null) {
        if (DesktopLock.refused(activity, viewModel)) return
        replacingId = id
        pickGif.launch(arrayOf("image/gif"))
    }

    private fun pickResult(uri: Uri, replacing: String?) = runAction {
        val state = viewModel.state.first { it.loaded }
        store.migrate(state.model)
        if (!store.state.first().enabled || DesktopLock.refused(activity, viewModel)) return@runAction
        GifDecoder.decode(activity.contentResolver, uri, targetEdge = VALIDATION_EDGE)
        val name = displayName(uri)
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@runAction
        if (replacing != null) {
            if (!DesktopLock.refused(activity, viewModel)) {
                val saved = store.replace(replacing, uri, name)
                toast(if (saved) R.string.mods_replaced else R.string.mods_save_error)
                if (saved) show()
            }
        } else choosePage { pageId ->
            runAction {
                if (DesktopLock.refused(activity, viewModel)) return@runAction
                val saved = store.add(uri, name, pageId) { current ->
                    GifWorkspacePlacement(viewModel.state.value, pageId, current).findSpot()
                }
                toast(if (saved) R.string.mods_placed else R.string.mods_no_room)
                if (saved) show()
            }
        }
    }

    private fun choosePage(onChosen: (String) -> Unit) {
        val pages = viewModel.state.value.model.workspacePageIds
        if (pages.isEmpty()) {
            toast(R.string.mods_not_ready)
            return
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.mods_choose_page)
            .setItems(pages.indices.map { pageLabel(activity, it) }.toTypedArray()) { _, index ->
                onChosen(pages[index])
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private suspend fun displayName(uri: Uri): String = withContext(Dispatchers.IO) {
        val fallback = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
        val name = try {
            activity.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: RuntimeException) {
            null
        }
        (name ?: fallback).orEmpty().trim().take(MAX_NAME_LENGTH).ifBlank { activity.getString(R.string.mods_gif) }
    }

    private fun runAction(action: suspend () -> Unit) {
        activity.lifecycleScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: GifDecoder.TooLarge) {
                toast(R.string.mods_gif_too_large)
            } catch (_: GifDecoder.NotGif) {
                toast(R.string.mods_not_gif)
            } catch (_: Exception) {
                toast(R.string.mods_file_error)
                if (dialog?.isShowing == true) dialog?.dismiss()
            }
        }
    }

    private fun toast(@StringRes message: Int) = Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val PICK_STATE = "mods_gif_picker"
        const val VALIDATION_EDGE = 64
        const val MAX_NAME_LENGTH = 160
    }
}

private fun pageLabel(context: Context, page: Int): String =
    if (page < 0) context.getString(R.string.mods_page_removed) else context.getString(R.string.mods_page, page + 1)
