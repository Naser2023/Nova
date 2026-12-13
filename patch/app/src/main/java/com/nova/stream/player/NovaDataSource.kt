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

        val torrent = engine.currentTorrent() ?: throw IOException("torrent is not ready")
        transferStarted(dataSpec)
        val stream = torrent.videoStream
        input = stream

        if (dataSpec.position > 0) {
            runCatching { torrent.setInterestedBytes(dataSpec.position) }
            var skipped = 0L
            while (skipped < dataSpec.position) {
                val step = runCatching { stream.skip(dataSpec.position - skipped) }.getOrDefault(-1L)
                if (step <= 0L) break
                skipped += step
            }
        }

        transferEnded()
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!torrentMode) return fallback.read(buffer, offset, length)
        val stream = input ?: return C.RESULT_END_OF_INPUT
        val read = stream.read(buffer, offset, length)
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
