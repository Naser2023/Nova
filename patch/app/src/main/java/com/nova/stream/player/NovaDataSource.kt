package com.nova.stream.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import com.nova.stream.data.TorrentEngine
import java.io.IOException
import java.io.InputStream

/**
 * Reads a torrent-backed video through the embedded engine, and passes every other
 * url straight to the http data source. Used for urls with the "torrent" scheme.
 */
@OptIn(markerClass = [UnstableApi::class])
class NovaDataSource(
    private val fallback: DataSource,
    private val engine: TorrentEngine
) : BaseDataSource(true) {

    private var input: InputStream? = null
    private var uri: Uri? = null
    private var torrentMode = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        torrentMode = dataSpec.uri.scheme == "torrent"

        if (!torrentMode) {
            transferStarted(dataSpec)
            val length = fallback.open(dataSpec)
            transferEnded()
            return length
        }

        transferStarted(dataSpec)
        val stream = openTorrentStream(dataSpec.position)
        input = stream

        transferEnded()
        return C.LENGTH_UNSET.toLong()
    }

    /**
     * The reader must not start on a file whose bytes are not there yet: ExoPlayer would
     * parse zeros and fail. Wait for the piece that covers the requested byte.
     */
    private fun openTorrentStream(position: Long): InputStream {
        var lastError: Exception? = null
        for (attempt in 0 until 120) {
            val t = engine.currentTorrent()
            if (t != null) {
                try {
                    runCatching { t.setInterestedBytes(position) }
                    if (t.hasBytes(position)) {
                        val stream = t.videoStream
                        if (position > 0) skipTo(stream, position)
                        return stream
                    }
                } catch (e: Exception) {
                    lastError = e
                }
            }
            try {
                Thread.sleep(500)
            } catch (ignored: InterruptedException) {
                break
            }
        }
        throw IOException("torrent bytes are not available yet", lastError)
    }

    private fun skipTo(stream: InputStream, position: Long) {
        var skipped = 0L
        while (skipped < position) {
            val step = runCatching { stream.skip(position - skipped) }.getOrDefault(-1L)
            if (step <= 0L) break
            skipped += step
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!torrentMode) return fallback.read(buffer, offset, length)
        val stream = input ?: return C.RESULT_END_OF_INPUT
        val read = try {
            stream.read(buffer, offset, length)
        } catch (e: IllegalStateException) {
            throw IOException("torrent read failed", e)
        }
        return if (read == -1) C.RESULT_END_OF_INPUT else read
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        if (torrentMode) {
            runCatching { input?.close() }
            input = null
        } else {
            fallback.close()
        }
    }
}
