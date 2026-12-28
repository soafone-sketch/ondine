package fr.ondine.player.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import fr.ondine.player.MainActivity
import fr.ondine.player.core.Track
import fr.ondine.player.data.Graph
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val equalizer = EqAudioProcessor()
    private var session: MediaSession? = null
    private lateinit var local: ExoPlayer
    private var remote: CastQueuePlayer? = null
    private var castPlayer: CastPlayer? = null

    /** Le lecteur en cours : celui du téléphone, ou celui du Chromecast. */
    private lateinit var player: Player

    /** Une piste entamée garde la même source (qualité, fichier local) jusqu'au bout. */
    private val resolved = ConcurrentHashMap<String, Uri>()
    private var currentId: String? = null
    private var scrobbled = false

    override fun onCreate() {
        super.onCreate()
        val dataSource = ResolvingDataSource.Factory(DefaultDataSource.Factory(this)) { spec ->
            if (spec.uri.scheme == "ondine") spec.withUri(resolve(spec.uri)) else spec
        }
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(equalizer)).build()
        }
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        local = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource, extractors))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player = local
        player.addListener(listener)

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val covers = DataSourceBitmapLoader(MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor()), dataSource)
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setBitmapLoader(CacheBitmapLoader(covers))
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.map { it.buildUpon().setUri(trackUri(it.mediaId)).build() }.toMutableList()
                )
            })
            .build()

        scope.launch { Graph.eq.collect { equalizer.update(it) } }
        Graph.cast.init()
        scope.launch { Graph.cast.castContext.collect { if (it != null && castPlayer == null) setUpCast(it) } }
        scope.launch {
            var ticks = 0
            while (true) {
                delay(1_000)
                if (player === remote) remote?.remember()
                if (++ticks % 5 == 0 && player.isPlaying) {
                    savePosition()
                    maybeScrobble()
                }
            }
        }
    }

    private fun setUpCast(context: CastContext) {
        val cast = CastPlayer(context, CastConverter())
        castPlayer = cast
        remote = CastQueuePlayer(cast, scope)
        cast.setSessionAvailabilityListener(object : SessionAvailabilityListener {
            override fun onCastSessionAvailable() = startCasting(context)
            override fun onCastSessionUnavailable() = stopCasting()
        })
        if (cast.isCastSessionAvailable) startCasting(context)
    }

    private fun startCasting(context: CastContext) {
        val target = remote ?: return
        if (player === target) return
        context.sessionManager.currentCastSession?.remoteMediaClient?.registerCallback(castErrors)
        // Le Chromecast ne gère pas la lecture aléatoire : on lui envoie la file déjà mélangée.
        val order = ArrayList<Int>()
        val timeline = local.currentTimeline
        var i = timeline.getFirstWindowIndex(local.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && order.size < timeline.windowCount) {
            order += i
            i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, local.shuffleModeEnabled)
        }
        val items = order.map { local.getMediaItemAt(it) }
        val index = order.indexOf(local.currentMediaItemIndex).coerceAtLeast(0)
        val position = local.currentPosition
        val playing = local.playWhenReady && local.playbackState != Player.STATE_ENDED && local.playbackState != Player.STATE_IDLE
        val repeat = local.repeatMode

        Graph.castQueue.value = emptyList()
        use(target)
        target.repeatMode = repeat
        if (items.isNotEmpty()) {
            target.setMediaItems(items, index, position)
            target.playWhenReady = playing
        }
        local.stop()
        local.clearMediaItems()
    }

    /** Le son revient sur le téléphone, en pause, à l'endroit où le Chromecast s'est arrêté. */
    private fun stopCasting() {
        val from = remote ?: return
        if (player !== from) return
        val items = from.fullQueue
        val index = from.fullIndex
        val position = from.lastPosition
        use(local)
        Graph.castQueue.value = null
        if (items.isNotEmpty() && Graph.client != null) {
            local.shuffleModeEnabled = false
            local.playWhenReady = false
            local.setMediaItems(items, index.coerceIn(items.indices), position)
            local.prepare()
        }
        from.clearMediaItems()
        Graph.castQueue.value = null
    }

    private fun use(target: Player) {
        player.removeListener(listener)
        player = target
        player.addListener(listener)
        session?.player = target
        currentId = null
        scrobbled = false
    }

    private val castErrors = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val status = castPlayer?.let { Graph.cast.castContext.value?.sessionManager?.currentCastSession?.remoteMediaClient?.mediaStatus } ?: return
            if (status.playerState == MediaStatus.PLAYER_STATE_IDLE && status.idleReason == MediaStatus.IDLE_REASON_ERROR) {
                Graph.messages.value = "Le Chromecast n'arrive pas à lire ce titre. Il doit pouvoir joindre ton serveur à la même adresse que l'app."
            }
        }
    }

    private fun resolve(uri: Uri): Uri {
        val id = uri.getQueryParameter("id") ?: throw IOException("Identifiant manquant")
        return if (uri.authority == "cover") Graph.coverUri(id, 800) ?: throw IOException("Non connecté")
        else resolved.getOrPut(id) { Graph.streamUri(id) }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            currentId?.let { resolved.remove(it) }
            currentId = mediaItem?.mediaId
            scrobbled = false
            savePosition()
            if (player.isPlaying) nowPlaying()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) nowPlaying() else savePosition()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            val casting = remote?.takeIf { player === it }
            if (casting != null) {
                // Une file vide ici veut dire « déconnecté », pas « vidée ».
                if (casting.fullQueue.isNotEmpty()) Graph.queue.saveTracks(casting.fullQueue.mapNotNull { it.toTrack() })
                return
            }
            val tracks: List<Track> = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).toTrack() }
            Graph.queue.saveTracks(tracks)
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            resolved.clear()
        }
    }

    private fun savePosition() {
        val casting = remote?.takeIf { player === it }
        if (casting != null) {
            casting.remember()
            if (casting.fullQueue.isNotEmpty()) Graph.queue.savePosition(casting.fullIndex, casting.lastPosition)
        } else if (player.mediaItemCount > 0) Graph.queue.savePosition(player.currentMediaItemIndex, player.currentPosition)
    }

    private fun nowPlaying() {
        if (!scrobbled) currentId?.let { scrobble(it, false) }
    }

    /** Une écoute compte à la moitié du titre, ou après 4 minutes. */
    private fun maybeScrobble() {
        val track = (if (player === remote) remote?.currentTrack else player.currentMediaItem?.toTrack()) ?: return
        if (scrobbled || player.currentPosition < minOf(track.duration * 500L, 240_000L)) return
        scrobbled = true
        scrobble(track.id, true)
    }

    private fun scrobble(id: String, submission: Boolean) {
        Graph.scope.launch { runCatching { Graph.client?.scrobble(id, submission) } }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        savePosition()
        scope.cancel()
        session?.release()
        session = null
        castPlayer?.setSessionAvailabilityListener(null)
        castPlayer?.release()
        Graph.castQueue.value = null
        local.release()
        super.onDestroy()
    }
}
