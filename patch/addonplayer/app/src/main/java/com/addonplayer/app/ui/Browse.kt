package com.addonplayer.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.addonplayer.app.AppViewModel
import com.addonplayer.app.Screen
import com.addonplayer.app.core.MetaItem
import kotlinx.coroutines.CancellationException

@Composable
fun HomeScreen(vm: AppViewModel) {
    if (vm.rows.isEmpty() && vm.history.isEmpty()) {
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Hint(vm.message.ifEmpty { "لا توجد كتالوجات. ثبّت إضافة من تبويب الإضافات." })
            if (vm.addons.isEmpty()) Button(onClick = { vm.installDefault() }) { Text("تثبيت Cinemeta") }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 4.dp)) {
                Text(
                    "Playtorrio",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = Brand.Orange,
                )
                Text(
                    "أفلام و مسلسلات من إضافاتك",
                    style = MaterialTheme.typography.bodySmall,
                    color = Brand.Muted,
                )
            }
        }
        if (vm.history.isNotEmpty()) {
            item {
                Column(Modifier.fillMaxWidth()) {
                    SectionTitle("تابع المشاهدة", "مسح") { vm.clearHistory() }
                    PosterRow(vm.history.distinctBy { it.item.id }.map { it.item }) { vm.open(Screen.Details(it)) }
                }
            }
        }
        items(vm.rows) { row ->
            Column(Modifier.fillMaxWidth()) {
                SectionTitle("${row.catalog.name} · ${typeName(row.catalog.type)}", "الكل") {
                    vm.open(Screen.Catalog(row.addon, row.catalog))
                }
                when {
                    row.loading -> LinearProgressIndicator(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                        color = Brand.Orange,
                    )
                    row.error.isNotEmpty() -> Hint("تعذر التحميل من ${row.addon.name}: ${row.error}")
                    else -> PosterRow(row.items) { vm.open(Screen.Details(it)) }
                }
            }
        }
        if (vm.rows.any { it.error.isNotEmpty() }) {
            item { TextButton(onClick = { vm.loadHome() }) { Text("إعادة المحاولة") } }
        }
        item { Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {} }
    }
}

@Composable
private fun SectionTitle(title: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(action, color = Brand.Orange) }
    }
}

@Composable
private fun PosterRow(items: List<MetaItem>, onClick: (MetaItem) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { it.type + it.id }) { item -> Poster(item, Modifier.width(112.dp)) { onClick(item) } }
    }
}

@Composable
fun SearchScreen(vm: AppViewModel) {
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = vm.query,
            onValueChange = { vm.query = it },
            placeholder = { Text("ابحث عن فيلم أو مسلسل") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search() }),
            modifier = Modifier.fillMaxWidth().padding(14.dp),
        )
        if (vm.searching) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Brand.Orange)
        PosterGrid(vm.results) { vm.open(Screen.Details(it)) }
    }
}

@Composable
fun LibraryScreen(vm: AppViewModel) {
    if (vm.library.isEmpty()) Hint("مكتبتك فارغة. أضف عناصر من صفحة التفاصيل.")
    else PosterGrid(vm.library) { vm.open(Screen.Details(it)) }
}

@Composable
fun CatalogScreen(vm: AppViewModel, screen: Screen.Catalog) {
    val catalog = screen.catalog
    var genre by rememberSaveable(catalog.id, catalog.type) { mutableStateOf("") }
    val key = "${screen.addon.url}|${catalog.type}|${catalog.id}|$genre"
    var list by remember(key) { mutableStateOf(vm.catalogCache[key].orEmpty()) }
    var request by remember(key) { mutableStateOf(0) }
    var loading by remember(key) { mutableStateOf(false) }
    var more by remember(key) { mutableStateOf("skip" in catalog.supported && list.isNotEmpty()) }
    var error by remember(key) { mutableStateOf("") }

    LaunchedEffect(key, request) {
        if (request == 0 && list.isNotEmpty()) return@LaunchedEffect
        loading = true
        error = ""
        val extra = buildMap {
            if (genre.isNotEmpty()) put("genre", genre)
            if (list.isNotEmpty()) put("skip", list.size.toString())
        }
        try {
            val next = vm.catalogPage(screen.addon, catalog, extra)
            val merged = (list + next).distinctBy { it.id }
            more = "skip" in catalog.supported && merged.size > list.size
            list = merged
            vm.catalogCache[key] = merged
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "خطأ"
        }
        loading = false
    }

    Column(Modifier.fillMaxSize()) {
        Text(
            catalog.name,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp),
        )
        if (catalog.genres.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(catalog.genres) { g ->
                    FilterChip(
                        selected = g == genre,
                        onClick = { genre = if (g == genre) "" else g },
                        label = { Text(g) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Brand.Orange.copy(alpha = 0.2f),
                            selectedLabelColor = Brand.Orange,
                        ),
                    )
                }
            }
        }
        if (error.isNotEmpty()) Hint("تعذر التحميل: $error")
        PosterGrid(list, Modifier.weight(1f)) { vm.open(Screen.Details(it)) }
        if (loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).padding(8.dp), color = Brand.Orange)
        else if (more) TextButton(onClick = { request++ }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
            Text("تحميل المزيد", color = Brand.Orange)
        }
    }
}
