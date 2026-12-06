package pl.bobrnikuj.tv.download

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.buffer
import okio.sink
import okio.source
import pl.bobrnikuj.tv.data.chomikuj.ChomikujApiException
import pl.bobrnikuj.tv.ChomikujSession
import pl.bobrnikuj.tv.data.db.AppDatabase
import pl.bobrnikuj.tv.data.db.DownloadEntity
import pl.bobrnikuj.tv.domain.DownloadItem
import pl.bobrnikuj.tv.domain.DownloadRequest
import pl.bobrnikuj.tv.domain.DownloadStatus
import pl.bobrnikuj.tv.domain.MediaKind
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Single-active FIFO download queue. Files land in the app-private downloads
 * directory and are tracked in Room. `.part` files allow resuming via Range;
 * an expired link is resolved again and retried once.
 */
class DownloadManager(
    private val scope: CoroutineScope,
    private val chomikuj: ChomikujSession,
    private val db: AppDatabase,
    private val http: OkHttpClient,
    private val downloadsDir: File,
    private val retentionDaysProvider: () -> Int,
) {
    companion object {
        fun sanitizeName(name: String): String {
            val cleaned = name.replace(Regex("[<>:\"/\\\\|?*\\u0000-\\u001f]"), "_")
                .replace(Regex("\\s+$"), "")
                .replace(Regex("[. ]+$"), "")
            return cleaned.ifBlank { "video" }.take(180)
        }

        fun partFileName(name: String): String = sanitizeName(name) + ".part"
    }

    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = _items.asStateFlow()
    private val _itemsLoaded = MutableStateFlow(false)
    val itemsLoaded: StateFlow<Boolean> = _itemsLoaded.asStateFlow()

    private val queue = ArrayDeque<DownloadRequest>()
    private val enqueueMutex = Mutex()
    private var activeJob: Job? = null
    private var activeRequest: DownloadRequest? = null

    init {
        downloadsDir.mkdirs()
        scope.launch {
            db.downloadDao().observeAll().collect { entities ->
                _items.value = entities.map { it.toDomain() }
                _itemsLoaded.value = true
            }
        }
    }

    fun item(fileId: Long): DownloadItem? = _items.value.firstOrNull { it.fileId == fileId }

    suspend fun localPath(fileId: Long): File? {
        val entity = withContext(Dispatchers.IO) { db.downloadDao().get(fileId) }
        return entity?.localPath?.let { File(it) }
    }

    private fun candidatePath(name: String): String =
        File(downloadsDir, sanitizeName(name)).absolutePath

    fun enqueue(request: DownloadRequest) {
        val existing = item(request.fileId)
        if (existing != null) {
            if (existing.status == DownloadStatus.DOWNLOADING || existing.status == DownloadStatus.QUEUED) {
                cancel(request.fileId)
                return
            }
            if (existing.status == DownloadStatus.DONE) return
        }
        scope.launch(Dispatchers.IO) {
            enqueueMutex.withLock {
                // Re-check inside the lock: a fast double-click must not queue twice.
                if (activeRequest?.fileId == request.fileId ||
                    queue.any { it.fileId == request.fileId }
                ) {
                    cancel(request.fileId)
                    return@withLock
                }
                val current = db.downloadDao().get(request.fileId)
                if (current != null && current.status == DownloadStatus.DONE.name) return@withLock
                if (current != null && current.status == DownloadStatus.DOWNLOADING.name) {
                    cancel(request.fileId)
                    return@withLock
                }
            db.downloadDao().upsert(
                DownloadEntity(
                    fileId = request.fileId,
                    name = request.name,
                    sizeBytes = request.sizeBytes,
                    chomikPath = request.chomikPath,
                    localPath = null,
                    status = DownloadStatus.QUEUED.name,
                    progressBytes = 0,
                    downloadedAt = null,
                    expiresAt = null,
                    kind = request.kind.name,
                    refKey = request.refKey,
                    error = null,
                )
            )
            queue.addLast(request)
            }
            pump()
        }
    }

    fun cancel(fileId: Long) {
        if (activeRequest?.fileId == fileId) {
            activeJob?.cancel()
            activeJob = null
            activeRequest = null
        } else {
            queue.removeAll { it.fileId == fileId }
        }
        scope.launch(Dispatchers.IO) {
            val entity = db.downloadDao().get(fileId) ?: return@launch
            File(candidatePath(entity.name) + ".part").delete()
            db.downloadDao().delete(fileId)
            pump()
        }
    }

    fun retry(fileId: Long) {
        scope.launch(Dispatchers.IO) {
            val entity = db.downloadDao().get(fileId) ?: return@launch
            db.downloadDao().upsert(entity.copy(status = DownloadStatus.QUEUED.name, error = null))
            queue.addLast(
                DownloadRequest(
                    fileId = entity.fileId,
                    name = entity.name,
                    sizeBytes = entity.sizeBytes,
                    chomikPath = entity.chomikPath,
                    kind = runCatching { MediaKind.valueOf(entity.kind) }.getOrDefault(MediaKind.MOVIE),
                    refKey = entity.refKey,
                )
            )
            pump()
        }
    }

    suspend fun deleteLocal(fileId: Long) {
        withContext(Dispatchers.IO) {
            val entity = db.downloadDao().get(fileId)
            entity?.localPath?.let { path ->
                File(path).delete()
                File(path + ".part").delete()
            }
            File(candidatePath(entity?.name ?: "") + ".part").delete()
            db.downloadDao().delete(fileId)
        }
    }

    fun deleteAll() {
        scope.launch(Dispatchers.IO) {
            db.downloadDao().getAll().forEach { entity ->
                entity.localPath?.let { File(it).delete() }
                File(candidatePath(entity.name) + ".part").delete()
            }
            db.downloadDao().deleteAll()
        }
    }

    private fun pump() {
        if (activeJob?.isActive == true || queue.isEmpty()) return
        val request = queue.removeFirst()
        activeRequest = request
        activeJob = scope.launch(Dispatchers.IO) {
            try {
                runDownload(request)
            } finally {
                activeRequest = null
                activeJob = null
                if (queue.isNotEmpty()) pump()
            }
        }
    }

    private suspend fun runDownload(request: DownloadRequest) {
        val dest = File(downloadsDir, sanitizeName(request.name))
        val part = File(dest.absolutePath + ".part")

        var attempt = 0
        var lastError: ChomikujApiException? = null
        while (attempt < 2) {
            attempt++
            val entity = db.downloadDao().get(request.fileId) ?: return
            db.downloadDao().upsert(
                entity.copy(
                    status = DownloadStatus.DOWNLOADING.name,
                    progressBytes = if (part.exists()) part.length() else 0L,
                    error = null,
                )
            )

            val fileUrl = try {
                chomikuj.call { it.getDownloadUrl(request.fileId) }.url
            } catch (e: ChomikujApiException) {
                lastError = e
                break
            } catch (e: Exception) {
                lastError = ChomikujApiException(e.message ?: "Download failed.")
                break
            }

            try {
                val startedAt = if (part.exists()) part.length() else 0L
                val builder = Request.Builder()
                    .url(fileUrl)
                    .header(
                        "User-Agent",
                        "android/3.8.4 (00000000-0000-0000-0000-000000000000; Google Pixel 6)"
                    )
                    .header("Accept", "*/*")
                if (startedAt > 0) builder.header("Range", "bytes=$startedAt-")

                val call = http.newCall(builder.build())
                // Long downloads must survive slow/stalling connections: the
                // client-level 30 s read timeout is disabled for this call.
                call.timeout().timeout(0, TimeUnit.MILLISECONDS)
                currentCoroutineContext().job.invokeOnCompletion { call.cancel() }
                call.execute().use { res ->
                    when {
                        res.code == 206 -> {
                            streamToPart(part, startedAt, request, res.body?.source())
                            finalize(request, part, dest)
                            return
                        }
                        res.code == 403 -> {
                            // Link expired — resolve a fresh one and retry once.
                            part.delete()
                            lastError = ChomikujApiException("Download link expired.")
                        }
                        res.code == 416 -> {
                            if (part.exists() && part.length() >= request.sizeBytes) {
                                finalize(request, part, dest)
                                return
                            }
                            // Range not satisfiable and the part is too short:
                            // restart cleanly on the next attempt.
                            part.delete()
                            lastError = ChomikujApiException("HTTP 416 — restarting.")
                        }
                        res.code == 200 -> {
                            part.delete()
                            streamToPart(part, 0L, request, res.body?.source())
                            finalize(request, part, dest)
                            return
                        }
                        else -> lastError = ChomikujApiException("HTTP ${res.code}")
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                part.delete()
                db.downloadDao().markError(request.fileId, "Cancelled")
                throw e
            } catch (e: ChomikujApiException) {
                if (!currentCoroutineContext().isActive) part.delete()
                lastError = e
                break
            } catch (e: Exception) {
                if (!currentCoroutineContext().isActive) part.delete()
                lastError = ChomikujApiException(e.message ?: "Network error.")
                break
            }
        }
        db.downloadDao().markError(request.fileId, lastError?.message ?: "Download failed.")
    }

    private suspend fun streamToPart(
        part: File,
        startAt: Long,
        request: DownloadRequest,
        source: okio.Source?,
    ) {
        if (source == null) throw ChomikujApiException("Empty response body.")
        val sink = part.sink(append = startAt > 0).buffer()
        sink.use {
            source.use {
                var bytes = startAt
                var lastEmit = 0L
                val buffer = okio.Buffer()
                while (true) {
                    val read = it.read(buffer, 64L * 1024L)
                    if (read == -1L) break
                    sink.write(buffer, read)
                    bytes += read
                    val now = System.currentTimeMillis()
                    // Keep Room writes / UI emissions light on low-power boxes.
                    if (now - lastEmit >= 500) {
                        lastEmit = now
                        db.downloadDao().get(request.fileId)?.let { entity ->
                            db.downloadDao().upsert(
                                entity.copy(
                                    status = DownloadStatus.DOWNLOADING.name,
                                    progressBytes = bytes,
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun finalize(request: DownloadRequest, part: File, dest: File) {
        val target = uniqueTarget(dest)
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        val entity = db.downloadDao().get(request.fileId) ?: return
        val now = System.currentTimeMillis()
        db.downloadDao().upsert(
            entity.copy(
                localPath = target.absolutePath,
                status = DownloadStatus.DONE.name,
                progressBytes = target.length(),
                downloadedAt = now,
                expiresAt = RetentionPolicy.expiresAt(now, retentionDaysProvider()),
                error = null,
            )
        )
    }

    private fun uniqueTarget(dest: File): File {
        if (!dest.exists() && !File(dest.absolutePath + ".part").exists()) return dest
        val ext = dest.extension
        val base = dest.name.removeSuffix(".$ext")
        var index = 1
        while (true) {
            val candidate = File(dest.parentFile, "$base ($index).$ext")
            if (!candidate.exists() && !File(candidate.absolutePath + ".part").exists()) {
                return candidate
            }
            index++
        }
    }
}

private fun DownloadEntity.toDomain(): DownloadItem = DownloadItem(
    fileId = fileId,
    name = name,
    sizeBytes = sizeBytes,
    status = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.ERROR),
    progressBytes = progressBytes,
    downloadedAt = downloadedAt,
    expiresAt = expiresAt,
    kind = runCatching { MediaKind.valueOf(kind) }.getOrDefault(MediaKind.MOVIE),
    refKey = refKey,
    error = error,
)
