package com.nova.stream.data

import android.content.Context
import com.github.se_bastiaan.torrentstream.StreamStatus
import com.github.se_bastiaan.torrentstream.Torrent
import com.github.se_bastiaan.torrentstream.TorrentOptions
import com.github.se_bastiaan.torrentstream.TorrentStream
import com.github.se_bastiaan.torrentstream.listeners.TorrentListener
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.URLEncoder
import kotlin.coroutines.resume

/**
 * Torrent playback inside the app: the magnet is downloaded by an embedded engine
 * that serves it on 127.0.0.1, so the player gets a normal http url. No external
 * streaming server needed.
 */
class TorrentEngine(context: Context) {

    private val storage = File(context.getExternalFilesDir(null) ?: context.filesDir, "torrents")
    private var stream: TorrentStream? = null
    private var pending: ((String?) -> Unit)? = null
    private var currentMagnet: String? = null

    private fun ensureStream(): TorrentStream {
        stream?.let { return it }
        if (!storage.exists()) storage.mkdirs()
        val s = TorrentStream.init(
            TorrentOptions.Builder()
                .saveLocation(storage)
                .removeFilesAfterStop(false)
                .maxConnections(60)
                .build()
        )
        s.addListener(object : TorrentListener {
            override fun onStreamPrepared(torrent: Torrent) = Unit
            override fun onStreamStarted(torrent: Torrent) = Unit

            override fun onStreamReady(torrent: Torrent) {
                val cb = pending
                pending = null
                cb?.invoke(torrent.streamUrl)
            }

            override fun onStreamError(e: Exception) {
                val cb = pending
                pending = null
                cb?.invoke(null)
            }

            override fun onDownloadProgress(status: StreamStatus) = Unit
            override fun onDownloadComplete(torrent: Torrent) = Unit
        })
        stream = s
        return s
    }

    /** Waits for the local stream url, or null when it cannot start in time. */
    suspend fun localUrl(magnet: String, timeoutMs: Long = 90_000L): String? = withTimeoutOrNull(timeoutMs) {
        suspendCancellableCoroutine { cont ->
            val s = ensureStream()
            pending = { url -> if (cont.isActive) cont.resume(url) }
            cont.invokeOnCancellation { pending = null }
            if (currentMagnet == magnet && s.isStreaming == true) {
                // already running this magnet; the listener will fire again on ready
                pending = null
                if (cont.isActive) cont.resume(null)
            } else {
                runCatching {
                    s.stopStream()
                    s.startStream(magnet)
                    currentMagnet = magnet
                }.onFailure {
                    pending = null
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    fun stop() {
        pending = null
        currentMagnet = null
        runCatching { stream?.stopStream() }
    }

    companion object {
        private val TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.demonii.com:1337/announce",
            "udp://tracker.openbittorrent.com:6969/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce"
        )

        fun magnet(hash: String, name: String, sources: List<String>?): String {
            val dn = runCatching { URLEncoder.encode(name.take(80), "UTF-8") }.getOrDefault(hash)
            val extra = (sources ?: emptyList()).filter { it.isNotBlank() }
            val trs = (extra + TRACKERS).mapNotNull { t ->
                runCatching { URLEncoder.encode(t.trim(), "UTF-8") }.getOrNull()
            }
            return "magnet:?xt=urn:btih:$hash&dn=$dn" + trs.joinToString("") { "&tr=$it" }
        }
    }
}
