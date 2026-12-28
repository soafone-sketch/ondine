package fr.ondine.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import fr.ondine.player.core.Track
import fr.ondine.player.data.Graph

@Composable
fun OndineRoot() {
    val account by Graph.account.collectAsStateWithLifecycle()
    if (account == null) LoginScreen() else MainScreen()
}

private val tabs = listOf(
    Triple("home", "Accueil", Icons.Rounded.Home),
    Triple("search", "Recherche", Icons.Rounded.Search),
    Triple("library", "Bibliothèque", Icons.Rounded.LibraryMusic),
)

@Composable
private fun MainScreen() {
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val message by Graph.messages.collectAsStateWithLifecycle()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var showCast by remember { mutableStateOf(false) }
    var menuTrack by remember { mutableStateOf<Track?>(null) }
    val entry by nav.currentBackStackEntryAsState()
    var tab by rememberSaveable { mutableStateOf("home") }
    val route = entry?.destination?.route
    LaunchedEffect(route) { if (tabs.any { it.first == route }) tab = route ?: tab }

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            Graph.messages.value = null
        }
    }

    CompositionLocalProvider(LocalNav provides nav, LocalTrackMenu provides { menuTrack = it }, LocalCastSheet provides { showCast = true }) {
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = Ink,
                bottomBar = {
                    Column {
                        MiniPlayer(onExpand = { expanded = true })
                        NavigationBar(containerColor = Deep) {
                            tabs.forEach { (target, label, icon) ->
                                NavigationBarItem(
                                    selected = tab == target,
                                    onClick = {
                                        if (tab == target) nav.popBackStack(target, inclusive = false)
                                        else nav.navigate(target) {
                                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                        tab = target
                                    },
                                    icon = { Icon(icon, null) },
                                    label = { Text(label) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                CompositionLocalProvider(LocalBars provides padding) {
                    NavHost(nav, startDestination = "home") {
                        composable("home") { HomeScreen() }
                        composable("search") { SearchScreen() }
                        composable("library") { LibraryScreen() }
                        composable("album/{id}") { AlbumScreen(it.arguments?.getString("id").orEmpty()) }
                        composable("artist/{id}") { ArtistScreen(it.arguments?.getString("id").orEmpty()) }
                        composable("playlist/{id}") { PlaylistScreen(it.arguments?.getString("id").orEmpty()) }
                        composable("playlist-edit/{id}") { PlaylistEditScreen(it.arguments?.getString("id").orEmpty()) }
                        composable("starred") { StarredScreen() }
                        composable("downloads") { DownloadsScreen() }
                        composable("settings") { SettingsScreen() }
                        composable("equalizer") { EqualizerScreen() }
                    }
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                BackHandler { expanded = false }
                PlayerScreen(onClose = { expanded = false })
            }
            SnackbarHost(snackbar, Modifier.align(androidx.compose.ui.Alignment.TopCenter).statusBars())
            if (showCast) CastSheet(onDismiss = { showCast = false })
            menuTrack?.let { track ->
                TrackMenu(track, onDismiss = { menuTrack = null }, onNavigate = { expanded = false })
            }
        }
    }
}
