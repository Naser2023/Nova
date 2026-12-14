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
 * (libtorrent4j), and the player reads the video through [Torrent.getVideoStream].
 */
class TorrentEngine(context: Context) {

    private val storage = File(context.getExternalFilesDir(null) ?: context.filesDir, "torrents")
    private var stream: TorrentStream? = null
    private var current: Torrent? = null
    private var pending: ((Boolean) -> Unit)? = null
    private var statsThread: Thread? = null

    private fun ensureStream(): TorrentStream {
        stream?.let { return it }
        if (!storage.exists()) storage.mkdirs()
        val s = TorrentStream.init(
            TorrentOptions.Builder()
                .saveLocation(storage)
                .removeFilesAfterStop(false)
                .maxConnections(100)
                .maxActiveDHT(120)
                .prepareSize(2L * 1024L * 1024L)
                .autoDownload(true)
                .build()
        )
        s.addListener(object : TorrentListener {
            override fun onStreamPrepared(torrent: Torrent) {
                current = torrent
                lastError = "metadata ok, waiting for pieces"
            }

            override fun onStreamStarted(torrent: Torrent) {
                current = torrent
                lastError = "downloading first pieces"
            }

            override fun onStreamReady(torrent: Torrent) {
                current = torrent
                lastError = "ready"
                val cb = pending
                pending = null
                cb?.invoke(true)
            }

            override fun onStreamError(torrent: Torrent?, e: Exception?) {
                lastError = "engine: " + (e?.message ?: e?.javaClass?.simpleName ?: "unknown")
                val cb = pending
                pending = null
                cb?.invoke(false)
            }

            override fun onStreamProgress(torrent: Torrent, status: StreamStatus) {
                current = torrent
            }

            override fun onStreamStopped() = Unit
        })
        stream = s
        startStats()
        return s
    }

    /** Keeps the on-screen status honest: peers, seeds, rate and progress, straight from libtorrent. */
    private fun startStats() {
        if (statsThread?.isAlive == true) return
        statsThread = Thread {
            while (true) {
                val t = current
                if (t != null) {
                    val line = runCatching {
                        val st = t.torrentHandle.status()
                        "peers " + st.numPeers + " · seeds " + st.numSeeds + " · " +
                            (st.downloadRate / 1024) + " KB/s · " + (st.progress() * 100).toInt() + "%"
                    }.getOrElse { "status unavailable: " + it.message }
                    if (pending != null || lastError == "ready") lastError = line
                    else if (lastError?.startsWith("metadata") == true || lastError?.startsWith("download") == true || lastError?.startsWith("peers") == true || lastError?.startsWith("status") == true) lastError = line
                }
                try {
                    Thread.sleep(2000)
                } catch (e: InterruptedException) {
                    return@Thread
                }
            }
        }.apply { isDaemon = true }.also { it.start() }
    }

    /** Starts the torrent and waits until it is ready to stream. */
    suspend fun start(magnet: String, timeoutMs: Long = 120_000L): Boolean {
        val s = ensureStream()
        lastError = "starting engine"
        val ok = withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                pending = { ready -> if (cont.isActive) cont.resume(ready) }
                cont.invokeOnCancellation { pending = null }
                runCatching {
                    s.stopStream()
                    current = null
                    s.startStream(magnet)
                }.onFailure {
                    lastError = "start failed: " + it.message
                    pending = null
                    if (cont.isActive) cont.resume(false)
                }
            }
        }
        if (ok == null) {
            val t = current
            lastError = if (t == null) "no metadata in 120s (peers never answered)"
            else "stalled: " + runCatching {
                val st = t.torrentHandle.status()
                "peers " + st.numPeers + ", rate " + (st.downloadRate / 1024) + " KB/s"
            }.getOrDefault("unknown")
            return false
        }
        return ok && current != null
    }

    fun currentTorrent(): Torrent? = current

    fun stop() {
        pending = null
        current = null
        runCatching { stream?.stopStream() }
    }

    companion object {
        /** Last engine state or error, shown in the app so a failure says why. */
        @Volatile
        var lastError: String? = null

        private val TRACKERS = listOf(
            "udp://tracker.opentrackr.org:1337/announce",
            "udp://open.demonii.com:1337/announce",
            "udp://tracker.openbittorrent.com:6969/announce",
            "udp://tracker.torrent.eu.org:451/announce",
            "udp://exodus.desync.com:6969/announce",
            "udp://tracker.moeking.me:6969/announce",
            "udp://open.stealth.si:80/announce"
        )

        /** Stremio add-ons list hints as "tracker:<url>" and "dht:<hash>"; only real urls become trackers. */
        fun magnet(hash: String, name: String, sources: List<String>?): String {
            val dn = runCatching { URLEncoder.encode(name.take(80), "UTF-8") }.getOrDefault(hash)
            val fromAddon = (sources ?: emptyList()).mapNotNull { raw ->
                val t = raw.trim()
                when {
                    t.startsWith("tracker:", true) -> t.substringAfter("tracker:").trim()
                    t.startsWith("udp://", true) || t.startsWith("http://", true) ||
                        t.startsWith("https://", true) || t.startsWith("ws://", true) -> t
                    else -> null
                }
            }
            val trs = (fromAddon + TRACKERS).distinct().mapNotNull { t ->
                runCatching { URLEncoder.encode(t, "UTF-8") }.getOrNull()
            }
            return "magnet:?xt=urn:btih:$hash&dn=$dn" + trs.joinToString("") { "&tr=$it" }
        }
    }
}
