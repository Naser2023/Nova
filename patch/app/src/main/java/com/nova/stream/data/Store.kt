package com.nova.stream.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "nova")

/** Local persistence: add-ons, library, watch progress and settings. */
class Store(private val ctx: Context, private val json: Json) {

    private val kAddons = stringPreferencesKey("addons")
    private val kLibrary = stringPreferencesKey("library")
    private val kProgress = stringPreferencesKey("progress")
    private val kServer = stringPreferencesKey("server")
    private val kSubLang = stringPreferencesKey("sub_lang")
    private val kSeeded = booleanPreferencesKey("seeded")

    private inline fun <reified T> decode(s: String?): List<T> =
        if (s.isNullOrBlank()) emptyList() else try {
            json.decodeFromString<List<T>>(s)
        } catch (e: Exception) {
            emptyList()
        }

    // ---- Add-ons ---------------------------------------------------------
    val addons: Flow<List<InstalledAddon>> = ctx.dataStore.data.map { decode<InstalledAddon>(it[kAddons]) }.distinctUntilChanged()

    suspend fun updateAddons(transform: (List<InstalledAddon>) -> List<InstalledAddon>) {
        ctx.dataStore.edit { p ->
            p[kAddons] = json.encodeToString(transform(decode<InstalledAddon>(p[kAddons])))
        }
    }

    suspend fun isSeeded(): Boolean = ctx.dataStore.data.first()[kSeeded] == true
    suspend fun markSeeded() { ctx.dataStore.edit { it[kSeeded] = true } }

    // ---- Library ---------------------------------------------------------
    val library: Flow<List<LibraryItem>> = ctx.dataStore.data.map { decode<LibraryItem>(it[kLibrary]) }.distinctUntilChanged()

    suspend fun toggleLibrary(item: LibraryItem) {
        ctx.dataStore.edit { p ->
            val cur = decode<LibraryItem>(p[kLibrary])
            val next = if (cur.any { it.id == item.id }) cur.filterNot { it.id == item.id }
            else listOf(item.copy(addedAt = System.currentTimeMillis())) + cur
            p[kLibrary] = json.encodeToString(next)
        }
    }

    // ---- Progress --------------------------------------------------------
    val progress: Flow<List<Progress>> = ctx.dataStore.data.map { decode<Progress>(it[kProgress]) }.distinctUntilChanged()

    suspend fun saveProgress(item: Progress) {
        ctx.dataStore.edit { p ->
            val cur = decode<Progress>(p[kProgress]).filterNot { it.videoId == item.videoId }
            p[kProgress] = json.encodeToString((listOf(item) + cur).take(200))
        }
    }

    // ---- Settings --------------------------------------------------------
    val settings: Flow<AppSettings> = ctx.dataStore.data.map {
        AppSettings(streamingServer = it[kServer].orEmpty(), subtitleLang = it[kSubLang] ?: "ar")
    }.distinctUntilChanged()

    suspend fun settingsOnce(): AppSettings = settings.first()

    suspend fun setStreamingServer(v: String) { ctx.dataStore.edit { it[kServer] = v.trim() } }
    suspend fun setSubtitleLang(v: String) { ctx.dataStore.edit { it[kSubLang] = v.trim().lowercase() } }
}
