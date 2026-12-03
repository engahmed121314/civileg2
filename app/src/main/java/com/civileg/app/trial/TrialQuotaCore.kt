package com.civileg.app.trial

/** The two things a free-trial user can export a limited number of times. */
enum class TrialKind { REPORT, DRAWING }

data class TrialState(val reportsUsed: Int, val drawingsUsed: Int) {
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
 * The counters live in two stores. On every read the higher value of each counter wins
 * and is written back to both, so clearing or editing one place does not reset the trial.
 */
class TrialQuotaCore(
    val maxReports: Int,
    val maxDrawings: Int,
    private val first: CounterStore,
    private val second: CounterStore
) {
    fun max(kind: TrialKind) = if (kind == TrialKind.REPORT) maxReports else maxDrawings

    @Synchronized
    fun state(): TrialState {
        val a = runCatching { first.read() }.getOrNull()
        val b = runCatching { second.read() }.getOrNull()
        val merged = TrialState(
            maxOf(a?.reportsUsed ?: 0, b?.reportsUsed ?: 0),
            maxOf(a?.drawingsUsed ?: 0, b?.drawingsUsed ?: 0)
        )
        if (a != merged) runCatching { first.write(merged) }
        if (b != merged) runCatching { second.write(merged) }
        return merged
    }

    fun remaining(kind: TrialKind): Int = (max(kind) - state().used(kind)).coerceAtLeast(0)

    /**
     * Spend one export of [kind]. Returns the new state, or null when none is left
     * (nothing is written in that case).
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
