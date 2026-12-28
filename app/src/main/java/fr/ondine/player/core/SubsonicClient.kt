package fr.ondine.player.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.SSLException

/** Le mot de passe n'est jamais conservé : seulement le jeton Subsonic md5(motdepasse + sel). */
data class Account(val url: String, val user: String, val token: String, val salt: String)

data class CastStream(val url: String, val mimeType: String)

class SubsonicException(val code: Int, message: String) : IOException(message)
class HttpStatusException(val status: Int) : IOException("HTTP $status")
class NotNavidromeException : IOException("Réponse inattendue")

class SubsonicClient(val account: Account) {

    fun url(endpoint: String, vararg params: Pair<String, String>): String {
        val auth = listOf(
            "u" to account.user, "t" to account.token, "s" to account.salt,
            "v" to "1.16.1", "c" to "Ondine", "f" to "json",
        )
        return account.url + "/rest/" + endpoint + "?" +
            (auth + params).joinToString("&") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }
    }

    private fun call(endpoint: String, vararg params: Pair<String, String>): JsonObject = parse(open(url(endpoint, *params)))

    /** Pour les longues listes de titres, qui ne tiendraient pas dans une adresse. */
    private fun post(endpoint: String, params: List<Pair<String, String>>): JsonObject {
        val full = url(endpoint, *params.toTypedArray())
        return parse(open(full.substringBefore('?'), full.substringAfter('?')))
    }

    private fun parse(stream: InputStream): JsonObject {
        val body = stream.use { it.reader(Charsets.UTF_8).readText() }
        val root = try {
            JsonParser.parseString(body).asJsonObject.getAsJsonObject("subsonic-response")
        } catch (e: RuntimeException) {
            null
        } ?: throw NotNavidromeException()
        if (root.str("status") != "ok") {
            val error = root.obj("error")
            throw SubsonicException(error?.int("code") ?: 0, error?.str("message") ?: "Erreur du serveur")
        }
        return root
    }

    fun ping() { call("ping") }

    /** type : newest, recent, frequent, random, starred, alphabeticalByName, alphabeticalByArtist… */
    fun albums(type: String, size: Int = 20, offset: Int = 0): List<Album> =
        call("getAlbumList2", "type" to type, "size" to "$size", "offset" to "$offset")
            .obj("albumList2").list("album").map(::album)

    fun album(id: String): Album = album(call("getAlbum", "id" to id).obj("album") ?: throw NotNavidromeException())

    fun artists(): List<Artist> =
        call("getArtists").obj("artists").list("index").flatMap { it.list("artist") }.map(::artist)

    fun artist(id: String): Artist = artist(call("getArtist", "id" to id).obj("artist") ?: throw NotNavidromeException())

    fun playlists(): List<Playlist> = call("getPlaylists").obj("playlists").list("playlist").map(::playlist)

    fun playlist(id: String): Playlist =
        playlist(call("getPlaylist", "id" to id).obj("playlist") ?: throw NotNavidromeException())

    fun createPlaylist(name: String, trackIds: List<String> = emptyList()): Playlist =
        playlist(post("createPlaylist", listOf("name" to name) + trackIds.map { "songId" to it }).obj("playlist") ?: throw NotNavidromeException())

    fun addToPlaylist(playlistId: String, trackIds: List<String>) {
        post("updatePlaylist", listOf("playlistId" to playlistId) + trackIds.map { "songIdToAdd" to it })
    }

    fun renamePlaylist(playlistId: String, name: String) {
        post("updatePlaylist", listOf("playlistId" to playlistId, "name" to name))
    }

    /** Remplace le contenu : sert à retirer et à réordonner en une fois. */
    fun setPlaylistTracks(playlistId: String, before: Int, trackIds: List<String>) {
        if (trackIds.isEmpty()) post("updatePlaylist", listOf("playlistId" to playlistId) + (0 until before).map { "songIndexToRemove" to "$it" })
        else post("createPlaylist", listOf("playlistId" to playlistId) + trackIds.map { "songId" to it })
    }

    fun deletePlaylist(id: String) { call("deletePlaylist", "id" to id) }

    fun search(query: String): Results {
        val r = call("search3", "query" to query, "songCount" to "40", "albumCount" to "20", "artistCount" to "10")
            .obj("searchResult3")
        return Results(r.list("song").map(::track), r.list("album").map(::album), r.list("artist").map(::artist))
    }

    fun randomTracks(size: Int = 100): List<Track> =
        call("getRandomSongs", "size" to "$size").obj("randomSongs").list("song").map(::track)

    fun starred(): Results {
        val r = call("getStarred2").obj("starred2")
        return Results(r.list("song").map(::track), r.list("album").map(::album), r.list("artist").map(::artist))
    }

    fun starTrack(id: String, on: Boolean) { call(if (on) "star" else "unstar", "id" to id) }

    fun scrobble(id: String, submission: Boolean) {
        call("scrobble", "id" to id, "submission" to "$submission")
    }

    /** maxBitRate = 0 : fichier d'origine, sans conversion. */
    fun streamUrl(id: String, maxBitRate: Int): String =
        if (maxBitRate == 0) url("stream", "id" to id, "format" to "raw")
        else url("stream", "id" to id, "format" to "mp3", "maxBitRate" to "$maxBitRate", "estimateContentLength" to "true")

    /** Ce que le Chromecast ira lire : l'original s'il sait le décoder, sinon une version MP3. */
    fun castStream(track: Track, maxBitRate: Int): CastStream {
        val type = when (track.suffix.lowercase()) {
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "ogg", "oga", "opus" -> "audio/ogg"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            // Un .m4a au débit très élevé est de l'ALAC, que le Chromecast ne lit pas.
            "m4a", "mp4", "m4b" -> if (track.bitRate > 400) null else "audio/mp4"
            else -> null
        }
        return if (maxBitRate == 0 && type != null) CastStream(streamUrl(track.id, 0), type)
        else CastStream(streamUrl(track.id, if (maxBitRate == 0) 320 else maxBitRate), "audio/mpeg")
    }

    fun downloadUrl(id: String): String = url("download", "id" to id)

    fun coverUrl(id: String, size: Int): String = url("getCoverArt", "id" to id, "size" to "$size")

    companion object {
        fun open(url: String, form: String? = null): InputStream {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 30_000
            val status = try {
                if (form != null) {
                    c.requestMethod = "POST"
                    c.doOutput = true
                    c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    c.outputStream.use { it.write(form.toByteArray()) }
                }
                c.responseCode
            } catch (e: IOException) {
                c.disconnect()
                throw e
            }
            if (status !in 200..299) {
                c.disconnect()
                throw HttpStatusException(status)
            }
            return c.inputStream
        }

        fun account(url: String, user: String, password: String): Account {
            val bytes = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val salt = bytes.hex()
            val token = MessageDigest.getInstance("MD5").digest((password + salt).toByteArray()).hex()
            return Account(url, user, token, salt)
        }

        /** Vérifie les identifiants. Sans http(s):// dans l'adresse, essaie https, puis http sur réseau local seulement. */
        fun connect(address: String, user: String, password: String): Account {
            var last: IOException? = null
            for (candidate in candidates(address)) {
                val account = account(candidate, user.trim(), password)
                try {
                    SubsonicClient(account).ping()
                    return account
                } catch (e: SubsonicException) {
                    throw e
                } catch (e: IOException) {
                    last = e
                }
            }
            throw last ?: UnknownHostException(address)
        }

        fun candidates(address: String): List<String> {
            var a = address.trim().substringBefore('#').trimEnd('/')
            a = a.removeSuffix("/app").trimEnd('/')
            if (a.isEmpty()) return emptyList()
            if (a.startsWith("http://", true) || a.startsWith("https://", true)) return listOf(a)
            return if (isLocal(a)) listOf("https://$a", "http://$a") else listOf("https://$a")
        }

        private fun isLocal(address: String): Boolean {
            val host = try { URI("http://$address").host } catch (e: Exception) { null } ?: return false
            if (!host.contains('.') || host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".home")) return true
            val p = host.split('.').map { it.toIntOrNull() ?: return false }
            if (p.size != 4) return false
            return p[0] == 10 || p[0] == 127 || (p[0] == 192 && p[1] == 168) ||
                (p[0] == 172 && p[1] in 16..31) || (p[0] == 100 && p[1] in 64..127)
        }
    }
}

fun humanError(e: Throwable): String = when (e) {
    is SubsonicException -> when (e.code) {
        40, 41 -> "Identifiant ou mot de passe incorrect."
        50 -> "Ton compte n'a pas le droit de faire ça sur ce serveur."
        70 -> "Cet élément n'existe plus sur le serveur."
        else -> e.message ?: "Le serveur a renvoyé une erreur."
    }
    is NotNavidromeException -> "Cette adresse répond, mais ce n'est pas un serveur Navidrome."
    is HttpStatusException -> "Le serveur a répondu par l'erreur ${e.status}. Vérifie l'adresse."
    is UnknownHostException -> "Serveur introuvable. Vérifie l'adresse et ta connexion."
    is SSLException -> "Connexion sécurisée impossible. Si ton serveur n'a pas de certificat, écris l'adresse avec http://."
    is ConnectException, is SocketTimeoutException -> "Le serveur ne répond pas. Est-il allumé et accessible depuis ce réseau ?"
    else -> "Connexion impossible. Vérifie ta connexion."
}

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

private fun JsonObject.prim(k: String) = get(k)?.takeIf { it.isJsonPrimitive }
private fun JsonObject.str(k: String): String? = prim(k)?.asString
private fun JsonObject.int(k: String): Int = prim(k)?.let { runCatching { it.asInt }.getOrNull() } ?: 0
private fun JsonObject.long(k: String): Long = prim(k)?.let { runCatching { it.asLong }.getOrNull() } ?: 0L
private fun JsonObject.obj(k: String): JsonObject? = get(k)?.takeIf { it.isJsonObject }?.asJsonObject
private fun JsonObject?.list(k: String): List<JsonObject> =
    this?.get(k)?.takeIf { it.isJsonArray }?.asJsonArray?.filter { it.isJsonObject }?.map { it.asJsonObject } ?: emptyList()

private fun track(o: JsonObject) = Track(
    id = o.str("id").orEmpty(),
    title = o.str("title") ?: "Sans titre",
    artist = o.str("artist") ?: "Artiste inconnu",
    artistId = o.str("artistId"),
    album = o.str("album").orEmpty(),
    albumId = o.str("albumId"),
    coverArt = o.str("coverArt"),
    duration = o.int("duration"),
    number = o.int("track"),
    disc = o.int("discNumber").coerceAtLeast(1),
    suffix = o.str("suffix") ?: "mp3",
    size = o.long("size"),
    bitRate = o.int("bitRate"),
    starred = o.has("starred"),
)

private fun album(o: JsonObject) = Album(
    id = o.str("id").orEmpty(),
    name = o.str("name") ?: o.str("title") ?: "Album inconnu",
    artist = o.str("artist") ?: "Artiste inconnu",
    artistId = o.str("artistId"),
    coverArt = o.str("coverArt"),
    year = o.int("year"),
    songCount = o.int("songCount"),
    duration = o.int("duration"),
    starred = o.has("starred"),
    tracks = o.list("song").map(::track),
)

private fun artist(o: JsonObject) = Artist(
    id = o.str("id").orEmpty(),
    name = o.str("name") ?: "Artiste inconnu",
    coverArt = o.str("coverArt"),
    albumCount = o.int("albumCount"),
    albums = o.list("album").map(::album),
)

private fun playlist(o: JsonObject) = Playlist(
    id = o.str("id").orEmpty(),
    name = o.str("name") ?: "Playlist",
    songCount = o.int("songCount"),
    duration = o.int("duration"),
    coverArt = o.str("coverArt"),
    tracks = o.list("entry").map(::track),
    owner = o.str("owner").orEmpty(),
    readOnly = o.prim("readonly")?.asBoolean ?: false,
)
