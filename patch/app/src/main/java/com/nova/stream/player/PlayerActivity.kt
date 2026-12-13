package com.nova.stream.player

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.nova.stream.NovaApp
import com.nova.stream.PlayRequest
import com.nova.stream.data.Progress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

class PlayerActivity : ComponentActivity() {

    private var player: ExoPlayer? = null
    private lateinit var seed: Progress

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        val url = intent.getStringExtra(X_URL)
        if (url == null) {
            finish()
            return
        }
        val title = intent.getStringExtra(X_TITLE).orEmpty()
        val startMs = intent.getLongExtra(X_START, 0L)
        val lang = intent.getStringExtra(X_LANG) ?: "ar"
        val headers = HashMap<String, String>().apply {
            intent.getBundleExtra(X_HEADERS)?.let { b -> b.keySet().forEach { k -> b.getString(k)?.let { put(k, it) } } }
        }
        seed = Progress(
            videoId = intent.getStringExtra(X_VIDEO_ID).orEmpty(),
            metaId = intent.getStringExtra(X_META_ID).orEmpty(),
            type = intent.getStringExtra(X_TYPE).orEmpty(),
            name = intent.getStringExtra(X_NAME).orEmpty(),
            poster = intent.getStringExtra(X_POSTER),
            background = intent.getStringExtra(X_BACKGROUND),
            episodeLabel = intent.getStringExtra(X_EPISODE),
        )
        val subUrls = intent.getStringArrayListExtra(X_SUB_URLS).orEmpty()
        val subLangs = intent.getStringArrayListExtra(X_SUB_LANGS).orEmpty()

        // --- Player: tuned for fast start (small initial buffer, generous max buffer) ----------
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Nova/1.0")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
            .setDefaultRequestProperties(headers)

        val engine = (application as NovaApp).container.torrent
        val dataSourceFactory = object : DataSource.Factory {
            override fun createDataSource(): DataSource =
                NovaDataSource(httpFactory.createDataSource(), engine)
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(15_000, 60_000, 1_000, 2_000)
            .build()
        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(dataSourceFactory))
            .setLoadControl(loadControl)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        player = exo

        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setPreferredTextLanguage(lang)
            .build()

        val subs = subUrls.mapIndexed { i, u ->
            val l = subLangs.getOrNull(i) ?: "und"
            val name = Locale(l).getDisplayLanguage(Locale.getDefault()).ifBlank { l }
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(u))
                .setMimeType(subtitleMime(u))
                .setLanguage(l)
                .setLabel("$name ${i + 1}")
                .build()
        }
        exo.setMediaItem(
            MediaItem.Builder().setUri(url).setSubtitleConfigurations(subs).build(),
            startMs,
        )
        exo.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@PlayerActivity, error.errorCodeName, Toast.LENGTH_LONG).show()
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) saveProgress()
            }
        })

        // --- Views -----------------------------------------------------------------------------
        val view = PlayerView(this).apply {
            this.player = exo
            setShowSubtitleButton(true)
            setShowNextButton(false)
            setShowPreviousButton(false)
            controllerShowTimeoutMs = 3_500
            subtitleView?.apply {
                setStyle(CaptionStyleCompat(Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT, CaptionStyleCompat.EDGE_TYPE_OUTLINE, Color.BLACK, Typeface.DEFAULT_BOLD))
                setFractionalTextSize(0.058f)
                setBottomPaddingFraction(0.08f)
            }
        }
        val titleView = TextView(this).apply {
            text = title
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
            setPadding(48, 36, 48, 0)
            gravity = Gravity.TOP or Gravity.START
        }
        view.setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { vis ->
            titleView.visibility = if (vis == View.VISIBLE) View.VISIBLE else View.GONE
        })
        setContentView(
            FrameLayout(this).apply {
                setBackgroundColor(Color.BLACK)
                addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                addView(titleView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        )

        exo.prepare()
        exo.playWhenReady = true

        lifecycleScope.launch {
            while (true) {
                delay(10_000)
                if (player?.isPlaying == true) saveProgress()
            }
        }
    }

    private fun subtitleMime(u: String): String {
        val l = u.substringBefore("?").lowercase()
        return when {
            l.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            l.endsWith(".ass") || l.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            l.endsWith(".ttml") || l.endsWith(".xml") || l.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun saveProgress() {
        val p = player ?: return
        val duration = p.duration
        if (duration == C.TIME_UNSET || duration <= 0 || seed.videoId.isEmpty()) return
        val item = seed.copy(
            positionMs = p.currentPosition,
            durationMs = duration,
            updatedAt = System.currentTimeMillis(),
        )
        val container = (application as NovaApp).container
        container.scope.launch { container.store.saveProgress(item) }
    }

    override fun onStop() {
        super.onStop()
        saveProgress()
        player?.pause()
    }

    override fun onDestroy() {
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        private const val X_URL = "url"
        private const val X_HEADERS = "headers"
        private const val X_TITLE = "title"
        private const val X_START = "start"
        private const val X_LANG = "lang"
        private const val X_SUB_URLS = "sub_urls"
        private const val X_SUB_LANGS = "sub_langs"
        private const val X_VIDEO_ID = "video_id"
        private const val X_META_ID = "meta_id"
        private const val X_TYPE = "type"
        private const val X_NAME = "name"
        private const val X_POSTER = "poster"
        private const val X_BACKGROUND = "background"
        private const val X_EPISODE = "episode"

        fun intent(ctx: Context, r: PlayRequest): Intent = Intent(ctx, PlayerActivity::class.java).apply {
            putExtra(X_URL, r.url)
            putExtra(X_HEADERS, Bundle().apply { r.headers.forEach { (k, v) -> putString(k, v) } })
            putExtra(X_TITLE, r.title)
            putExtra(X_START, r.startMs)
            putExtra(X_LANG, r.subtitleLang)
            putStringArrayListExtra(X_SUB_URLS, ArrayList(r.subtitles.map { it.url }))
            putStringArrayListExtra(X_SUB_LANGS, ArrayList(r.subtitles.map { it.lang }))
            putExtra(X_VIDEO_ID, r.progressSeed.videoId)
            putExtra(X_META_ID, r.progressSeed.metaId)
            putExtra(X_TYPE, r.progressSeed.type)
            putExtra(X_NAME, r.progressSeed.name)
            putExtra(X_POSTER, r.progressSeed.poster)
            putExtra(X_BACKGROUND, r.progressSeed.background)
            putExtra(X_EPISODE, r.progressSeed.episodeLabel)
        }
    }
}
