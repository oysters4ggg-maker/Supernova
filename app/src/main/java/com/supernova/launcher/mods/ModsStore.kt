package com.supernova.launcher.mods

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.supernova.launcher.data.LauncherModel
import com.supernova.launcher.mods.gif.GifGridBounds
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.modsDataStore by preferencesDataStore(
    name = "supernova_mods",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

@Serializable
internal data class GifWidget(
    val id: String,
    val source: String,
    val pageId: String,
    val bounds: GifGridBounds,
    val name: String? = null,
    val sourceRevision: String? = null
) {
    val file: GifSource get() = GifSource(source, sourceRevision)
}

internal data class GifSource(val uri: String, val revision: String?)

internal data class ModsState(val enabled: Boolean, val gifs: List<GifWidget>)

internal class ModsStore(context: Context) {
    private val dataStore = context.applicationContext.modsDataStore
    private val resolver = context.applicationContext.contentResolver
    private val fileChanges = Mutex()

    val state = dataStore.data
        .catch { failure -> if (failure is IOException) emit(emptyPreferences()) else throw failure }
        .map { ModsState(it[ENABLED] == true, it.widgets()) }
        .distinctUntilChanged()

    suspend fun migrate(model: LauncherModel) {
        val page = model.workspacePageIds.getOrNull(model.defaultPage) ?: model.workspacePageIds.firstOrNull()
        if (page != null && dataStore.data.first().needsGifMigration()) {
            dataStore.edit { it.migrateLegacyGif(page) }
        }
    }

    // GIF-only pages are still occupied when Mods is switched off. If the
    // Mods store is unavailable, skip pruning rather than guessing.
    suspend fun occupiedPages(model: LauncherModel): Set<String> = try {
        migrate(model)
        dataStore.data.first().widgets().mapTo(mutableSetOf()) { it.pageId }
    } catch (_: IOException) {
        model.workspacePageIds.toSet()
    } catch (_: kotlinx.serialization.SerializationException) {
        model.workspacePageIds.toSet()
    }

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { it[ENABLED] = enabled }
    }

    suspend fun add(
        uri: Uri, name: String, pageId: String, findBounds: (List<GifWidget>) -> GifGridBounds?
    ): Boolean = writeSource(uri) { gifs, source ->
        val bounds = findBounds(gifs)
        val revision = gifs.firstOrNull { it.source == source }?.sourceRevision
        if (bounds == null) null else {
            gifs + GifWidget(UUID.randomUUID().toString(), source, pageId, bounds, name, revision)
        }
    }

    suspend fun replace(id: String, uri: Uri, name: String): Boolean = writeSource(uri) { gifs, source ->
        if (gifs.none { it.id == id }) return@writeSource null
        val revision = UUID.randomUUID().toString()
        gifs.map { gif ->
            when {
                gif.id == id -> gif.copy(source = source, name = name, sourceRevision = revision)
                gif.source == source -> gif.copy(sourceRevision = revision)
                else -> gif
            }
        }
    }

    private suspend fun writeSource(
        uri: Uri, change: (List<GifWidget>, String) -> List<GifWidget>?
    ): Boolean = fileChanges.withLock {
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        withContext(Dispatchers.IO + NonCancellable) {
            val source = uri.toString()
            val needsGrant = resolver.persistedUriPermissions.none { it.uri == uri && it.isReadPermission }
            if (needsGrant) resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            var saved = false
            var changed = false
            var dropped = emptyList<String>()
            try {
                dataStore.edit { prefs ->
                    val previous = prefs.widgets()
                    val next = if (prefs[ENABLED] == true) change(previous, source) else null
                    if (next == null) return@edit
                    dropped = prefs.updateSourceGrants(previous, next, source.takeIf { needsGrant })
                    prefs.writeWidgets(next)
                    changed = true
                }
                saved = changed
            } finally {
                if (!saved && needsGrant) releaseGrant(source)
            }
            dropped.forEach(::releaseGrant)
            saved
        }
    }

    suspend fun place(
        expected: GifWidget, pageId: String, findBounds: (List<GifWidget>) -> GifGridBounds?
    ): Boolean {
        var saved = false
        dataStore.edit { prefs ->
            val gifs = prefs.widgets()
            val bounds = if (prefs[ENABLED] == true && expected in gifs) findBounds(gifs) else null
            if (bounds != null) {
                val edited = expected.copy(pageId = pageId, bounds = bounds)
                prefs.writeWidgets(gifs.map { if (it.id == edited.id) edited else it })
                saved = true
            }
        }
        return saved
    }

    suspend fun remove(id: String) = fileChanges.withLock {
        withContext(Dispatchers.IO + NonCancellable) {
            var release: String? = null
            dataStore.edit { prefs ->
                val gifs = prefs.widgets()
                gifs.firstOrNull { it.id == id }?.let { gif ->
                    val remaining = gifs.filterNot { it.id == id }
                    release = prefs.updateSourceGrants(listOf(gif), remaining, null).singleOrNull()
                    prefs.writeWidgets(remaining)
                }
            }
            release?.let(::releaseGrant)
        }
    }

    private fun releaseGrant(source: String) {
        try {
            resolver.releasePersistableUriPermission(source.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: SecurityException) {
            // The provider may already have revoked access.
        }
    }
}

private val ENABLED = booleanPreferencesKey("enabled")
private val COLLECTION = stringPreferencesKey("gifs")
internal val OWNED_URIS = stringSetPreferencesKey("gif_owned_uris")

internal fun Preferences.widgets(): List<GifWidget> = this[COLLECTION]?.let { Json.decodeFromString(it) } ?: emptyList()

internal fun Preferences.ownedUris(): Set<String> = this[OWNED_URIS].orEmpty()

internal fun MutablePreferences.writeWidgets(gifs: List<GifWidget>) {
    this[COLLECTION] = Json.encodeToString(gifs)
}

internal fun unreferencedOwnedSource(source: String, remaining: List<GifWidget>, owned: Set<String>): String? =
    source.takeIf { it in owned && remaining.none { gif -> gif.source == it } }

private fun MutablePreferences.updateSourceGrants(
    previous: List<GifWidget>, remaining: List<GifWidget>, acquired: String?
): List<String> {
    val owned = ownedUris()
    val dropped = previous.asSequence().map { it.source }.distinct()
        .mapNotNull { unreferencedOwnedSource(it, remaining, owned) }.toList()
    this[OWNED_URIS] = owned - dropped.toSet() + listOfNotNull(acquired)
    return dropped
}
