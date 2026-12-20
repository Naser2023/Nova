package com.addonplayer.app.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.addonplayer.app.AppViewModel
import com.addonplayer.app.Screen
import com.addonplayer.app.core.MetaItem
import com.addonplayer.app.core.Protocol
import com.addonplayer.app.core.StreamItem

@Composable
fun DetailsScreen(vm: AppViewModel, item: MetaItem) {
    LaunchedEffect(item.id, item.type) { vm.loadDetails(item) }
    val meta = vm.details?.takeIf { it.id == item.id } ?: item
    val loading = vm.details?.id != item.id
    val seasons = meta.videos.map { it.season }.distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it }
    var chosen by rememberSaveable(item.id) { mutableStateOf(-1) }
    val season = if (chosen in seasons) chosen else seasons.firstOrNull() ?: 0

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.fillMaxWidth()) {
                val image = meta.background.ifEmpty { meta.poster }
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f)) {
                    if (image.isNotEmpty()) {
                        AsyncImage(
                            model = image,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                0f to Color(0x22000000),
                                0.55f to Color(0x66000000),
                                1f to Brand.Bg,
                            ),
                        ),
                    )
                    Column(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    ) {
                        Text(
                            meta.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Black,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RatingRow(
                        listOf(
                            meta.releaseInfo,
                            meta.runtime,
                            if (meta.rating.isEmpty()) "" else "★ ${meta.rating}",
                        ),
                    )
                    if (meta.genres.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            meta.genres.take(4).forEach { g -> MetricChip(g, Brand.Amber) }
                        }
                    }
                    if (meta.description.isNotEmpty()) {
                        Text(meta.description, color = Brand.Text, maxLines = 5, overflow = TextOverflow.Ellipsis)
                    }
                    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Brand.Orange)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!loading && meta.videos.isEmpty()) {
                            PillButton("▶ مشاهدة", Modifier.weight(1f)) {
                                vm.open(Screen.Streams(meta, meta.id, meta.name))
                            }
                        }
                        OutlinedButton(
                            onClick = { vm.toggleLibrary(meta) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(if (vm.inLibrary(meta)) "إزالة من مكتبتي" else "+ مكتبتي")
                        }
                    }
                }
            }
        }
        if (seasons.size > 1) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(seasons) { s ->
                        FilterChip(
                            selected = s == season,
                            onClick = { chosen = s },
                            label = { Text(if (s == 0) "حلقات خاصة" else "الموسم $s") },
                            shape = RoundedCornerShape(50),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Brand.Orange.copy(alpha = 0.2f),
                                selectedLabelColor = Brand.Orange,
                            ),
                        )
                    }
                }
            }
        }
        items(meta.videos.filter { it.season == season }) { video ->
            val label = if (video.episode > 0) "${video.episode}. ${video.title}" else video.title
            val watched = vm.history.any { it.videoId == video.id }
            Row(
                Modifier.fillMaxWidth().clickable {
                    vm.open(Screen.Streams(meta, video.id, "${meta.name} — $label"))
                }.padding(horizontal = 18.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.titleSmall, color = Brand.Text)
                    if (video.overview.isNotEmpty()) {
                        Text(
                            video.overview,
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.Muted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (watched) Text("●", color = Brand.Orange)
            }
        }
        item { Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {} }
    }
}

@Composable
fun StreamsScreen(vm: AppViewModel, screen: Screen.Streams) {
    val context = LocalContext.current
    LaunchedEffect(screen.videoId) { vm.loadStreams(screen.item.type, screen.videoId) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth()) {
                Text(screen.label, style = MaterialTheme.typography.titleMedium, color = Brand.Text)
                if (vm.loadingStreams) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp), color = Brand.Orange)
            }
        }
        if (!vm.loadingStreams && vm.streams.isEmpty()) {
            item { Hint("لا توجد مصادر. ثبّت إضافة توفر البث (stream) لهذا النوع من المحتوى.") }
        }
        items(vm.streams) { stream ->
            val torrent = stream.infoHash.isNotEmpty()
            val playable = stream.url.startsWith("http") || torrent
            Card(
                Modifier.fillMaxWidth().clickable {
                    if (playable) vm.open(Screen.Player(screen.item, screen.videoId, stream))
                    else openOutside(context, stream)
                },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Brand.Card),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            listOf(stream.addonName, stream.name).filter { it.isNotEmpty() }.joinToString(" · "),
                            color = Brand.Orange,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        if (torrent) MetricChip("TORRENT", Brand.Amber)
                        else if (stream.url.startsWith("http")) MetricChip("DIRECT", Brand.Orange)
                    }
                    if (stream.title.isNotEmpty()) {
                        Text(stream.title, style = MaterialTheme.typography.bodySmall, color = Brand.Muted)
                    }
                    Text(
                        when {
                            torrent -> "يشغّل داخل التطبيق بمحرك التورنت المدمج"
                            stream.url.startsWith("http") -> "يشغّل داخل المشغّل"
                            else -> "يفتح في تطبيق خارجي"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.Muted,
                    )
                }
            }
        }
    }
}

private fun openOutside(context: Context, stream: StreamItem) {
    val target = when {
        stream.url.isNotEmpty() -> stream.url
        stream.ytId.isNotEmpty() -> "https://www.youtube.com/watch?v=${stream.ytId}"
        stream.infoHash.isNotEmpty() -> Protocol.magnet(stream)
        else -> stream.externalUrl
    }
    val allowed = listOf("http", "https", "magnet", "rtsp", "rtmp", "stremio")
    val uri = Uri.parse(target)
    if (uri.scheme?.lowercase() !in allowed) {
        Toast.makeText(context, "رابط غير مدعوم", Toast.LENGTH_SHORT).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "لا يوجد تطبيق يفتح هذا الرابط", Toast.LENGTH_LONG).show()
    }
}
