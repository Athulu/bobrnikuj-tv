package pl.bobrnikuj.tv.download

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageCalcTest {
    @Test
    fun deficitIsZeroWhenEnoughSpace() {
        assertEquals(0L, StorageCalc.deficitBytes(free = 2_000_000_000L, needed = 1_000_000_000L, reserve = 500_000_000L))
    }

    @Test
    fun deficitCountsNeededPlusReserve() {
        // free 1.2GB, needed 1GB, reserve 0.5GB -> 300MB missing
        assertEquals(
            300_000_000L,
            StorageCalc.deficitBytes(free = 1_200_000_000L, needed = 1_000_000_000L, reserve = 500_000_000L),
        )
    }

    @Test
    fun selectedBytesSumsAndStillMissingTracksProgress() {
        val deficit = 1_500_000_000L
        val selected = StorageCalc.selectedBytes(listOf(700_000_000L, 600_000_000L))
        assertEquals(1_300_000_000L, selected)
        assertEquals(200_000_000L, StorageCalc.stillMissing(deficit, selected))
        assertEquals(0L, StorageCalc.stillMissing(deficit, 2_000_000_000L))
    }
}
