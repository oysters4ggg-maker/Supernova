package com.supernova.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WorkspacePageIdsTest {
    @Test
    fun legacyIdsAreStableAndNewPagesNeverReuseADeletedId() {
        val legacy = LauncherModel(pageCount = 3)
        val initialized = legacy.withWorkspacePageIds()
        val ids = initialized.workspacePageIds
        assertEquals(ids, legacy.withWorkspacePageIds().workspacePageIds)
        assertEquals(listOf(ids[1], ids[2], ids[0]), initialized.reorderedWorkspacePageIds(0, 2))

        val remaining = LauncherRepository.withoutPages(initialized, listOf(1))
        val appended = remaining.copy(pageCount = 3).withWorkspacePageIds().workspacePageIds
        assertEquals(listOf(ids[0], ids[2]), appended.take(2))
        assertFalse(ids[1] in appended)
    }

    @Test
    fun undoRestoresTheSamePageIdentityForItsGifs() {
        val model = LauncherModel(pageCount = 3, workspacePageIds = listOf("first", "second", "third"))
        val (remaining, removed) = PageRemoval.removed(model, 1)!!
        assertEquals(listOf("first", "third"), remaining.workspacePageIds)
        assertEquals("second", removed.pageId)
        assertEquals(model.workspacePageIds, PageRemoval.restored(remaining, removed).workspacePageIds)
    }

    @Test
    fun aGifOnlyPageIsNotTreatedAsEmpty() {
        val model = LauncherModel(pageCount = 4, defaultPage = 0)
        assertEquals(listOf(1, 3), LauncherRepository.emptyPagesToRemove(model, emptySet(), extraOccupied = setOf(2)))
    }
}
