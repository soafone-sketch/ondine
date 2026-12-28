package fr.ondine.player.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import fr.ondine.player.core.HttpStatusException
import fr.ondine.player.core.SubsonicException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Vide la file des téléchargements, même app en arrière-plan ; reprend quand le réseau revient. */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val client = Graph.client ?: return@withContext Result.success()
        while (!isStopped) {
            val track = Graph.downloads.next() ?: break
            try {
                Graph.downloads.fetch(client, track) { isStopped }
            } catch (e: SubsonicException) {
                Graph.downloads.fail(track.id)
            } catch (e: HttpStatusException) {
                Graph.downloads.fail(track.id)
            } catch (e: IOException) {
                return@withContext Result.retry()
            }
        }
        Result.success()
    }

    companion object {
        const val NAME = "downloads"

        fun start(context: Context) {
            val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
