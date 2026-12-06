package pl.bobrnikuj.tv.data.chomikuj

data class ChomikujAccount(
    val name: String,
    val accountId: Long,
)

data class ChomikujFolder(
    val id: Long,
    val parentId: Long,
    val accountId: Long,
    val name: String,
    val isHidden: Boolean,
    val hasPassword: Boolean,
)

data class ChomikujFile(
    val fileId: Long,
    val name: String,
    val type: String,
    val sizeKB: Long,
    val mediaType: String,
    val isHidden: Boolean,
)

data class ChomikujFolderPage(
    val folders: List<ChomikujFolder>,
    val files: List<ChomikujFile>,
    val hasNext: Boolean,
)

data class ChomikujDownloadInfo(
    val url: String,
)

class ChomikujApiException(
    message: String,
    val status: Int = 0,
    val code: Int = 0,
    val kind: Kind = Kind.API,
) : Exception(message) {
    enum class Kind { NETWORK, AUTH, API }

    val isAuth: Boolean
        get() = kind == Kind.AUTH || status == 401 || status == 403
}
