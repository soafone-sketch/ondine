package fr.ondine.player.core

data class Track(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    val artistId: String? = null,
    val album: String = "",
    val albumId: String? = null,
    val coverArt: String? = null,
    val duration: Int = 0,
    val number: Int = 0,
    val disc: Int = 1,
    val suffix: String = "mp3",
    val size: Long = 0,
    val bitRate: Int = 0,
    val starred: Boolean = false,
)

data class Album(
    val id: String,
    val name: String,
    val artist: String,
    val artistId: String?,
    val coverArt: String?,
    val year: Int,
    val songCount: Int,
    val duration: Int,
    val starred: Boolean,
    val tracks: List<Track> = emptyList(),
)

data class Artist(
    val id: String,
    val name: String,
    val coverArt: String?,
    val albumCount: Int,
    val albums: List<Album> = emptyList(),
)

data class Playlist(
    val id: String,
    val name: String,
    val songCount: Int,
    val duration: Int,
    val coverArt: String?,
    val tracks: List<Track> = emptyList(),
    val owner: String = "",
    /** Playlist calculée par le serveur : ses titres ne se modifient pas à la main. */
    val readOnly: Boolean = false,
) {
    fun editableBy(user: String?) = !readOnly && (owner.isEmpty() || owner.equals(user, ignoreCase = true))
}

data class Results(
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
) {
    val isEmpty get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

fun formatDuration(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    val rest = (s % 60).toString().padStart(2, '0')
    return if (s >= 3600) "${s / 3600}:${(s / 60 % 60).toString().padStart(2, '0')}:$rest" else "${s / 60}:$rest"
}

fun formatLength(seconds: Int): String {
    val minutes = (seconds + 30) / 60
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}
