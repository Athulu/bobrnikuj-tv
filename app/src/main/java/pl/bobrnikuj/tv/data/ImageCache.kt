package pl.bobrnikuj.tv.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** Simple disk-cached image loader (no extra dependencies). */
class ImageCache(
    context: Context,
    private val http: OkHttpClient,
) {
    // filesDir keeps artwork across system cache cleanups (the user asked for
    // images to be fetched once and reused, not re-downloaded).
    private val dir: File = File(context.filesDir, "image_cache").apply { mkdirs() }

    private fun keyFor(url: String): String =
        MessageDigest.getInstance("MD5").digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    suspend fun load(url: String, maxDimension: Int = 512): Bitmap? = withContext(Dispatchers.IO) {
        val file = File(dir, keyFor(url))
        if (file.exists() && file.length() > 0) {
            return@withContext decode(file, maxDimension)
        }
        val tmp = File(dir, keyFor(url) + ".tmp")
        try {
            val request = Request.Builder().url(url).header("Accept", "image/*").build()
            http.newCall(request).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val body = res.body ?: return@withContext null
                tmp.outputStream().use { out -> body.byteStream().use { it.copyTo(out) } }
            }
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
            decode(file, maxDimension)
        } catch (e: Exception) {
            tmp.delete()
            null
        }
    }

    private fun decode(file: File, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxDimension ||
            bounds.outHeight / (sample * 2) >= maxDimension
        ) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    suspend fun prefetch(url: String) {
        if (url.isBlank()) return
        if (File(dir, keyFor(url)).exists()) return
        load(url, maxDimension = 1024)
    }
}
