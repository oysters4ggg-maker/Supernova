package com.supernova.launcher.data

import java.util.UUID

internal val LauncherModel.shownPageCount: Int
    get() = maxOf(
        1, pageCount, (items.filter { it.container == ContainerType.WORKSPACE }.maxOfOrNull { it.page } ?: -1) + 1
    )

internal fun newWorkspacePageId(): String = UUID.randomUUID().toString()

internal fun LauncherModel.withWorkspacePageIds(legacy: Boolean = workspacePageIds.isEmpty()): LauncherModel {
    val used = mutableSetOf<String>()
    val ids = List(shownPageCount) { index ->
        val saved = workspacePageIds.getOrNull(index)
        when {
            saved != null && saved.isNotBlank() && used.add(saved) -> saved
            // Legacy layouts must get the same IDs across reads, even before
            // the next workspace write persists them.
            legacy -> "legacy-workspace-page-$index".also { used.add(it) }
            else -> newWorkspacePageId().also { used.add(it) }
        }
    }
    return if (ids == workspacePageIds) this else copy(workspacePageIds = ids)
}

internal fun LauncherModel.reorderedWorkspacePageIds(from: Int, to: Int): List<String> =
    withWorkspacePageIds().workspacePageIds.toMutableList().apply { add(to, removeAt(from)) }
