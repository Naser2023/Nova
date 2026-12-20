package com.addonplayer.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.addonplayer.app.AppViewModel
import com.addonplayer.app.Screen

object Brand {
    val Orange = Color(0xFFFF7A18)
    val Amber = Color(0xFFFFB020)
    val Coral = Color(0xFFFF4E50)
    val Bg = Color(0xFF09090D)
    val Card = Color(0xFF14141B)
    val CardHigh = Color(0xFF1C1C26)
    val Text = Color(0xFFF5F5F7)
    val Muted = Color(0xFF9A9AA8)
}

private val colors = darkColorScheme(
    primary = Brand.Orange,
    onPrimary = Color(0xFF160A00),
    primaryContainer = Color(0xFF3A2410),
    onPrimaryContainer = Color(0xFFFFD9B8),
    secondary = Brand.Amber,
    onSecondary = Color(0xFF160A00),
    secondaryContainer = Color(0xFF2A2114),
    onSecondaryContainer = Color(0xFFFFE2B8),
    background = Brand.Bg,
    onBackground = Brand.Text,
    surface = Brand.Bg,
    onSurface = Brand.Text,
    surfaceVariant = Brand.CardHigh,
    onSurfaceVariant = Brand.Muted,
    surfaceContainer = Brand.Card,
    outline = Color(0xFF2A2A35),
)

private val typography = Typography(
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
)

@Composable
fun App(vm: AppViewModel) {
    MaterialTheme(colorScheme = colors, typography = typography) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            BackHandler(enabled = vm.stack.size > 1) { vm.back() }
            val screen = vm.stack.last()
            val holder = rememberSaveableStateHolder()
            if (screen is Screen.Player) {
                PlayerScreen(vm, screen)
            } else {
                Scaffold(containerColor = Brand.Bg, bottomBar = { BottomBar(vm) }) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        holder.SaveableStateProvider("${vm.stack.size}-${screen.hashCode()}") {
                            when (screen) {
                                Screen.Home -> HomeScreen(vm)
                                Screen.Search -> SearchScreen(vm)
                                Screen.Library -> LibraryScreen(vm)
                                Screen.Addons -> AddonsScreen(vm)
                                is Screen.Catalog -> CatalogScreen(vm, screen)
                                is Screen.Details -> DetailsScreen(vm, screen.item)
                                is Screen.Streams -> StreamsScreen(vm, screen)
                                is Screen.Player -> Unit
                            }
                        }
                    }
                }
            }
            if (vm.pendingInstall.isNotEmpty()) {
                AlertDialog(
                    onDismissRequest = { vm.pendingInstall = "" },
                    title = { Text("تثبيت إضافة؟") },
                    text = { Text(vm.pendingInstall) },
                    confirmButton = {
                        TextButton(onClick = {
                            vm.install(vm.pendingInstall)
                            vm.pendingInstall = ""
                            vm.tab(Screen.Addons)
                        }) { Text("تثبيت") }
                    },
                    dismissButton = {
                        TextButton(onClick = { vm.pendingInstall = "" }) { Text("إلغاء") }
                    },
                )
            }
        }
    }
}

@Composable
private fun BottomBar(vm: AppViewModel) {
    val tabs = listOf(
        Triple(Screen.Home, "الرئيسية", Icons.Filled.Home),
        Triple(Screen.Search, "بحث", Icons.Filled.Search),
        Triple(Screen.Library, "مكتبتي", Icons.Filled.Favorite),
        Triple(Screen.Addons, "الإضافات", Icons.Filled.Extension),
    )
    NavigationBar(containerColor = Color(0xFF0E0E15), tonalElevation = 0.dp) {
        tabs.forEach { (screen, label, icon) ->
            NavigationBarItem(
                selected = vm.stack.first() == screen,
                onClick = { vm.tab(screen) },
                icon = { Icon(icon, contentDescription = null) },
                label = { Text(label, fontWeight = FontWeight.SemiBold) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Brand.Orange,
                    selectedTextColor = Brand.Orange,
                    indicatorColor = Brand.Orange.copy(alpha = 0.16f),
                    unselectedIconColor = Color(0xFF7C8290),
                    unselectedTextColor = Color(0xFF7C8290),
                ),
            )
        }
    }
}
