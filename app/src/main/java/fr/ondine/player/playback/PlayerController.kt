package fr.ondine.player.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import fr.ondine.player.core.Track
import fr.ondine.player.data.Graph
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class QueueEntry(val index: Int, val track: Track)

data class PlayerState(
    val track: Track? = null,
    val index: Int = 0,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val queue: List<QueueEntry> = emptyList(),
)

/** Télécommande de l'interface vers le service de lecture. À utiliser depuis le fil principal. */
class PlayerController(private val context: Context) {
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pending: ((MediaController) -> Unit)? = null

    private var queueWatch: Job? = null

    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    fun connect() {
        if (queueWatch == null) queueWatch = MainScope().launch {
            // Les longues files arrivent par paquets sur le Chromecast.
            Graph.castQueue.collect { controller?.let { refresh(it, true) } }
        }
        if (future != null) return
        val f = MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java))).buildAsync()
        future = f
        f.addListener({
            if (future !== f) return@addListener
            val c = runCatching { f.get() }.getOrNull()
            if (c == null) {
                future = null
                return@addListener
            }
            controller = c
            c.addListener(listener)
            if (c.mediaItemCount == 0 && pending == null && Graph.client != null && Graph.castQueue.value == null) {
                Graph.queue.load()?.let { (tracks, index, position) ->
                    c.setMediaItems(tracks.map { it.toMediaItem() }, index, position)
                }
            }
            pending?.invoke(c)
            pending = null
            refresh(c, true)
        }, ContextCompat.getMainExecutor(context))
    }

    fun disconnect() {
        controller?.removeListener(listener)
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
    }

    private fun run(action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else {
            pending = action
            connect()
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val queueChanged = events.contains(Player.EVENT_TIMELINE_CHANGED) ||
                events.contains(Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)
            refresh(player, queueChanged)
        }

        override fun onPlayerError(error: PlaybackException) {
            val network = error.errorCode in 2000..2999
            Graph.messages.value =
                if (network) "Lecture interrompue : le serveur ne répond pas."
                else "Ce format n'est pas lisible tel quel. Choisis une qualité MP3 dans les réglages."
        }
    }

    private fun refresh(p: Player, queueChanged: Boolean) {
        _state.value = PlayerState(
            track = p.currentMediaItem?.toTrack() ?: Graph.castQueue.value?.getOrNull(p.currentMediaItemIndex),
            index = p.currentMediaItemIndex,
            playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE,
            loading = p.playWhenReady && p.playbackState == Player.STATE_BUFFERING,
            shuffle = p.shuffleModeEnabled,
            repeat = p.repeatMode,
            queue = if (queueChanged) readQueue(p) else _state.value.queue,
        )
    }

    /** La file dans l'ordre où elle sera vraiment jouée, lecture aléatoire comprise. */
    private fun readQueue(p: Player): List<QueueEntry> {
        Graph.castQueue.value?.let { return it.mapIndexed { i, track -> QueueEntry(i, track) } }
        val timeline = p.currentTimeline
        val list = ArrayList<QueueEntry>()
        var i = timeline.getFirstWindowIndex(p.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && list.size < timeline.windowCount) {
            p.getMediaItemAt(i).toTrack()?.let { list += QueueEntry(i, it) }
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
        }
        return list
    }

    val positionMs: Long get() = controller?.currentPosition ?: 0L
    val durationMs: Long
        get() = controller?.duration?.takeIf { it != C.TIME_UNSET && it > 0 } ?: ((_state.value.track?.duration ?: 0) * 1000L)

    fun play(tracks: List<Track>, start: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        run { c ->
            if (Graph.castQueue.value != null) {
                // Le Chromecast lit dans l'ordre : on mélange avant d'envoyer.
                val list = if (shuffle) tracks.shuffled() else tracks
                c.setMediaItems(list.map { it.toMediaItem() }, if (shuffle) 0 else start, 0L)
            } else {
                c.shuffleModeEnabled = shuffle
                c.setMediaItems(tracks.map { it.toMediaItem() }, if (shuffle) tracks.indices.random() else start, 0L)
            }
            c.prepare()
            c.play()
        }
    }

    fun toggle() = run { c ->
        if (_state.value.playing) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            c.play()
        }
    }

    fun next() = run { it.seekToNext() }
    fun previous() = run { it.seekToPrevious() }
    fun seek(ms: Long) = run { it.seekTo(ms) }
    fun toggleShuffle() = run { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = run {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun jumpTo(index: Int) = run { c ->
        c.seekToDefaultPosition(index)
        if (c.playbackState == Player.STATE_IDLE) c.prepare()
        c.play()
    }

    fun playNext(track: Track) = run { c ->
        if (c.mediaItemCount == 0) c.setMediaItem(track.toMediaItem())
        else c.addMediaItem(c.currentMediaItemIndex + 1, track.toMediaItem())
        Graph.messages.value = "Sera joué ensuite"
    }

    fun enqueue(tracks: List<Track>) = run { c ->
        c.addMediaItems(tracks.map { it.toMediaItem() })
        Graph.messages.value = "Ajouté à la file"
    }

    fun removeFromQueue(index: Int) = run { it.removeMediaItem(index) }

    fun stop() {
        controller?.let {
            it.stop()
            it.clearMediaItems()
        }
    }
}
