package pl.bobrnikuj.tv.download

import android.os.StatFs
import java.io.File

object StorageMath {
    fun freeBytes(dir: File): Long = runCatching {
        StatFs(dir.absolutePath).availableBytes
    }.getOrDefault(0L)

    fun deficitBytes(free: Long, needed: Long, reserve: Long): Long =
        StorageCalc.deficitBytes(free, needed, reserve)

    fun selectedBytes(sizes: Iterable<Long>): Long =
        StorageCalc.selectedBytes(sizes)
}
