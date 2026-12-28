package fr.ondine.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.ondine.player.core.Album
import fr.ondine.player.core.DownloadStatus
import fr.ondine.player.core.Results
import fr.ondine.player.core.Track
import fr.ondine.player.core.formatLength
import fr.ondine.player.core.humanError
import fr.ondine.player.data.Graph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class HomeData(val rows: List<Pair<String, List<Album>>>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val loader = rememberLoad("home") {
        coroutineScope {
            val sections = listOf(
                "Écoutés récemment" to "recent", "Ajoutés récemment" to "newest",
                "Tes plus écoutés" to "frequent", "À redécouvrir" to "random",
            ).map { (title, type) -> title to async { Graph.requireClient().albums(type) } }
            HomeData(sections.map { (title, albums) -> title to albums.await() }.filter { it.second.isNotEmpty() })
        }
    }
    LoadBox(loader) { home ->
        PullToRefreshBox(isRefreshing = loader.loading && loader.tick > 0, onRefresh = { loader.reload() }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = LocalBars.current) {
                item {
                    Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Accueil", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                        CastButton()
                        IconButton(onClick = { nav.navigate("equalizer") }) { Icon(Icons.Rounded.GraphicEq, "Égaliseur") }
                        IconButton(onClick = { nav.navigate("settings") }) { Icon(Icons.Rounded.Settings, "Réglages") }
                    }
                }
                item {
                    Row(
                        Modifier.padding(horizontal = 20.dp, vertical = 14.dp).fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brush.horizontalGradient(listOf(Apricot, Color(0xFFF08A7B))))
                            .clickable {
                                scope.launch {
                                    try {
                                        val tracks = withContext(Dispatchers.IO) { Graph.requireClient().randomTracks() }
                                        Graph.player.play(tracks)
                                    } catch (e: java.io.IOException) {
                                        Graph.messages.value = humanError(e)
                                    }
                                }
                            }
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Au fil de l'eau", style = MaterialTheme.typography.headlineMedium, color = Ink)
                            Text("100 titres au hasard dans ta musique", color = Ink)
                        }
                        Box(Modifier.size(52.dp).background(Ink, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.PlayArrow, "Lancer", tint = Apricot, modifier = Modifier.size(30.dp))
                        }
                    }
                }
                items(home.rows) { (title, albums) ->
                    SectionTitle(title)
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) { items(albums) { AlbumCard(it, Modifier.width(148.dp)) } }
                }
                if (home.rows.isEmpty()) item {
                    Text("Ta bibliothèque est vide. Ajoute de la musique sur ton serveur, puis tire vers le bas pour actualiser.",
                        Modifier.padding(20.dp), color = Mist)
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
fun SearchScreen() {
    val nav = LocalNav.current
    val keyboard = LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<Results?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(query) {
        if (query.isBlank()) { results = null; error = null; return@LaunchedEffect }
        delay(300)
        try {
            results = withContext(Dispatchers.IO) { Graph.requireClient().search(query.trim()) }
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Sans réseau, on cherche au moins dans les morceaux téléchargés.
            val local = Graph.downloaded.value.values.filter { it.status == DownloadStatus.DONE }.map { it.track }
                .filter { t -> listOf(t.title, t.artist, t.album).any { it.contains(query.trim(), ignoreCase = true) } }
            results = Results(tracks = local)
            error = humanError(e) + " Résultats limités à tes téléchargements."
        }
    }

    val bars = LocalBars.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = bars) {
        item {
            Text("Recherche", Modifier.padding(start = 20.dp, top = 12.dp), style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(20.dp), singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Titre, album ou artiste") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Effacer") }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            )
        }
        error?.let { item { Text(it, Modifier.padding(horizontal = 20.dp), color = Mist) } }
        val r = results
        if (r != null) {
            if (r.isEmpty) item { Text("Aucun résultat pour « ${query.trim()} ».", Modifier.padding(20.dp), color = Mist) }
            items(r.artists) { a ->
                ItemRow(a.name, "Artiste", a.coverArt, round = true) { nav.open("artist", a.id) }
            }
            if (r.albums.isNotEmpty()) item {
                SectionTitle("Albums")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(r.albums) { AlbumCard(it, Modifier.width(132.dp)) }
                }
            }
            if (r.tracks.isNotEmpty()) item { SectionTitle("Titres") }
            itemsIndexed(r.tracks) { i, t -> TrackRow(t, onClick = { Graph.player.play(r.tracks, i) }) }
        }
    }
}

private val sorts = listOf(
    "newest" to "Récents", "alphabeticalByName" to "A à Z", "alphabeticalByArtist" to "Par artiste", "frequent" to "Plus écoutés",
)

@Composable
fun LibraryScreen() {
    var section by rememberSaveable { mutableStateOf("Playlists") }
    val nav = LocalNav.current
    val bars = LocalBars.current
    val below = PaddingValues(bottom = bars.calculateBottomPadding() + 16.dp)
    Column(Modifier.fillMaxSize().padding(top = bars.calculateTopPadding())) {
        Text("Bibliothèque", Modifier.padding(start = 20.dp, top = 12.dp), style = MaterialTheme.typography.headlineMedium)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Playlists", "Albums", "Artistes").forEach {
                FilterChip(selected = section == it, onClick = { section = it }, label = { Text(it) })
            }
        }
        when (section) {
            "Albums" -> AlbumGrid(below)
            "Artistes" -> LoadBox(rememberLoad("artists") { Graph.requireClient().artists() }) { artists ->
                LazyColumn(Modifier.fillMaxSize(), contentPadding = below) {
                    items(artists) { a -> ItemRow(a.name, count(a.albumCount, "album"), a.coverArt, round = true) { nav.open("artist", a.id) } }
                }
            }
            else -> {
                val playlists = rememberLoad("playlists") { Graph.requireClient().playlists() }
                var creating by remember { mutableStateOf(false) }
                if (creating) NewPlaylistDialog(onDismiss = { creating = false })
                LazyColumn(Modifier.fillMaxSize(), contentPadding = below) {
                    item { ShortcutRow(Icons.Rounded.Favorite, "Favoris", Apricot) { nav.navigate("starred") } }
                    item { ShortcutRow(Icons.Rounded.DownloadDone, "Téléchargés", Lagoon) { nav.navigate("downloads") } }
                    item { ShortcutRow(Icons.Rounded.Add, "Nouvelle playlist", Foam) { creating = true } }
                    items(playlists.data.orEmpty()) { p ->
                        ItemRow(p.name, "${count(p.songCount, "titre")} · ${formatLength(p.duration)}", p.coverArt) { nav.open("playlist", p.id) }
                    }
                    if (playlists.data == null) playlists.error?.let { e ->
                        item {
                            Text(e, Modifier.padding(20.dp), color = Mist)
                            TextButton(onClick = { playlists.reload() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Réessayer") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).background(Raised, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint)
        }
        Spacer(Modifier.width(14.dp))
        Text(title)
    }
}

private const val PAGE = 60

@Composable
private fun AlbumGrid(padding: PaddingValues) {
    var sort by rememberSaveable { mutableStateOf("newest") }
    val first = rememberLoad("albums-$sort") { Graph.requireClient().albums(sort, PAGE) }
    var more by remember(sort) { mutableStateOf<List<Album>>(emptyList()) }
    var finished by remember(sort) { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        sorts.forEach { (id, label) ->
            TextButton(onClick = { sort = id }) { Text(label, color = if (sort == id) Apricot else Mist) }
        }
    }
    LoadBox(first) { page ->
        val all = page + more
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = padding.calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(all) { AlbumCard(it) }
            if (!finished && all.size >= PAGE) item {
                LaunchedEffect(sort, all.size) {
                    try {
                        val next = withContext(Dispatchers.IO) { Graph.requireClient().albums(sort, PAGE, all.size) }
                        if (next.size < PAGE) finished = true
                        more = more + next
                    } catch (e: java.io.IOException) {
                        finished = true
                    }
                }
                Spacer(Modifier.height(60.dp))
            }
        }
    }
}

@Composable
fun AlbumScreen(id: String) {
    val nav = LocalNav.current
    LoadBox(rememberLoad("album-$id") { Graph.requireClient().album(id) }) { album ->
        val info = listOfNotNull(
            album.year.takeIf { it > 0 }?.toString(), count(album.tracks.size, "titre"), formatLength(album.duration),
        ).joinToString(" · ")
        var adding by remember { mutableStateOf(false) }
        if (adding) AddToPlaylistDialog(album.tracks, onDismiss = { adding = false })
        TrackListScreen(album.name, info, album.coverArt, album.tracks, numbered = true, artist = album.artist,
            actions = {
                IconButton(onClick = { adding = true }) { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Ajouter l'album à une playlist") }
            },
            onArtist = album.artistId?.let { a -> { nav.open("artist", a) } })
    }
}

@Composable
fun StarredScreen() = LoadBox(rememberLoad("starred") { Graph.requireClient().starred() }) { r ->
    val stars by Graph.stars.collectAsStateWithLifecycle()
    val tracks = r.tracks.filter { Graph.isStarred(it, stars) }
    if (tracks.isEmpty()) Message("Pas encore de favoris", "Touche le cœur d'un titre pour le retrouver ici.")
    else TrackListScreen("Favoris", count(tracks.size, "titre"), tracks.first().coverArt, tracks)
}

@Composable
fun DownloadsScreen() {
    val downloads by Graph.downloaded.collectAsStateWithLifecycle()
    val done = downloads.values.filter { it.status == DownloadStatus.DONE }.map { it.track }
    val others = downloads.values.filter { it.status != DownloadStatus.DONE }
    if (downloads.isEmpty()) {
        Message("Rien de téléchargé", "Télécharge un album ou une playlist pour l'écouter sans connexion.")
        return
    }
    val failed = others.filter { it.status == DownloadStatus.FAILED }.map { it.track }
    val waiting = others.size - failed.size
    val info = listOfNotNull(
        count(done.size, "titre"),
        waiting.takeIf { it > 0 }?.let { "$it en attente" },
        failed.size.takeIf { it > 0 }?.let { count(it, "échec") },
    ).joinToString(" · ")
    TrackListScreen("Téléchargés", info, null, done, downloadable = false, extra = others.map { it.track },
        onRetry = if (failed.isEmpty()) null else ({ Graph.download(failed) }))
}

/** Écran commun aux albums, playlists, favoris et téléchargements. */
@Composable
internal fun TrackListScreen(
    title: String, info: String, cover: String?, tracks: List<Track>,
    numbered: Boolean = false, artist: String? = null, onArtist: (() -> Unit)? = null,
    downloadable: Boolean = true, extra: List<Track> = emptyList(), onRetry: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}, hint: String? = null,
) {
    val downloads by Graph.downloaded.collectAsStateWithLifecycle()
    val allSaved = tracks.isNotEmpty() && tracks.all { downloads[it.id]?.status == DownloadStatus.DONE }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = LocalBars.current) {
        item {
            BackBar("") {
                actions()
                if (downloadable && tracks.isNotEmpty()) IconButton(onClick = {
                    if (allSaved) Graph.removeDownloads(tracks.map { it.id }) else Graph.download(tracks)
                }) {
                    Icon(
                        if (allSaved) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                        if (allSaved) "Retirer du téléphone" else "Tout télécharger",
                        tint = if (allSaved) Lagoon else Foam,
                    )
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (cover != null) {
                    Cover(cover, Modifier.size(220.dp), size = 800, shape = RoundedCornerShape(14.dp))
                    Spacer(Modifier.height(18.dp))
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (artist != null) TextButton(onClick = { onArtist?.invoke() }, enabled = onArtist != null) { Text(artist) }
                Text(info, color = Mist, style = MaterialTheme.typography.bodyMedium)
                Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { Graph.player.play(tracks) }, enabled = tracks.isNotEmpty(), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Écouter")
                    }
                    FilledTonalButton(onClick = { Graph.player.play(tracks, shuffle = true) }, enabled = tracks.isNotEmpty(), modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Aléatoire")
                    }
                }
                if (hint != null) Text(hint, color = Mist, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (onRetry != null) TextButton(onClick = onRetry) { Text("Relancer les téléchargements échoués") }
            }
        }
        val discs = tracks.map { it.disc }.distinct().size > 1
        itemsIndexed(tracks) { i, t ->
            if (numbered && discs && (i == 0 || tracks[i - 1].disc != t.disc)) SectionTitle("Disque ${t.disc}")
            TrackRow(t, onClick = { Graph.player.play(tracks, i) }, number = if (numbered) t.number else null)
        }
        items(extra) { t -> TrackRow(t, onClick = { Graph.player.play(listOf(t)) }) }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

@Composable
fun ArtistScreen(id: String) = LoadBox(rememberLoad("artist-$id") { Graph.requireClient().artist(id) }) { artist ->
    val scope = rememberCoroutineScope()
    val bars = LocalBars.current
    fun shuffle() {
        scope.launch {
            try {
                val tracks = withContext(Dispatchers.IO) { artist.albums.flatMap { Graph.requireClient().album(it.id).tracks } }
                Graph.player.play(tracks, shuffle = true)
            } catch (e: java.io.IOException) {
                Graph.messages.value = humanError(e)
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(top = bars.calculateTopPadding())) {
        BackBar(artist.name)
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = bars.calculateBottomPadding() + 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Cover(artist.coverArt, Modifier.size(170.dp), size = 600, shape = CircleShape)
                    Text(count(artist.albums.size, "album"), Modifier.padding(vertical = 12.dp), color = Mist)
                    Button(onClick = { shuffle() }) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Écouter en aléatoire")
                    }
                }
            }
            items(artist.albums.sortedByDescending { it.year }) { AlbumCard(it) }
        }
    }
}
