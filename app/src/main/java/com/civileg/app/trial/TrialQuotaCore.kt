// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.trial

/** The two things a free-version user can export a limited number of times per day. */
enum class TrialKind { REPORT, DRAWING }

/**
 * Export counters for one local day. [day] is the epoch day the counts belong to;
 * a state from any other day is stale and counts as zero.
 */
data class TrialState(val reportsUsed: Int, val drawingsUsed: Int, val day: Long = 0) {
    fun used(kind: TrialKind) = if (kind == TrialKind.REPORT) reportsUsed else drawingsUsed
}

/** One place the counters are kept. Returns null when the value is missing or unreadable. */
interface CounterStore {
    fun read(): TrialState?
    fun write(state: TrialState)
}

/**
 * Pure quota logic, no Android types, so it is unit tested on the JVM.
 *
 * The quota is daily: it resets at local midnight, tracked by the epoch day in [today].
 * The counters live in two stores. On every read the higher value of each counter for
 * TODAY wins and is written back to both, so clearing or editing one place does not
 * reset the day, while yesterday's counts simply do not carry over.
 */
class TrialQuotaCore(
    val maxReports: Int,
    val maxDrawings: Int,
    private val first: CounterStore,
    private val second: CounterStore,
    private val today: () -> Long = { java.time.LocalDate.now().toEpochDay() }
) {
    fun max(kind: TrialKind) = if (kind == TrialKind.REPORT) maxReports else maxDrawings

    /** A stored state only counts when it belongs to today. */
    private fun current(s: TrialState?, t: Long): TrialState? = if (s != null && s.day == t) s else null

    @Synchronized
    fun state(): TrialState {
        val t = today()
        val a = current(runCatching { first.read() }.getOrNull(), t)
        val b = current(runCatching { second.read() }.getOrNull(), t)
        val merged = TrialState(
            maxOf(a?.reportsUsed ?: 0, b?.reportsUsed ?: 0),
            maxOf(a?.drawingsUsed ?: 0, b?.drawingsUsed ?: 0),
            t
        )
        if (a != merged) runCatching { first.write(merged) }
        if (b != merged) runCatching { second.write(merged) }
        return merged
    }

    fun remaining(kind: TrialKind): Int = (max(kind) - state().used(kind)).coerceAtLeast(0)

    /**
     * Spend one export of [kind]. Returns the new state, or null when none is left
     * today (nothing is written in that case).
     */
    @Synchronized
    fun tryConsume(kind: TrialKind): TrialState? {
        val s = state()
        if (s.used(kind) >= max(kind)) return null
        val next = if (kind == TrialKind.REPORT) s.copy(reportsUsed = s.reportsUsed + 1)
        else s.copy(drawingsUsed = s.drawingsUsed + 1)
        runCatching { first.write(next) }
        runCatching { second.write(next) }
        return next
    }
}
