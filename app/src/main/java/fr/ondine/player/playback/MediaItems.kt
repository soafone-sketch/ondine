package fr.ondine.player.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.google.gson.Gson
import fr.ondine.player.core.Track

private val gson = Gson()
private const val TRACK = "track"

/** Adresse interne : l'adresse réelle (avec le jeton) n'est calculée qu'au moment de lire. */
fun trackUri(id: String): Uri = Uri.Builder().scheme("ondine").authority("track").appendQueryParameter("id", id).build()
fun coverUri(id: String): Uri = Uri.Builder().scheme("ondine").authority("cover").appendQueryParameter("id", id).build()

fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(trackUri(id))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(coverArt?.let { coverUri(it) })
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(Bundle().apply { putString(TRACK, gson.toJson(this@toMediaItem)) })
            .build()
    )
    .build()

fun MediaItem.toTrack(): Track? =
    mediaMetadata.extras?.getString(TRACK)?.let { runCatching { gson.fromJson(it, Track::class.java) }.getOrNull() }
