package pl.bobrnikuj.tv.download

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import pl.bobrnikuj.tv.data.db.AppDatabase
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Deletes expired downloads (local files only) and orphaned `.part` files.
 * Scheduled daily and executed once on app start.
 */
class CleanupWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    companion object {
        const val UNIQUE_PERIODIC = "bobrnikuj_cleanup_periodic"
        const val UNIQUE_ONCE = "bobrnikuj_cleanup_once"

        fun schedulePeriodic(context: Context) {
            val request = PeriodicWorkRequestBuilder<CleanupWorker>(24, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request
            )
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<CleanupWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_ONCE, ExistingWorkPolicy.REPLACE, request
            )
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val db = AppDatabase.build(applicationContext)
            val now = System.currentTimeMillis()
            val downloads = db.downloadDao().getAll()
            val playingFileId = applicationContext
                .getSharedPreferences("bobrnikuj_playback", Context.MODE_PRIVATE)
                .getLong("playing_file_id", -1L)
            // Names of `.part` files belonging to queued/running downloads:
            // the worker must never touch them, even when they are old.
            val activeParts = downloads
                .filter { it.status == "DOWNLOADING" || it.status == "QUEUED" }
                .map { DownloadManager.partFileName(it.name) }
                .toSet()
            for (entity in downloads) {
                val expired = entity.expiresAt != null && entity.expiresAt < now
                val file = entity.localPath?.let { File(it) }
                val isPlaying = entity.fileId == playingFileId
                // Only completed downloads are candidates; failed/queued rows
                // keep their retry state and their `.part` files.
                val missing = entity.status == "DONE" && (file == null || !file.exists())
                if (!isPlaying && entity.status == "DONE" && (expired || missing)) {
                    file?.delete()
                    file?.let { File(it.absolutePath + ".part").delete() }
                    db.downloadDao().delete(entity.fileId)
                }
            }
            // Orphaned .part files older than 24h.
            val dir = File(applicationContext.getExternalFilesDir(null) ?: applicationContext.filesDir, "downloads")
            dir.listFiles()?.forEach { f ->
                val isActive = f.name in activeParts
                if (f.name.endsWith(".part") && !isActive &&
                    now - f.lastModified() > 24L * 60L * 60L * 1000L
                ) {
                    f.delete()
                }
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
