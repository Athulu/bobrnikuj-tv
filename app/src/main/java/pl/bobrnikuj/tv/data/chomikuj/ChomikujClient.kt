package pl.bobrnikuj.tv.data.chomikuj

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

/**
 * Unofficial chomikuj.pl Mobile API v3 client, ported 1:1 from
 * chomik-explorer/src/main/api.js.
 */
class ChomikujClient(
    private val http: OkHttpClient,
) {
    companion object {
        const val BASE_URL = "https://mobile.chomikuj.pl"
        const val CLIENT_VERSION = "3.8.4"
        const val SECRET = "wzrwYua$.DSe8suk!`'2"
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }

    private val deviceId: String = UUID.randomUUID().toString()

    @Volatile
    var apiKey: String? = null
        private set

    @Volatile
    var account: ChomikujAccount? = null
        private set

    fun md5(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun sign(path: String, query: String?, body: String?): String {
        var raw = if (path.startsWith("/")) path.substring(1) else path
        if (query != null) raw += "?" + query
        if (body != null) raw += body
        raw += SECRET
        return md5(raw)
    }

    private fun userAgent(): String = "android/$CLIENT_VERSION ($deviceId; Google Pixel 6)"

    private suspend fun request(
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JSONObject? = null,
        retries: Int = 2,
    ): JSONObject? = withContext(Dispatchers.IO) {
        val urlBuilder = BASE_URL.toHttpUrl().newBuilder().addPathSegments(path.trim('/'))
        query.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
        val url = urlBuilder.build()
        val queryString = if (query.isEmpty()) null else
            query.entries.joinToString("&") { "${it.key}=${it.value}" }
        val bodyString = body?.toString()
        val token = sign(path, queryString, bodyString)

        var attempt = 0
        while (true) {
            attempt++
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent())
                .header("Accept", "application/json")
                .header("Token", token)
            apiKey?.let { builder.header("Api-Key", it) }
            if (bodyString != null) {
                builder.method(method, bodyString.toRequestBody(JSON))
            } else {
                builder.method(method, null)
            }
            val req = builder.build()

            val response: okhttp3.Response = try {
                http.newCall(req).execute()
            } catch (e: java.io.IOException) {
                if (attempt <= retries) {
                    delay(500L * (1L shl (attempt - 1)))
                    continue
                }
                throw ChomikujApiException(
                    "No connection to chomikuj.pl.",
                    kind = ChomikujApiException.Kind.NETWORK
                )
            }

            response.use { res ->
                val text = res.body?.string().orEmpty()
                val data = runCatching { if (text.isBlank()) null else JSONObject(text) }.getOrNull()
                when {
                    (res.code == 429 || res.code >= 500) && attempt <= retries -> {
                        delay(500L * (1L shl attempt))
                    }
                    res.code == 429 || res.code >= 500 -> throw ChomikujApiException(
                        data?.optString("Message") ?: "Server error (HTTP ${res.code}).",
                        status = res.code,
                        kind = ChomikujApiException.Kind.API,
                    )
                    res.code == 401 || res.code == 403 -> throw ChomikujApiException(
                        data?.optString("Message") ?: "Session expired or access denied.",
                        status = res.code,
                        code = data?.optInt("Code") ?: 0,
                        kind = ChomikujApiException.Kind.AUTH,
                    )
                    !res.isSuccessful -> throw ChomikujApiException(
                        data?.optString("Message") ?: "Server error (HTTP ${res.code}).",
                        status = res.code,
                        code = data?.optInt("Code") ?: 0,
                    )
                    else -> return@withContext data
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    suspend fun login(username: String, password: String): ChomikujAccount {
        apiKey = null
        account = null
        val data = request(
            "POST", "/api/v3/account/login",
            body = JSONObject()
                .put("AccountName", username)
                .put("Password", password),
            retries = 1,
        )
        val key = data?.optString("ApiKey").orEmpty()
        if (key.isEmpty()) {
            throw ChomikujApiException(
                "Sign-in failed — check your credentials.",
                kind = ChomikujApiException.Kind.AUTH
            )
        }
        apiKey = key
        account = ChomikujAccount(
            name = data?.optString("AccountName").orEmpty().ifBlank { username },
            accountId = data?.optLong("AccountId", 0) ?: 0,
        )
        return account!!
    }

    fun restoreSession(apiKeyValue: String, accountName: String, accountId: Long) {
        apiKey = apiKeyValue
        account = ChomikujAccount(accountName, accountId)
    }

    fun clearSession() {
        apiKey = null
        account = null
    }

    suspend fun listFolder(parentId: Long, page: Int = 1): ChomikujFolderPage {
        val data = request(
            "GET", "/api/v3/folders",
            query = mapOf("Parent" to parentId.toString(), "page" to page.toString()),
        ) ?: return ChomikujFolderPage(emptyList(), emptyList(), false)

        val folders = data?.optObjectList("Folders").orEmpty().map { f ->
            ChomikujFolder(
                id = f.optLong("Id"),
                parentId = f.optLong("ParentId"),
                accountId = f.optLong("AccountId"),
                name = f.optString("Name"),
                isHidden = f.optBoolean("IsHidden"),
                hasPassword = f.optBoolean("HasPassword"),
            )
        }
        val files = data?.optObjectList("Files").orEmpty().map { f ->
            val ext = f.optString("FileType")
            val base = f.optString("FileName")
            val name = if (ext.isNotBlank() && !base.lowercase().endsWith(".$ext".lowercase())) {
                "$base.$ext"
            } else base
            ChomikujFile(
                fileId = f.optLong("FileId"),
                name = name,
                type = ext,
                sizeKB = f.optLong("Size", 0),
                mediaType = f.optString("MediaType"),
                isHidden = f.optBoolean("IsHidden"),
            )
        }
        return ChomikujFolderPage(
            folders = folders,
            files = files,
            hasNext = data.optBoolean("IsNextPageAvailable"),
        )
    }

    suspend fun getDownloadUrl(fileId: Long): ChomikujDownloadInfo {
        val data = request(
            "GET", "/api/v3/files/download",
            query = mapOf("FileId" to fileId.toString()),
        )
        val url = data?.optString("FileUrl").orEmpty()
        if (url.isEmpty()) {
            val code = data?.optInt("Code") ?: 0
            if (code == 605) {
                throw ChomikujApiException("Download blocked by the server.", code = 605)
            }
            throw ChomikujApiException("Could not obtain a download link.")
        }
        return ChomikujDownloadInfo(url = url)
    }
}

private fun JSONObject.optObjectList(key: String): List<JSONObject> {
    val arr: JSONArray = if (has(key) && !isNull(key)) getJSONArray(key) else return emptyList()
    return (0 until arr.length()).map { arr.getJSONObject(it) }
}
