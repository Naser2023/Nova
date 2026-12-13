package com.nova.stream.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

const val DEFAULT_ADDON_URL = "https://v3-cinemeta.strem.io/manifest.json"

data class CatalogRow(
    val order: Int,
    val name: String,
    val type: String,
    val addonName: String,
    val items: List<Meta>,
)

data class StreamGroup(val addon: String, val streams: List<Stream>)

sealed interface Playable {
    data class Direct(val url: String, val headers: Map<String, String>) : Playable
    data class External(val url: String) : Playable
    data object Unsupported : Playable
}

private suspend inline fun <T> attempt(block: () -> T): T? =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

/**
 * Aggregates every installed add-on. All network work is fanned out in parallel and
 * emitted progressively, so the UI paints the first row as soon as it arrives.
 */
class Repository(
    private val client: AddonClient,
    val store: Store,
    private val torrent: TorrentEngine,
) {

    suspend fun installAddon(url: String): InstalledAddon {
        val addon = client.fetchManifest(url)
        store.updateAddons { list ->
            list.filterNot { it.manifest.id == addon.manifest.id } + addon
        }
        return addon
    }

    suspend fun removeAddon(id: String) = store.updateAddons { list -> list.filterNot { it.manifest.id == id } }

    suspend fun seedDefaults() {
        if (store.isSeeded()) return
        installAddon(DEFAULT_ADDON_URL)
        store.markSeeded()
    }

    fun homeRows(addons: List<InstalledAddon>): Flow<CatalogRow> = channelFlow {
        val sem = Semaphore(6)
        val defs = addons.flatMap { a -> a.manifest.catalogs.filter { it.isHomeSafe }.map { a to it } }.take(16)
        defs.forEachIndexed { index, (addon, cat) ->
            launch {
                sem.withPermit {
                    val items = attempt { client.catalog(addon, cat.type, cat.id, emptyMap()) }
                    if (!items.isNullOrEmpty()) {
                        send(CatalogRow(index, cat.name ?: cat.id, cat.type, addon.manifest.name, items))
                    }
                }
            }
        }
    }

    fun search(addons: List<InstalledAddon>, query: String): Flow<CatalogRow> = channelFlow {
        val sem = Semaphore(6)
        val defs = addons.flatMap { a ->
            a.manifest.catalogs
                .filter { it.supportsSearch && (it.requiredExtras - "search").isEmpty() }
                .map { a to it }
        }
        defs.forEachIndexed { index, (addon, cat) ->
            launch {
                sem.withPermit {
                    val items = attempt { client.catalog(addon, cat.type, cat.id, mapOf("search" to query)) }
                    if (!items.isNullOrEmpty()) {
                        send(CatalogRow(index, cat.name ?: cat.id, cat.type, addon.manifest.name, items))
                    }
                }
            }
        }
    }

    suspend fun meta(addons: List<InstalledAddon>, type: String, id: String): Meta? {
        for (a in addons) {
            if (!a.manifest.supports("meta", type, id)) continue
            val m = attempt { client.meta(a, type, id) }
            if (m != null) return m
        }
        return null
    }

    fun streams(addons: List<InstalledAddon>, type: String, videoId: String): Flow<StreamGroup> = channelFlow {
        for (a in addons) {
            if (!a.manifest.supports("stream", type, videoId)) continue
            launch {
                val list = attempt { client.streams(a, type, videoId) }
                if (!list.isNullOrEmpty()) send(StreamGroup(a.manifest.name, list))
            }
        }
    }

    suspend fun subtitles(addons: List<InstalledAddon>, type: String, videoId: String): List<Subtitle> =
        coroutineScope {
            addons.filter { it.manifest.supports("subtitles", type, videoId) }
                .map { a -> async { attempt { client.subtitles(a, type, videoId) } ?: emptyList() } }
                .awaitAll()
                .flatten()
                .distinctBy { it.url }
        }

    /** Turns a stream description into something the player (or the system) can open. */
    suspend fun resolve(s: Stream, serverUrl: String): Playable {
        s.url?.let { u ->
            return Playable.Direct(u, s.behaviorHints?.proxyHeaders?.request.orEmpty())
        }
        s.ytId?.let { return Playable.External("https://www.youtube.com/watch?v=$it") }
        s.externalUrl?.let { return Playable.External(it) }

        val hash = s.infoHash
        if (hash != null) {
            // 1) the engine built into the app — always tried first, so no setup is needed
            val label = s.title ?: s.behaviorHints?.filename ?: hash
            if (torrent.start(TorrentEngine.magnet(hash, label, s.sources))) {
                return Playable.Direct("torrent://$hash", emptyMap())
            }
            // 2) an external Stremio-compatible streaming server, only as a fallback
            if (serverUrl.isNotBlank()) {
                val base = serverUrl.trim().let { if (it.startsWith("http")) it else "http://$it" }.trimEnd('/')
                val idx = s.fileIdx ?: client.createTorrent(base, hash, s.sources ?: listOf("dht:$hash")) ?: 0
                return Playable.Direct("$base/$hash/$idx", emptyMap())
            }
        }
        return Playable.Unsupported
    }
}
