package com.addonplayer.app.ui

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.addonplayer.app.core.MetaItem

@Composable
fun Poster(item: MetaItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .background(Brand.CardHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (item.poster.isEmpty()) {
                Text(item.name, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
            } else {
                AsyncImage(
                    model = item.poster,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (item.rating.isNotEmpty()) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        "★ ${item.rating}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Brand.Amber,
                    )
                }
            }
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().aspectRatio(2.6f)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                        ),
                    ),
            )
        }
        Text(
            item.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall,
            color = Brand.Text,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (item.releaseInfo.isNotEmpty()) {
            Text(
                item.releaseInfo,
                maxLines = 1,
                style = MaterialTheme.typography.bodySmall,
                color = Brand.Muted,
            )
        }
    }
}

@Composable
fun PosterGrid(items: List<MetaItem>, modifier: Modifier = Modifier, onClick: (MetaItem) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(108.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(items, key = { it.type + it.id }) { item -> Poster(item) { onClick(item) } }
    }
}

@Composable
fun Hint(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun GradientTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.headlineSmall,
        color = Brand.Text,
        modifier = modifier,
    )
}

@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(Brand.Amber, Brand.Orange, Brand.Coral)))
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = Color(0xFF160A00))
    }
}

@Composable
fun MetricChip(text: String, color: Color = Brand.Amber) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp))
            .background(Brand.CardHigh)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
fun RatingRow(facts: List<String>) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        facts.forEachIndexed { index, fact ->
            if (fact.isNotEmpty()) {
                if (index > 0) Text("·", color = Brand.Muted)
                Text(
                    fact,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (fact.startsWith("★")) Brand.Amber else Brand.Text,
                )
            }
        }
    }
}

fun typeName(type: String) = when (type) {
    "movie" -> "أفلام"
    "series" -> "مسلسلات"
    "tv" -> "قنوات"
    "channel" -> "قنوات"
    else -> type
}
