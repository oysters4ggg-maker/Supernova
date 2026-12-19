package com.supernova.launcher.mods

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.supernova.launcher.mods.gif.GifGridBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class GifMigrationTest {
    @Test
    fun migrationPreservesPlacementSettingsAndOwnedPermissionAndRunsOnlyOnce() {
        val source = "content://example/stars.gif"
        val enabled = booleanPreferencesKey("enabled")
        val prefs = mutablePreferencesOf(
            enabled to false, stringPreferencesKey("gif_id") to "existing-id",
            stringPreferencesKey("gif_uri") to source, booleanPreferencesKey("gif_owns_grant") to true,
            intPreferencesKey("gif_column") to 1, intPreferencesKey("gif_row") to 2,
            intPreferencesKey("gif_width") to 2, intPreferencesKey("gif_height") to 3
        )

        prefs.migrateLegacyGif("old-home")
        prefs.migrateLegacyGif("new-home")

        assertEquals(listOf(GifWidget("existing-id", source, "old-home", GifGridBounds(1, 2, 2, 3))), prefs.widgets())
        assertEquals(setOf(source), prefs.ownedUris())
        assertEquals(false, prefs[enabled])
        assertFalse(prefs.needsGifMigration())
    }

    @Test
    fun aSharedGrantIsReleasedOnlyForTheLastReferenceAndOnlyIfModsOwnsIt() {
        val first = GifWidget("one", "content://example/shared.gif", "first-page", GifGridBounds(0, 0, 1, 1))
        val second = first.copy(id = "two", pageId = "second-page")
        val owned = setOf(first.source)

        assertNull(unreferencedOwnedSource(first.source, listOf(second), owned))
        assertNull(unreferencedOwnedSource(second.source, emptyList(), emptySet()))
        assertEquals(second.source, unreferencedOwnedSource(second.source, emptyList(), owned))
    }
}
