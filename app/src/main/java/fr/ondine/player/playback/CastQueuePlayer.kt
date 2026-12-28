package fr.ondine.player.playback

import androidx.annotation.OptIn
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.MediaItemConverter
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.common.images.WebImage
import fr.ondine.player.core.Track
import fr.ondine.player.data.Graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Traduit un titre pour le Chromecast, qui va chercher lui-même le son et la pochette sur le serveur. */
@OptIn(UnstableApi::class)
class CastConverter : MediaItemConverter {
    override fun toMediaQueueItem(mediaItem: MediaItem): MediaQueueItem {
        val track = mediaItem.toTrack() ?: Track(id = mediaItem.mediaId)
        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK)
        metadata.putString(MediaMetadata.KEY_TITLE, track.title)
        metadata.putString(MediaMetadata.KEY_ARTIST, track.artist)
        metadata.putString(MediaMetadata.KEY_ALBUM_TITLE, track.album)
        val client = Graph.client
        val builder = MediaInfo.Builder(track.id)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setStreamDuration(track.duration * 1000L)
            .setMetadata(metadata)
        if (client != null) {
            track.coverArt?.let { metadata.addImage(WebImage(android.net.Uri.parse(client.coverUrl(it, 800)))) }
            val stream = client.castStream(track, Graph.quality(metered = false))
            builder.setContentUrl(stream.url).setContentType(stream.mimeType)
        }
        return MediaQueueItem.Builder(builder.build()).build()
    }

    override fun toMediaItem(mediaQueueItem: MediaQueueItem): MediaItem {
        val info = mediaQueueItem.media
        return Track(
            id = info?.contentId.orEmpty(),
            title = info?.metadata?.getString(MediaMetadata.KEY_TITLE).orEmpty(),
            artist = info?.metadata?.getString(MediaMetadata.KEY_ARTIST).orEmpty(),
            album = info?.metadata?.getString(MediaMetadata.KEY_ALBUM_TITLE).orEmpty(),
        ).toMediaItem()
    }
}

/**
 * Un message vers le Chromecast est limité à 64 Ko : une longue file ne passe pas d'un coup.
 * On envoie donc le titre en cours et les suivants, puis le reste par paquets, avant et après.
 * La liste complète est gardée ici, car le Chromecast ne décrit que les titres proches du titre en cours.
 */
@OptIn(UnstableApi::class)
class CastQueuePlayer(private val cast: CastPlayer, private val scope: CoroutineScope) : ForwardingPlayer(cast) {
    private var before: List<MediaItem> = emptyList()
    private var sent: List<MediaItem> = emptyList()
    private var after: List<MediaItem> = emptyList()
    private var filling: Job? = null
    private var settling = false
    private var wantsPlay = true
    private var wantsRepeat = REPEAT_UNSET
    private var lastIndex = 0

    val fullQueue: List<MediaItem> get() = before + sent + after
    val fullIndex: Int get() = before.size + lastIndex
    var lastPosition = 0L
        private set

    /** À la déconnexion, le Chromecast oublie tout : on retient régulièrement où il en est. */
    fun remember() {
        if (settling || cast.mediaItemCount == 0) return
        lastIndex = cast.currentMediaItemIndex
        lastPosition = cast.currentPosition
    }

    val currentTrack: Track? get() = cast.currentMediaItem?.toTrack() ?: sent.getOrNull(cast.currentMediaItemIndex)?.toTrack()

    private fun publish() {
        Graph.castQueue.value = sent.map { it.toTrack() ?: Track(id = it.mediaId) }
    }

    override fun setMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        filling?.cancel()
        if (mediaItems.isEmpty()) return clearMediaItems()
        val start = if (startIndex in mediaItems.indices) startIndex else 0
        before = mediaItems.take(start)
        sent = mediaItems.drop(start).take(CHUNK)
        after = mediaItems.drop(start + CHUNK)
        lastIndex = 0
        lastPosition = if (startPositionMs == C.TIME_UNSET) 0L else startPositionMs
        wantsPlay = true
        settling = true
        cast.setMediaItems(sent, 0, lastPosition)
        publish()
        filling = scope.launch {
            val loaded = awaitCount(sent.size)
            settling = false
            if (!loaded) return@launch
            if (wantsRepeat != REPEAT_UNSET) cast.repeatMode = wantsRepeat
            if (!wantsPlay) cast.pause()
            fill()
        }
    }

    override fun setMediaItems(mediaItems: List<MediaItem>) = setMediaItems(mediaItems, 0, 0L)
    override fun setMediaItems(mediaItems: List<MediaItem>, resetPosition: Boolean) = setMediaItems(mediaItems, 0, 0L)
    override fun setMediaItem(mediaItem: MediaItem) = setMediaItems(listOf(mediaItem), 0, 0L)

    private suspend fun fill() {
        while (after.isNotEmpty() || before.isNotEmpty()) {
            val expected = cast.mediaItemCount
            if (after.isNotEmpty()) {
                val chunk = after.take(CHUNK)
                after = after.drop(CHUNK)
                sent = sent + chunk
                cast.addMediaItems(expected, chunk)
                if (!awaitCount(expected + chunk.size)) return
            } else {
                val chunk = before.takeLast(CHUNK)
                before = before.dropLast(CHUNK)
                sent = chunk + sent
                lastIndex += chunk.size
                settling = true
                cast.addMediaItems(0, chunk)
                val added = awaitCount(expected + chunk.size)
                settling = false
                if (!added) return
            }
            publish()
        }
    }

    private suspend fun awaitCount(count: Int): Boolean = withTimeoutOrNull(15_000L) {
        while (cast.mediaItemCount < count) delay(200)
        true
    } ?: false

    override fun addMediaItems(mediaItems: List<MediaItem>) {
        after = after + mediaItems
        if (filling?.isActive != true) filling = scope.launch { fill() }
    }

    override fun addMediaItem(mediaItem: MediaItem) = addMediaItems(listOf(mediaItem))

    override fun addMediaItems(index: Int, mediaItems: List<MediaItem>) {
        if (index >= sent.size) return addMediaItems(mediaItems)
        sent = sent.take(index) + mediaItems + sent.drop(index)
        cast.addMediaItems(index, mediaItems)
        publish()
    }

    override fun addMediaItem(index: Int, mediaItem: MediaItem) = addMediaItems(index, listOf(mediaItem))

    override fun removeMediaItem(index: Int) = removeMediaItems(index, index + 1)

    override fun removeMediaItems(fromIndex: Int, toIndex: Int) {
        sent = sent.filterIndexed { i, _ -> i !in fromIndex until toIndex }
        cast.removeMediaItems(fromIndex, toIndex)
        publish()
    }

    override fun clearMediaItems() {
        filling?.cancel()
        before = emptyList()
        sent = emptyList()
        after = emptyList()
        cast.clearMediaItems()
        publish()
    }

    override fun setRepeatMode(repeatMode: Int) {
        wantsRepeat = repeatMode
        cast.repeatMode = repeatMode
    }

    override fun play() = setPlayWhenReady(true)
    override fun pause() = setPlayWhenReady(false)
    override fun setPlayWhenReady(playWhenReady: Boolean) {
        // Au bout de la file, le Chromecast la vide : « Lecture » la relance.
        if (playWhenReady && !settling && cast.mediaItemCount == 0 && sent.isNotEmpty()) return setMediaItems(fullQueue, fullIndex, 0L)
        wantsPlay = playWhenReady
        cast.playWhenReady = playWhenReady
    }

    private companion object {
        const val CHUNK = 25
        const val REPEAT_UNSET = -1
    }
}
