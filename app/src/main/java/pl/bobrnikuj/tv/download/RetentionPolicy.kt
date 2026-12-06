package pl.bobrnikuj.tv.download

object RetentionPolicy {
    const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L

    fun expiresAt(downloadedAtMillis: Long, retentionDays: Int): Long =
        downloadedAtMillis + retentionDays * MILLIS_PER_DAY

    fun isExpired(expiresAtMillis: Long, nowMillis: Long): Boolean =
        expiresAtMillis < nowMillis
}
