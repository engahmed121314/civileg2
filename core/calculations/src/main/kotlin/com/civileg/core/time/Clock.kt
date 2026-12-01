package com.civileg.core.time

import kotlin.time.ExperimentalTime
import kotlin.time.TimeSource

/** Wall-clock and monotonic time without java.lang.System, for engines and entity defaults. */
object Clock {
    @OptIn(ExperimentalTime::class)
    fun currentTimeMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

    private val origin = TimeSource.Monotonic.markNow()
    fun nanoTime(): Long = origin.elapsedNow().inWholeNanoseconds

    /**
     * Today's date as yyyy-MM-dd. Defaults to the UTC date; the Android app installs a device-local provider
     * at startup so shipped output keeps using the local calendar date.
     */
        var todayIso: () -> String = { utcDate(currentTimeMillis()) }

    fun utcDate(epochMillis: Long): String {
        val z = epochMillis.floorDiv(86_400_000L) + 719_468L
        val era = z.floorDiv(146_097L)
        val doe = z - era * 146_097L
        val yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = doy - (153 * mp + 2) / 5 + 1
        val m = if (mp < 10) mp + 3 else mp - 9
        val y = yoe + era * 400 + if (m <= 2) 1 else 0
        return "${y.toString().padStart(4, '0')}-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
    }
}
