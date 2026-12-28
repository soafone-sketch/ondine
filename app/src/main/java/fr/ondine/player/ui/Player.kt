package fr.ondine.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import fr.ondine.player.core.Track
import fr.ondine.player.core.formatDuration
import fr.ondine.player.data.Graph
import kotlinx.coroutines.delay

/** Position de lecture, rafraîchie tant que l'écran est affiché. */
@Composable
private fun rememberPosition(trackId: String?, playing: Boolean): Long {
    var position by remember(trackId) { mutableLongStateOf(Graph.player.positionMs) }
    LaunchedEffect(trackId, playing) {
        while (true) {
            position = Graph.player.positionMs
            delay(if (playing) 400 else 1500)
        }
    }
    return position
}

@Composable
fun MiniPlayer(onExpand: () -> Unit) {
    val state by Graph.player.state.collectAsStateWithLifecycle()
    val track = state.track ?: return
    val devices by Graph.cast.devices.collectAsStateWithLifecycle()
    val device = devices.firstOrNull { it.connected }
    val position = rememberPosition(track.id, state.playing)
    val duration = Graph.player.durationMs
    Column(Modifier.fillMaxWidth().background(Raised).clickable(onClickLabel = "Ouvrir le lecteur", onClick = onExpand)) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(Deep)) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f).background(Apricot))
        }
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(track.coverArt, Modifier.size(44.dp), size = 150, shape = RoundedCornerShape(6.dp))
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (device != null) "Sur ${device.name}" else track.artist,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (device != null) Lagoon else Mist, style = MaterialTheme.typography.bodySmall,
                )
            }
            PlayPause(state.playing, state.loading, 28)
            IconButton(onClick = { Graph.player.next() }) { Icon(Icons.Rounded.SkipNext, "Titre suivant") }
        }
    }
}

@Composable
private fun PlayPause(playing: Boolean, loading: Boolean, size: Int, tint: Color = Foam) {
    IconButton(onClick = { Graph.player.toggle() }) {
        if (loading) CircularProgressIndicator(Modifier.size((size - 4).dp), color = tint, strokeWidth = 2.dp)
        else Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Lecture", Modifier.size(size.dp), tint = tint)
    }
}

@Composable
fun PlayerScreen(onClose: () -> Unit) {
    val state by Graph.player.state.collectAsStateWithLifecycle()
    val stars by Graph.stars.collectAsStateWithLifecycle()
    val eq by Graph.eq.collectAsStateWithLifecycle()
    val castQueue by Graph.castQueue.collectAsStateWithLifecycle()
    val menu = LocalTrackMenu.current
    val nav = LocalNav.current
    var showQueue by remember { mutableStateOf(false) }
    val track = state.track
    LaunchedEffect(track == null) { if (track == null) onClose() }
    if (track == null) return
    val position = rememberPosition(track.id, state.playing)
    val duration = Graph.player.durationMs.coerceAtLeast(1)
    var dragging by remember(track.id) { mutableStateOf<Float?>(null) }
    val starred = Graph.isStarred(track, stars)

    // Surface intercepte les touchers : rien ne traverse vers l'écran du dessous.
    Surface(Modifier.fillMaxSize(), color = Ink) {
        Cover(track.coverArt, Modifier.fillMaxWidth().fillMaxHeight(0.6f), size = 100, shape = RoundedCornerShape(0.dp))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Ink.copy(alpha = 0.82f), 0.6f to Ink)))
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp)) {
            var pulled by remember { mutableFloatStateOf(0f) }
            Column(
                Modifier.weight(1f).pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { pulled = 0f },
                        onDragEnd = { if (pulled > 120.dp.toPx()) onClose() },
                    ) { change, amount ->
                        change.consume()
                        pulled += amount
                    }
                },
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Réduire le lecteur") }
                    Text(track.album, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, color = Mist,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    CastButton()
                    IconButton(onClick = { menu(track) }) { Icon(Icons.Rounded.MoreVert, "Options") }
                }
                Box(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                    Cover(track.coverArt, Modifier.aspectRatio(1f), size = 800, shape = RoundedCornerShape(18.dp))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, color = Mist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = { Graph.toggleStar(track) }) {
                    Icon(
                        if (starred) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        if (starred) "Retirer des favoris" else "Ajouter aux favoris",
                        tint = if (starred) Apricot else Foam,
                    )
                }
            }
            Slider(
                value = dragging ?: (position.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = { dragging = it },
                onValueChangeFinished = {
                    dragging?.let { Graph.player.seek((it * duration).toLong()) }
                    dragging = null
                },
                modifier = Modifier.padding(top = 10.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val shown = dragging?.let { (it * duration).toLong() } ?: position
                Text(formatDuration((shown / 1000).toInt()), color = Mist, style = MaterialTheme.typography.bodySmall)
                Text(formatDuration((duration / 1000).toInt()), color = Mist, style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                // Sur Chromecast, la file est déjà dans son ordre de lecture.
                IconButton(onClick = { Graph.player.toggleShuffle() }, enabled = castQueue == null) {
                    Icon(Icons.Rounded.Shuffle, if (state.shuffle) "Désactiver l'aléatoire" else "Activer l'aléatoire", tint = if (castQueue != null) Mist.copy(alpha = 0.35f) else if (state.shuffle) Apricot else Mist)
                }
                IconButton(onClick = { Graph.player.previous() }) { Icon(Icons.Rounded.SkipPrevious, "Titre précédent", Modifier.size(38.dp)) }
                Box(Modifier.size(72.dp).background(Apricot, CircleShape), contentAlignment = Alignment.Center) {
                    PlayPause(state.playing, state.loading, 42, Ink)
                }
                IconButton(onClick = { Graph.player.next() }) { Icon(Icons.Rounded.SkipNext, "Titre suivant", Modifier.size(38.dp)) }
                IconButton(onClick = { Graph.player.cycleRepeat() }) {
                    Icon(
                        if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        when (state.repeat) {
                            Player.REPEAT_MODE_ONE -> "Répétition du titre"
                            Player.REPEAT_MODE_ALL -> "Répétition de la file"
                            else -> "Répétition désactivée"
                        },
                        tint = if (state.repeat == Player.REPEAT_MODE_OFF) Mist else Apricot,
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { onClose(); nav.navigate("equalizer") { launchSingleTop = true } }) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = if (eq.enabled) Lagoon else Mist)
                    Spacer(Modifier.width(8.dp))
                    val name = eq.presets.firstOrNull { it.id == eq.presetId }?.name ?: "Personnalisé"
                    Text(if (eq.enabled) name else "Égaliseur", color = if (eq.enabled) Lagoon else Mist)
                }
                TextButton(onClick = { showQueue = true }) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = Mist)
                    Spacer(Modifier.width(8.dp))
                    Text("File d'attente", color = Mist)
                }
            }
        }
    }
    if (showQueue) QueueSheet(onDismiss = { showQueue = false })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(onDismiss: () -> Unit) {
    val state by Graph.player.state.collectAsStateWithLifecycle()
    val start = remember { state.queue.indexOfFirst { it.index == state.index }.coerceAtLeast(0) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Deep) {
        Text("File d'attente", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(Modifier.fillMaxHeight(0.85f), state = rememberLazyListState(start)) {
            itemsIndexed(state.queue) { _, entry ->
                TrackRow(entry.track, onClick = { Graph.player.jumpTo(entry.index) }) {
                    IconButton(onClick = { Graph.player.removeFromQueue(entry.index) }) {
                        Icon(Icons.Rounded.Close, "Retirer ${entry.track.title} de la file", tint = Mist)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackMenu(track: Track, onDismiss: () -> Unit, onNavigate: () -> Unit) {
    val nav = LocalNav.current
    val stars by Graph.stars.collectAsStateWithLifecycle()
    val downloads by Graph.downloaded.collectAsStateWithLifecycle()
    var choosePlaylist by remember { mutableStateOf(false) }
    val starred = Graph.isStarred(track, stars)

    if (choosePlaylist) {
        AddToPlaylistDialog(listOf(track), onDismiss)
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Deep) {
        ItemRow(track.title, track.artist, track.coverArt) {}
        MenuItem(Icons.Rounded.SkipNext, "Lire ensuite") { Graph.player.playNext(track); onDismiss() }
        MenuItem(Icons.AutoMirrored.Rounded.QueueMusic, "Ajouter à la file") { Graph.player.enqueue(listOf(track)); onDismiss() }
        MenuItem(if (starred) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (starred) "Retirer des favoris" else "Ajouter aux favoris") {
            Graph.toggleStar(track); onDismiss()
        }
        MenuItem(Icons.AutoMirrored.Rounded.PlaylistAdd, "Ajouter à une playlist") { choosePlaylist = true }
        if (downloads.containsKey(track.id)) MenuItem(Icons.Rounded.Delete, "Retirer du téléphone") { Graph.removeDownloads(listOf(track.id)); onDismiss() }
        else MenuItem(Icons.Rounded.Download, "Télécharger sur le téléphone") { Graph.download(listOf(track)); onDismiss() }
        track.albumId?.let { id -> MenuItem(Icons.Rounded.Album, "Voir l'album") { onNavigate(); onDismiss(); nav.open("album", id) } }
        track.artistId?.let { id -> MenuItem(Icons.Rounded.Person, "Voir l'artiste") { onNavigate(); onDismiss(); nav.open("artist", id) } }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MenuItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Mist)
        Spacer(Modifier.width(18.dp))
        Text(label)
    }
}
