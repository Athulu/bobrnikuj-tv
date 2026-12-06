package pl.bobrnikuj.tv.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetentionPolicyTest {
    @Test
    fun expiresAfterConfiguredDays() {
        val downloadedAt = 1_000_000_000_000L
        assertEquals(
            downloadedAt + 7 * RetentionPolicy.MILLIS_PER_DAY,
            RetentionPolicy.expiresAt(downloadedAt, 7),
        )
    }

    @Test
    fun expiredOnlyAfterDeadline() {
        val downloadedAt = 1_000_000_000_000L
        val expiresAt = RetentionPolicy.expiresAt(downloadedAt, 7)
        assertFalse(RetentionPolicy.isExpired(expiresAt, expiresAt - 1))
        assertTrue(RetentionPolicy.isExpired(expiresAt, expiresAt + 1))
        assertFalse(RetentionPolicy.isExpired(expiresAt, expiresAt))
    }
}
