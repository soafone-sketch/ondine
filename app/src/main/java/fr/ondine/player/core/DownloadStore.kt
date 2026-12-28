package fr.ondine.player.core

import com.google.gson.Gson
import java.io.File
import java.io.IOException

enum class DownloadStatus { PENDING, DONE, FAILED }
data class Download(val track: Track = Track(), val status: DownloadStatus = DownloadStatus.PENDING, val file: String = "")

/** Morceaux gardés sur le téléphone : les fichiers, et un index JSON écrit de façon atomique. */
class DownloadStore(private val dir: File, private val onChange: (Map<String, Download>) -> Unit) {
    private val gson = Gson()
    private val index = File(dir, "index.json")
    private val items = LinkedHashMap<String, Download>()

    init {
        File(dir, "covers").mkdirs()
        runCatching { gson.fromJson(index.readText(), Array<Download>::class.java) }.getOrNull()?.forEach {
            if (it.status != DownloadStatus.DONE || File(dir, it.file).exists()) items[it.track.id] = it
        }
        onChange(items.toMap())
    }

    @Synchronized fun add(tracks: List<Track>) {
        for (t in tracks) if (items[t.id]?.status != DownloadStatus.DONE) {
            items[t.id] = Download(t, DownloadStatus.PENDING, fileName(t))
        }
        save()
    }

    @Synchronized fun remove(ids: Collection<String>) {
        for (id in ids) items.remove(id)?.let { File(dir, it.file).delete() }
        val used = items.values.mapNotNull { it.track.coverArt?.let(::safe) }.toSet()
        File(dir, "covers").listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
        save()
    }

    @Synchronized fun next(): Track? = items.values.firstOrNull { it.status == DownloadStatus.PENDING }?.track
    @Synchronized fun file(id: String): File? = items[id]?.takeIf { it.status == DownloadStatus.DONE }?.let { File(dir, it.file) }
    fun cover(id: String): File? = coverFile(id).takeIf { it.exists() }
    fun totalBytes(): Long = dir.walk().filter { it.isFile }.sumOf { it.length() }

    /** Télécharge un morceau. Lève IOException si le réseau lâche ; le morceau reste alors en attente. */
    fun fetch(client: SubsonicClient, track: Track, stopped: () -> Boolean) {
        val part = File(dir, fileName(track) + ".part")
        try {
            SubsonicClient.open(client.downloadUrl(track.id)).use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var first = true
                    while (true) {
                        if (stopped()) throw IOException("Interrompu")
                        val n = input.read(buffer)
                        if (n < 0) break
                        // Subsonic signale ses erreurs avec un statut 200 et un corps JSON.
                        if (first && String(buffer, 0, minOf(n, 40)).trimStart().startsWith("{\"subsonic")) {
                            throw SubsonicException(70, "Téléchargement refusé par le serveur")
                        }
                        first = false
                        out.write(buffer, 0, n)
                    }
                }
            }
            if (part.length() == 0L) throw IOException("Fichier vide")
            track.coverArt?.let { id ->
                runCatching {
                    val temp = File(dir, "cover.part")
                    SubsonicClient.open(client.coverUrl(id, 800)).use { i -> temp.outputStream().use { i.copyTo(it) } }
                    temp.renameTo(coverFile(id))
                }
            }
            synchronized(this) {
                val d = items[track.id] ?: return // retiré entre-temps
                if (!part.renameTo(File(dir, d.file))) throw IOException("Écriture impossible")
                items[track.id] = d.copy(status = DownloadStatus.DONE)
                save()
            }
        } finally {
            part.delete()
        }
    }

    @Synchronized fun fail(id: String) {
        items[id]?.let { items[id] = it.copy(status = DownloadStatus.FAILED) }
        save()
    }

    @Synchronized fun clear() = remove(items.keys.toList())

    private fun save() {
        val temp = File(dir, "index.tmp")
        temp.writeText(gson.toJson(items.values.toList()))
        temp.renameTo(index)
        onChange(items.toMap())
    }

    private fun coverFile(id: String) = File(File(dir, "covers"), safe(id))
    private fun fileName(t: Track) = safe(t.id) + "." + safe(t.suffix)
    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9_-]"), "_")
}
