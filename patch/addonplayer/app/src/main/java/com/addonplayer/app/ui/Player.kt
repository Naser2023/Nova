package com.addonplayer.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.WindowManager
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.addonplayer.app.AppViewModel
import com.addonplayer.app.Screen
import com.addonplayer.app.core.Protocol
import com.addonplayer.app.torrent.RoutedDataSource
import com.addonplayer.app.torrent.TorrentBufferTimeout
import com.addonplayer.app.torrent.TorrentDownloadEngine
import com.addonplayer.app.torrent.TorrentFailure
import com.addonplayer.app.torrent.TorrentIssue
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun torrentErrorText(issue: TorrentIssue): String = when (issue) {
    TorrentIssue.INVALID -> "رابط التورنت غير صالح"
    TorrentIssue.METADATA -> "تعذر جلب بيانات التورنت (ما فماش peers؟)"
    TorrentIssue.NO_VIDEO -> "ما فماش فيديو في هذا التورنت"
    TorrentIssue.STORAGE -> "ما فماش مساحة كافية"
    TorrentIssue.ENGINE -> "تعذر تشغيل محرك التورنت"
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(vm: AppViewModel, screen: Screen.Player) {
    val context = LocalContext.current
    val stream = screen.stream
    val isTorrent = stream.infoHash.isNotEmpty()
    var error by remember { mutableStateOf("") }
    var showTracks by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var transfer by remember { mutableStateOf<TorrentDownloadEngine.Transfer?>(null) }
    var preparing by remember { mutableStateOf(isTorrent) }
    val engine = remember { TorrentDownloadEngine.get(context) }
    val stats by engine.stats.collectAsState()

    LaunchedEffect(stream.url, stream.infoHash) {
        if (!isTorrent) return@LaunchedEffect
        try {
            val choices = engine.inspect(Protocol.magnet(stream))
            val video = choices.videos.firstOrNull { it.index == stream.fileIdx }
                ?: choices.videos.maxByOrNull { it.size }
                ?: throw TorrentFailure(TorrentIssue.NO_VIDEO)
            transfer = engine.select(choices, video)
            preparing = false
        } catch (e: TorrentFailure) {
            error = torrentErrorText(e.issue)
            preparing = false
        } catch (e: Exception) {
            error = "تعذر تشغيل التورنت: ${e.message ?: ""}"
            preparing = false
        }
    }

    LaunchedEffect(stream.url, transfer) {
        if (isTorrent && transfer == null) return@LaunchedEffect
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(stream.headers)
        stream.headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
            ?.let { http.setUserAgent(it.value) }
        val regular = DefaultDataSource.Factory(context, http)
        val t = transfer
        val factory: DataSource.Factory = if (t != null) {
            DataSource.Factory { RoutedDataSource(regular, t) }
        } else {
            regular
        }
        val exo = ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(factory))
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .apply {
                trackSelectionParameters = trackSelectionParameters.buildUpon()
                    .setPreferredTextLanguage("ar")
                    .build()
            }
        player = exo
        val uri = if (t != null) {
            Uri.Builder().scheme("naser-torrent").authority(t.token).appendPath(t.file.name).build()
        } else {
            Uri.parse(stream.url)
        }
        val subtitles = (stream.subtitles + vm.subtitles(screen.item.type, screen.videoId))
            .distinctBy { it.url }
            .sortedBy { if (it.lang.startsWith("ar")) 0 else 1 }
            .take(20)
        val configs = subtitles.map {
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(it.url))
                .setMimeType(
                    if (it.url.substringBefore('?').endsWith(".vtt")) MimeTypes.TEXT_VTT
                    else MimeTypes.APPLICATION_SUBRIP,
                )
                .setLanguage(it.lang)
                .build()
        }
        exo.setMediaItem(
            MediaItem.Builder().setUri(uri).setSubtitleConfigurations(configs).build(),
            vm.position(screen.videoId),
        )
        exo.prepare()
        exo.playWhenReady = true
        while (true) {
            delay(10_000)
            if (exo.isPlaying) vm.saveProgress(screen.item, screen.videoId, exo.currentPosition, exo.duration)
        }
    }

    val currentPlayer = player
    if (currentPlayer != null) DisposableEffect(currentPlayer) {
        val exo = currentPlayer
        var triedHls = false
        val listener = object : Player.Listener {
            override fun onPlayerError(e: PlaybackException) {
                val item = exo.currentMediaItem
                if (!triedHls && item != null &&
                    e.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED
                ) {
                    triedHls = true
                    exo.setMediaItem(
                        item.buildUpon().setMimeType(MimeTypes.APPLICATION_M3U8).build(),
                        exo.currentPosition,
                    )
                    exo.prepare()
                } else {
                    val timeout = generateSequence(e as Throwable?) { it.cause }.any { it is TorrentBufferTimeout }
                    error = if (timeout) "التورنت بطيء — ما وصلتش البيانات في الوقت" else "تعذر التشغيل: ${e.errorCodeName}"
                }
            }
        }
        exo.addListener(listener)
        onDispose {
            vm.saveProgress(screen.item, screen.videoId, exo.currentPosition, exo.duration)
            exo.removeListener(listener)
            exo.release()
        }
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val exo = player
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && exo != null) {
                vm.saveProgress(screen.item, screen.videoId, exo.currentPosition, exo.duration)
                exo.pause()
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        val activity = context as? Activity
        val window = activity?.window
        val insets = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        insets?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            insets?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val cleanupScope = rememberCoroutineScope()
    DisposableEffect(engine) {
        onDispose { cleanupScope.launch { engine.stop() } }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { PlayerView(it).apply { setShowSubtitleButton(true) } },
            update = { it.player = player },
            modifier = Modifier.fillMaxSize(),
        )
        if (preparing) {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(color = Brand.Orange)
                Text("جارٍ قراءة التورنت…", color = Color.White)
            }
        }
        if (isTorrent && !preparing && error.isEmpty()) {
            val s = stats
            Surface(
                Modifier.align(Alignment.BottomStart).padding(12.dp),
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.62f),
            ) {
                Column(Modifier.width(220.dp).padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val txt = when {
                        s == null -> "جارٍ التحضير…"
                        s.failed -> "توقف التورنت"
                        s.complete -> "اكتمل التحميل"
                        s.speed == 0 && s.peers == 0 -> "ننتظر peers…"
                        else -> "تحميل ${NumberFormat.getPercentInstance(Locale.US).format(s.fraction.toDouble().coerceAtMost(0.99))} · ${s.speed / 1024} KB/s · ${s.peers} peers"
                    }
                    Text(txt, color = Color.White, style = MaterialTheme.typography.labelSmall)
                    if (s != null) {
                        LinearProgressIndicator(
                            progress = { s.fraction },
                            modifier = Modifier.fillMaxWidth(),
                            color = Brand.Orange,
                            trackColor = Color.White.copy(alpha = 0.2f),
                        )
                    }
                }
            }
        }
        TextButton(
            onClick = {
                player?.pause()
                val target = transfer?.let { Uri.fromFile(it.file) } ?: Uri.parse(stream.url)
                val intent = Intent(Intent.ACTION_VIEW).setDataAndType(target, "video/*")
                try {
                    context.startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "ما فماش مشغل خارجي", Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
        ) { Text("مشغل خارجي", color = Color.White) }
        IconButton(
            onClick = { showTracks = true },
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
        ) {
            Icon(Icons.Filled.Settings, contentDescription = "الصوت والترجمة والجودة", tint = Color.White)
        }
        if (error.isNotEmpty()) {
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(error, color = Color.White)
                TextButton(onClick = { vm.back() }) { Text("رجوع", color = Brand.Orange) }
            }
        }
    }

    if (showTracks) {
        player?.let { TrackDialog(it) { showTracks = false } }
    }
}

/** One selectable row in the track dialog. */
private class Choice(val label: String, val selected: Boolean, val pick: () -> Unit)

/** Audio, subtitle and quality choices, applied as ExoPlayer track overrides. */
@OptIn(UnstableApi::class)
@Composable
private fun TrackDialog(player: ExoPlayer, onDismiss: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                version++
            }

            override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
                version++
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val revision = version
    val tracks = player.currentTracks
    val params = player.trackSelectionParameters

    fun update(block: TrackSelectionParameters.Builder.() -> TrackSelectionParameters.Builder) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().block().build()
    }

    val audio = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.flatMap { group ->
        supportedIndices(group).map { i ->
            Choice(
                label = labelOf(group.getTrackFormat(i), "صوت ${i + 1}"),
                selected = isOverridden(params, group, i),
            ) {
                update {
                    clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                }
            }
        }
    }

    val textOff = C.TRACK_TYPE_TEXT in params.disabledTrackTypes
    val textOverridden = tracks.groups.any {
        it.type == C.TRACK_TYPE_TEXT && params.overrides.containsKey(it.mediaTrackGroup)
    }
    val subtitles = buildList {
        add(Choice("بدون ترجمة", textOff) {
            update { setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true) }
        })
        add(Choice("تلقائي", !textOff && !textOverridden) {
            update {
                setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            }
        })
        tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.forEach { group ->
            supportedIndices(group).forEach { i ->
                add(Choice(labelOf(group.getTrackFormat(i), "ترجمة ${i + 1}"), !textOff && isOverridden(params, group, i)) {
                    update {
                        setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                    }
                })
            }
        }
    }

    val videoOverridden = tracks.groups.any {
        it.type == C.TRACK_TYPE_VIDEO && params.overrides.containsKey(it.mediaTrackGroup)
    }
    val qualities = buildList {
        add(Choice("تلقائي (حسب الشبكة)", !videoOverridden) {
            update { clearOverridesOfType(C.TRACK_TYPE_VIDEO) }
        })
        tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
            .flatMap { group -> supportedIndices(group).map { i -> Triple(group, i, group.getTrackFormat(i)) } }
            .sortedByDescending { it.third.height }
            .forEach { (group, i, format) ->
                add(Choice(qualityLabel(format), isOverridden(params, group, i)) {
                    update {
                        clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, i))
                    }
                })
            }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(18.dp), color = Brand.Card) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("الصوت والترجمة والجودة", style = MaterialTheme.typography.titleLarge, color = Brand.Text)
                ChoiceSection("الصوت", audio)
                ChoiceSection("الترجمة", subtitles)
                ChoiceSection("الجودة", qualities)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                    Text("إغلاق", color = Brand.Orange)
                }
            }
        }
    }
}

@Composable
private fun ChoiceSection(title: String, choices: List<Choice>) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = Brand.Orange,
        modifier = Modifier.padding(top = 12.dp),
    )
    if (choices.isEmpty()) {
        Text(
            "ما فماش مسارات متاحة في هذا المحتوى",
            style = MaterialTheme.typography.bodySmall,
            color = Brand.Muted,
        )
    }
    choices.forEach { choice ->
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { choice.pick() }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start,
        ) {
            RadioButton(selected = choice.selected, onClick = null)
            Spacer(Modifier.width(8.dp))
            Text(choice.label, color = Brand.Text)
        }
    }
}

@OptIn(UnstableApi::class)
private fun supportedIndices(group: Tracks.Group): List<Int> =
    (0 until group.length).filter { group.isTrackSupported(it) }

@OptIn(UnstableApi::class)
private fun isOverridden(params: TrackSelectionParameters, group: Tracks.Group, index: Int): Boolean =
    params.overrides[group.mediaTrackGroup]?.trackIndices?.contains(index) == true

private fun labelOf(format: Format, fallback: String): String {
    val parts = buildList {
        format.label?.takeIf { it.isNotBlank() }?.let { add(it) }
        format.language?.takeIf { it.isNotBlank() && it != "und" }
            ?.let { add(Locale.forLanguageTag(it).displayLanguage.ifEmpty { it }) }
    }
    return parts.joinToString(" · ").ifEmpty { fallback }
}

private fun qualityLabel(format: Format): String {
    val resolution = if (format.height > 0) "${format.height}p" else "فيديو"
    val bitrate = if (format.bitrate > 0) " · ${format.bitrate / 1000} kbps" else ""
    return resolution + bitrate
}
