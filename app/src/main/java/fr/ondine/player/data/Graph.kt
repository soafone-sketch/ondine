package fr.ondine.player.data

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Uri
import androidx.core.content.edit
import androidx.work.WorkManager
import com.google.gson.Gson
import fr.ondine.player.core.Account
import fr.ondine.player.core.Download
import fr.ondine.player.core.DownloadStore
import fr.ondine.player.core.EqSettings
import fr.ondine.player.core.SubsonicClient
import fr.ondine.player.core.Track
import fr.ondine.player.playback.CastManager
import fr.ondine.player.playback.PlayerController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class OndineApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}

/** Les objets partagés par l'interface et le service de lecture. */
@SuppressLint("StaticFieldLeak")
object Graph {
    lateinit var context: Context
        private set
    private lateinit var prefs: SharedPreferences
    lateinit var downloads: DownloadStore
        private set
    lateinit var player: PlayerController
        private set
    lateinit var queue: QueueStore
        private set
    lateinit var cast: CastManager
        private set

    /** La file envoyée au Chromecast ; nulle quand le son sort sur le téléphone. */
    val castQueue = MutableStateFlow<List<Track>?>(null)

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson = Gson()

    @Volatile
    var client: SubsonicClient? = null
        private set
    private val _account = MutableStateFlow<Account?>(null)
    val account: StateFlow<Account?> = _account.asStateFlow()

    private val _downloaded = MutableStateFlow<Map<String, Download>>(emptyMap())
    val downloaded: StateFlow<Map<String, Download>> = _downloaded.asStateFlow()

    private val _eq = MutableStateFlow(EqSettings())
    val eq: StateFlow<EqSettings> = _eq.asStateFlow()

    /** Favoris modifiés depuis l'app, avant relecture du serveur. */
    private val _stars = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val stars: StateFlow<Map<String, Boolean>> = _stars.asStateFlow()

    val messages = MutableStateFlow<String?>(null)

    /** Dernières réponses du serveur, pour afficher un écran déjà vu sans attendre. */
    val cache = ConcurrentHashMap<String, Any>()

    fun init(app: Application) {
        context = app
        prefs = app.getSharedPreferences("ondine", Context.MODE_PRIVATE)
        queue = QueueStore(File(app.filesDir, "queue.json"), prefs)
        prefs.getString("account", null)?.let { json ->
            runCatching { gson.fromJson(json, Account::class.java) }.getOrNull()?.let { setAccount(it) }
        }
        prefs.getString("eq", null)?.let { json ->
            runCatching { gson.fromJson(json, EqSettings::class.java).sanitized() }.getOrNull()?.let { _eq.value = it }
        }
        downloads = DownloadStore(File(app.filesDir, "music").also { it.mkdirs() }) { _downloaded.value = it }
        cast = CastManager(app)
        player = PlayerController(app)
    }

    private fun setAccount(a: Account?) {
        client = a?.let { SubsonicClient(it) }
        _account.value = a
    }

    fun requireClient(): SubsonicClient = client ?: throw java.io.IOException("Non connecté")

    fun login(a: Account) {
        prefs.edit { putString("account", gson.toJson(a)) }
        setAccount(a)
    }

    fun logout() {
        player.stop()
        WorkManager.getInstance(context).cancelUniqueWork(DownloadWorker.NAME)
        cache.clear()
        _stars.value = emptyMap()
        prefs.edit { remove("account") }
        setAccount(null)
        cast.disconnect()
        scope.launch { downloads.clear() }
    }

    fun updateEq(change: (EqSettings) -> EqSettings) {
        val next = change(_eq.value)
        _eq.value = next
        prefs.edit { putString("eq", gson.toJson(next)) }
    }

    fun quality(metered: Boolean): Int = prefs.getInt(if (metered) "quality_mobile" else "quality_wifi", 0)
    fun setQuality(metered: Boolean, kbps: Int) =
        prefs.edit { putInt(if (metered) "quality_mobile" else "quality_wifi", kbps) }

    fun streamUri(id: String): Uri {
        downloads.file(id)?.let { return Uri.fromFile(it) }
        val metered = context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered ?: false
        return Uri.parse(requireClient().streamUrl(id, quality(metered)))
    }

    fun coverUri(id: String, size: Int): Uri? =
        downloads.cover(id)?.let { Uri.fromFile(it) } ?: client?.let { Uri.parse(it.coverUrl(id, size)) }

    fun download(tracks: List<Track>) {
        scope.launch {
            downloads.add(tracks)
            DownloadWorker.start(context)
        }
        messages.value = if (tracks.size > 1) "${tracks.size} titres à télécharger" else "Téléchargement lancé"
    }

    fun removeDownloads(ids: Collection<String>) {
        scope.launch { downloads.remove(ids) }
    }

    fun isStarred(t: Track, stars: Map<String, Boolean>) = stars[t.id] ?: t.starred

    fun toggleStar(t: Track) {
        val before = isStarred(t, _stars.value)
        _stars.value = _stars.value + (t.id to !before)
        scope.launch {
            try {
                requireClient().starTrack(t.id, !before)
            } catch (e: Exception) {
                _stars.value = _stars.value + (t.id to before)
                messages.value = "Favori non enregistré : le serveur ne répond pas."
            }
        }
    }
}

/** Retient la file d'attente pour la retrouver au prochain lancement. */
class QueueStore(private val file: File, private val prefs: SharedPreferences) {
    private val gson = Gson()

    fun saveTracks(tracks: List<Track>) {
        val json = gson.toJson(tracks)
        Graph.scope.launch { synchronized(this@QueueStore) { runCatching { file.writeText(json) } } }
    }

    fun savePosition(index: Int, positionMs: Long) = prefs.edit {
        putInt("queue_index", index)
        putLong("queue_position", positionMs)
    }

    fun load(): Triple<List<Track>, Int, Long>? {
        val tracks = runCatching { gson.fromJson(file.readText(), Array<Track>::class.java).toList() }.getOrNull()
        if (tracks.isNullOrEmpty()) return null
        val index = prefs.getInt("queue_index", 0)
        return if (index in tracks.indices) Triple(tracks, index, prefs.getLong("queue_position", 0L)) else Triple(tracks, 0, 0L)
    }
}
