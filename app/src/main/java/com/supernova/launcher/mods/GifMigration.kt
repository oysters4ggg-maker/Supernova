package com.supernova.launcher.mods

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.supernova.launcher.mods.gif.GifGridBounds

private val oldId = stringPreferencesKey("gif_id")
private val oldUri = stringPreferencesKey("gif_uri")
private val oldOwnsGrant = booleanPreferencesKey("gif_owns_grant")
private val oldColumn = intPreferencesKey("gif_column")
private val oldRow = intPreferencesKey("gif_row")
private val oldWidth = intPreferencesKey("gif_width")
private val oldHeight = intPreferencesKey("gif_height")

internal fun Preferences.needsGifMigration(): Boolean = this[oldUri] != null

internal fun MutablePreferences.migrateLegacyGif(pageId: String) {
    val source = this[oldUri] ?: return
    val bounds = GifGridBounds(this[oldColumn] ?: -1, this[oldRow] ?: -1, this[oldWidth] ?: 0, this[oldHeight] ?: 0)
    val hasOrigin = bounds.column >= 0 && bounds.row >= 0
    val hasSize = bounds.width > 0 && bounds.height > 0
    if (source.startsWith("content:") && hasOrigin && hasSize) {
        val id = this[oldId] ?: "legacy-local-gif"
        val gifs = widgets()
        if (gifs.none { it.id == id }) writeWidgets(gifs + GifWidget(id, source, pageId, bounds))
        if (this[oldOwnsGrant] == true) {
            this[OWNED_URIS] = ownedUris() + source
        }
    }
    remove(oldId)
    remove(oldUri)
    remove(oldOwnsGrant)
    remove(oldColumn)
    remove(oldRow)
    remove(oldWidth)
    remove(oldHeight)
}
