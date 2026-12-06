package pl.bobrnikuj.tv.download

/** Pure storage math (no Android dependencies) so it can be unit tested. */
object StorageCalc {
    /** How many bytes must be freed for [needed] to fit with [reserve] headroom. */
    fun deficitBytes(free: Long, needed: Long, reserve: Long): Long =
        (needed + reserve - free).coerceAtLeast(0L)

    /** Bytes freed by the selected candidates in total. */
    fun selectedBytes(sizes: Iterable<Long>): Long = sizes.sum()

    /** Bytes still missing after freeing [selectedBytes]. */
    fun stillMissing(deficit: Long, selectedBytes: Long): Long =
        (deficit - selectedBytes).coerceAtLeast(0L)
}
