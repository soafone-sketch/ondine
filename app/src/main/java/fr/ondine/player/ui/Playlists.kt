package fr.ondine.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import fr.ondine.player.core.Playlist
import fr.ondine.player.core.Track
import fr.ondine.player.core.formatDuration
import fr.ondine.player.core.formatLength
import fr.ondine.player.core.humanError
import fr.ondine.player.data.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private fun canEdit(p: Playlist) = p.editableBy(Graph.account.value?.user)

@Composable
fun PlaylistScreen(id: String) {
    val nav = LocalNav.current
    LoadBox(rememberLoad("playlist-$id") { Graph.requireClient().playlist(id) }) { p ->
        TrackListScreen(
            p.name, "${count(p.tracks.size, "titre")} · ${formatLength(p.duration)}", p.coverArt.takeIf { p.tracks.isNotEmpty() }, p.tracks,
            actions = {
                if (canEdit(p)) IconButton(onClick = { nav.open("playlist-edit", id) }) { Icon(Icons.Rounded.Edit, "Modifier la playlist") }
            },
            hint = if (p.tracks.isEmpty()) "Cette playlist est vide. Pour ajouter un titre, touche ⋮ à côté de lui, puis « Ajouter à une playlist »." else null,
        )
    }
}

/** Une ligne garde son identité pendant les déplacements, même si un titre figure deux fois. */
private data class EditRow(val key: Int, val track: Track)

private val ROW_HEIGHT = 64.dp

@Composable
fun PlaylistEditScreen(id: String) {
    // Toujours relue du serveur : on ne modifie pas une copie périmée.
    val loader = rememberLoad("playlist-edit-$id") {
        Graph.requireClient().playlist(id)
    }
    if (loader.loading) LoadBox(Loader<Playlist>(null)) {}
    else LoadBox(loader) { p -> Editor(p) }
}

@Composable
private fun Editor(playlist: Playlist) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val original = remember(playlist) { playlist.tracks.mapIndexed { i, t -> EditRow(i, t) } }
    var rows by remember(playlist) { mutableStateOf(original) }
    var name by remember(playlist) { mutableStateOf(playlist.name) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    val changed = rows != original || name.trim() != playlist.name

    fun leave() { if (changed) confirmLeave = true else nav.popBackStack() }
    BackHandler(enabled = changed) { confirmLeave = true }

    fun move(from: Int, to: Int) {
        if (from !in rows.indices || to !in rows.indices) return
        rows = rows.toMutableList().also { it.add(to, it.removeAt(from)) }
    }

    fun save() {
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val client = Graph.requireClient()
                    if (rows != original) {
                        val now = client.playlist(playlist.id)
                        if (now.tracks.map { it.id } != playlist.tracks.map { it.id }) throw ChangedElsewhere()
                        client.setPlaylistTracks(playlist.id, now.tracks.size, rows.map { it.track.id })
                    }
                    if (name.trim() != playlist.name) client.renamePlaylist(playlist.id, name.trim())
                }
                Graph.cache.remove("playlist-${playlist.id}")
                Graph.messages.value = "Playlist enregistrée"
                nav.popBackStack()
            } catch (e: ChangedElsewhere) {
                Graph.messages.value = "Cette playlist a été modifiée ailleurs entre-temps. Rouvre-la avant de la changer."
            } catch (e: IOException) {
                Graph.messages.value = "Non enregistré. " + humanError(e)
            }
            busy = false
        }
    }

    fun delete() {
        busy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { Graph.requireClient().deletePlaylist(playlist.id) }
                forgetPlaylist(playlist.id)
                Graph.messages.value = "Playlist supprimée"
                nav.popBackStack("library", inclusive = false) || nav.popBackStack()
            } catch (e: IOException) {
                Graph.messages.value = "Non supprimée. " + humanError(e)
            }
            busy = false
        }
    }

    val list = rememberLazyListState()
    var draggedKey by remember { mutableStateOf<Int?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }

    Column(Modifier.fillMaxSize().padding(LocalBars.current)) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { leave() }) { Icon(Icons.Rounded.Close, "Fermer sans enregistrer") }
            Text("Modifier", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { confirmDelete = true }, enabled = !busy) { Icon(Icons.Rounded.Delete, "Supprimer la playlist") }
            TextButton(onClick = { save() }, enabled = changed && name.isNotBlank() && !busy) { Text("Enregistrer") }
        }
        OutlinedTextField(
            name, { name = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            singleLine = true, label = { Text("Nom") },
        )
        LazyColumn(Modifier.fillMaxSize(), state = list) {
            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                val dragged = draggedKey == row.key
                Row(
                    Modifier.fillMaxWidth().height(ROW_HEIGHT)
                        .zIndex(if (dragged) 1f else 0f)
                        .graphicsLayer { translationY = if (draggedKey == row.key) offset else 0f }
                        .background(if (dragged) Raised else Ink, RoundedCornerShape(10.dp))
                        .semantics {
                            customActions = listOf(
                                CustomAccessibilityAction("Monter") { move(index, index - 1); true },
                                CustomAccessibilityAction("Descendre") { move(index, index + 1); true },
                            )
                        },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(56.dp).pointerInput(row.key) {
                            val height = ROW_HEIGHT.toPx()
                            detectDragGestures(
                                onDragStart = { draggedKey = row.key; offset = 0f },
                                onDragEnd = { draggedKey = null; offset = 0f },
                                onDragCancel = { draggedKey = null; offset = 0f },
                            ) { change, amount ->
                                change.consume()
                                offset += amount.y
                                val from = rows.indexOfFirst { it.key == row.key }
                                val steps = (offset / height).let { if (it > 0.5f) 1 else if (it < -0.5f) -1 else 0 }
                                if (steps != 0 && from + steps in rows.indices) {
                                    // Sinon la liste suit son premier titre visible quand on le déplace.
                                    list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
                                    move(from, from + steps)
                                    offset -= steps * height
                                }
                                // Près d'un bord, la liste défile avec le doigt.
                                val layout = list.layoutInfo
                                val item = layout.visibleItemsInfo.firstOrNull { it.key == row.key }
                                if (item != null) {
                                    val top = item.offset + offset
                                    val push = when {
                                        top < layout.viewportStartOffset + height / 2 && amount.y <= 0 -> -height / 3
                                        top + item.size > layout.viewportEndOffset - height / 2 && amount.y >= 0 -> height / 3
                                        else -> 0f
                                    }
                                    if (push != 0f) scope.launch { offset += list.scrollBy(push) }
                                }
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Rounded.DragHandle, "Déplacer ${row.track.title}", tint = Mist) }
                    Cover(row.track.coverArt, Modifier.size(44.dp), size = 150, shape = RoundedCornerShape(6.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(row.track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${row.track.artist} · ${formatDuration(row.track.duration)}",
                            color = Mist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { rows = rows.filter { it.key != row.key } }) {
                        Icon(Icons.Rounded.Close, "Retirer ${row.track.title}", tint = Mist)
                    }
                }
            }
        }
    }

    if (confirmDelete) Confirm(
        "Supprimer « ${playlist.name} » ?",
        "Elle disparaîtra du serveur, sur tous tes appareils. Les titres, eux, restent dans ta bibliothèque.",
        "Supprimer", { confirmDelete = false },
    ) { delete() }
    if (confirmLeave) Confirm(
        "Abandonner les modifications ?", "Elles ne sont pas encore enregistrées.", "Abandonner", { confirmLeave = false },
    ) { nav.popBackStack() }
}

private class ChangedElsewhere : IOException()

@Suppress("UNCHECKED_CAST")
private fun forgetPlaylist(id: String) {
    Graph.cache.remove("playlist-$id")
    (Graph.cache["playlists"] as? List<Playlist>)?.let { list -> Graph.cache["playlists"] = list.filter { it.id != id } }
}

@Composable
fun NewPlaylistDialog(onDismiss: () -> Unit) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Deep,
        title = { Text("Nouvelle playlist") },
        text = {
            OutlinedTextField(
                name, { name = it }, singleLine = true, label = { Text("Nom") }, isError = error != null,
                supportingText = { error?.let { Text(it) } },
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val created = withContext(Dispatchers.IO) { Graph.requireClient().createPlaylist(name.trim()) }
                        onDismiss()
                        nav.open("playlist", created.id)
                    } catch (e: IOException) {
                        error = humanError(e)
                    }
                    busy = false
                }
            }) { Text("Créer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Ajoute un titre, ou tout un album, à une playlist existante ou nouvelle. */
@Composable
fun AddToPlaylistDialog(tracks: List<Track>, onDismiss: () -> Unit) {
    val playlists = rememberLoad("playlists") { Graph.requireClient().playlists() }
    var name by remember { mutableStateOf("") }
    val ids = tracks.map { it.id }

    fun send(label: String, action: () -> Unit) {
        Graph.scope.launch {
            Graph.messages.value = try {
                action()
                if (ids.size > 1) "${ids.size} titres ajoutés à « $label »" else "Ajouté à « $label »"
            } catch (e: IOException) {
                "Non ajouté. " + humanError(e)
            }
        }
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Deep,
        title = { Text("Ajouter à une playlist") },
        text = {
            LazyColumn {
                item {
                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nouvelle playlist") })
                }
                playlists.error?.let { item { Text(it, Modifier.padding(top = 12.dp), color = Mist) } }
                itemsIndexed(playlists.data.orEmpty().filter { canEdit(it) }) { _, p ->
                    Column(Modifier.fillMaxWidth().clickable {
                        send(p.name) { Graph.requireClient().addToPlaylist(p.id, ids) }
                    }.padding(vertical = 10.dp)) {
                        Text(p.name)
                        Text(count(p.songCount, "titre"), color = Mist, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val n = name.trim()
                send(n) { Graph.requireClient().createPlaylist(n, ids) }
            }) { Text("Créer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
