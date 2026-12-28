package fr.ondine.player.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import fr.ondine.player.core.Album
import fr.ondine.player.core.DownloadStatus
import fr.ondine.player.core.Track
import fr.ondine.player.core.formatDuration
import fr.ondine.player.core.humanError
import fr.ondine.player.data.Graph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val LocalNav = staticCompositionLocalOf<NavHostController> { error("navigation absente") }
val LocalTrackMenu = staticCompositionLocalOf<(Track) -> Unit> { {} }
/** Ouvre la liste des Chromecast. */
val LocalCastSheet = staticCompositionLocalOf<() -> Unit> { {} }
/** Marges à laisser pour la barre d'état, le mini-lecteur et la navigation. */
val LocalBars = compositionLocalOf { PaddingValues() }

class Loader<T : Any>(initial: T?) {
    var data by mutableStateOf(initial)
    var error by mutableStateOf<String?>(null)
    var loading by mutableStateOf(true)
    var tick by mutableIntStateOf(0)
    fun reload() { tick++ }
}

/** Affiche tout de suite la dernière réponse connue, puis la met à jour depuis le serveur. */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T : Any> rememberLoad(key: String, block: suspend () -> T): Loader<T> {
    val loader = remember(key) { Loader(Graph.cache[key] as T?) }
    LaunchedEffect(key, loader.tick) {
        loader.loading = true
        try {
            val value = withContext(Dispatchers.IO) { block() }
            Graph.cache[key] = value
            loader.data = value
            loader.error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loader.error = humanError(e)
        }
        loader.loading = false
    }
    return loader
}

@Composable
fun <T : Any> LoadBox(loader: Loader<T>, content: @Composable (T) -> Unit) {
    val data = loader.data
    val error = loader.error
    if (data != null) content(data)
    else if (error != null) {
        val nav = LocalNav.current
        Message("Chargement impossible", error) {
            Button(onClick = { loader.reload() }) { Text("Réessayer") }
            Spacer(Modifier.height(8.dp))
            androidx.compose.material3.TextButton(onClick = { nav.navigate("downloads") }) { Text("Écouter mes téléchargements") }
        }
    } else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun Message(title: String, text: String, action: @Composable () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(LocalBars.current).padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(text, color = Mist, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        action()
    }
}

@Composable
fun Cover(id: String?, modifier: Modifier = Modifier, size: Int = 300, shape: Shape = RoundedCornerShape(8.dp)) {
    Box(modifier.clip(shape).background(Raised), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Mist.copy(alpha = 0.5f))
        if (id != null) {
            val context = LocalContext.current
            val request = remember(id, size) {
                ImageRequest.Builder(context)
                    .data(Graph.coverUri(id, size))
                    .memoryCacheKey("$id-$size")
                    .diskCacheKey("$id-$size")
                    .crossfade(true)
                    .build()
            }
            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun BackBar(title: String, actions: @Composable () -> Unit = {}) {
    val nav = LocalNav.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun SectionTitle(text: String) = Text(
    text,
    Modifier.padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 12.dp),
    style = MaterialTheme.typography.titleLarge,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(track: Track, onClick: () -> Unit, number: Int? = null, trailing: (@Composable () -> Unit)? = null) {
    val menu = LocalTrackMenu.current
    val player by Graph.player.state.collectAsStateWithLifecycle()
    val downloads by Graph.downloaded.collectAsStateWithLifecycle()
    val current = player.track?.id == track.id
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onLongClick = { menu(track) }, onClick = onClick)
            .padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Text(
                if (number > 0) "$number" else "·",
                Modifier.width(32.dp),
                color = if (current) Apricot else Mist,
                style = MaterialTheme.typography.bodyMedium,
            )
        } else {
            Cover(track.coverArt, Modifier.size(48.dp), size = 150, shape = RoundedCornerShape(6.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (current) Apricot else Foam,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (downloads[track.id]?.status) {
                    DownloadStatus.DONE -> SmallIcon(Icons.Rounded.DownloadDone, "Téléchargé", Lagoon)
                    DownloadStatus.PENDING -> SmallIcon(Icons.Rounded.Downloading, "Téléchargement en attente", Mist)
                    DownloadStatus.FAILED -> SmallIcon(Icons.Rounded.ErrorOutline, "Échec du téléchargement", MaterialTheme.colorScheme.error)
                    null -> {}
                }
                Text(
                    "${track.artist} · ${formatDuration(track.duration)}",
                    color = Mist, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) trailing()
        else IconButton(onClick = { menu(track) }) { Icon(Icons.Rounded.MoreVert, "Options de ${track.title}", tint = Mist) }
    }
}

@Composable
private fun SmallIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: androidx.compose.ui.graphics.Color) {
    Icon(icon, label, Modifier.padding(end = 4.dp).size(15.dp), tint = tint)
}

@Composable
fun AlbumCard(album: Album, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    Column(modifier.clip(RoundedCornerShape(10.dp)).clickable { nav.open("album", album.id) }) {
        Cover(album.coverArt, Modifier.fillMaxWidth().aspectRatio(1f), size = 400)
        Text(
            album.name, Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(album.artist, style = MaterialTheme.typography.bodySmall, color = Mist, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Ligne avec image, pour un artiste ou une playlist. */
@Composable
fun ItemRow(title: String, subtitle: String, cover: String?, round: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(cover, Modifier.size(56.dp), size = 150, shape = if (round) CircleShape else RoundedCornerShape(8.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Mist, style = MaterialTheme.typography.bodySmall)
        }
    }
}

fun NavHostController.open(kind: String, id: String) = navigate("$kind/${android.net.Uri.encode(id)}")

fun count(n: Int, one: String, many: String = one + "s") = "$n ${if (n > 1) many else one}"
