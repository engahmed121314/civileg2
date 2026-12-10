package com.civileg.app.domain.calculations.utils

/**
 * What a project's saved designs did when the master schedule was built.
 *
 * The page used to answer that with a count of the designs that exist, which is a different question. A design whose
 * stored result cannot be read, a design of a type this page does not schedule, and a design whose generator ran and
 * produced no rows all end the same way - no bars - and each is fixed in a different place. So each one is carried
 * with its own reason, and no design is silently absent from a schedule that is still printed.
 */
object MasterBbsPlan {

    enum class SkipReason {
        /** The stored result could not be read back into its result type. A record fault, not a scope note. */
        UNREADABLE,

        /** No schedule is produced for this type on this page. Not a fault: the page does not schedule it here. */
        NOT_SCHEDULED,

        /** The generator ran and produced no rows: this element is scheduled here and its rows are missing. */
        NO_ROWS
    }

    data class Skipped(val name: String, val typeName: String, val reason: SkipReason)

    /** One design's outcome. A throw from the outcome function is read as [SkipReason.UNREADABLE]. */
    sealed class Outcome {
        data class Rows(val rows: List<BbsEntry>) : Outcome()
        object NotScheduled : Outcome()
    }

    data class Plan(
        val designCount: Int,
        val elementRows: List<List<BbsEntry>>,
        val skipped: List<Skipped>
    ) {
        /** The project schedule: every design's rows, combined the way the page prints them. */
        val combined: List<BbsEntry> get() = BbsGenerator.combineProjectBbs(elementRows)

        /** Designs that should have contributed rows and did not: unreadable, or scheduled with nothing to show. */
        val dropped: List<Skipped> get() = skipped.filter { it.reason != SkipReason.NOT_SCHEDULED }

        /** Beams that carry no rows, by name. Counted from what happened, never from the fact that a beam exists. */
        val beamsWithoutRows: List<String> get() = dropped.filter { it.typeName == "BEAM" }.map { it.name }

        /** Every design that is not a beam and did not make it in, with its reason. */
        val otherSkipped: List<Skipped> get() = skipped.filter { it.typeName != "BEAM" }
    }

    enum class EmptyState { NONE, NO_DESIGNS, NO_ROWS }

    /**
     * What the page shows when the combined schedule is empty.
     *
     * Written as one function because the condition that used to sit in the screen -
     * `designCount == 0 || beamsWithoutSchedule == 0` - was false for a project with a single beam in it, which is
     * the case the app is used in, so the page printed nothing at all: no rows and no message.
     */
    fun emptyState(plan: Plan): EmptyState = when {
        plan.designCount == 0 -> EmptyState.NO_DESIGNS
        plan.combined.isEmpty() -> EmptyState.NO_ROWS
        else -> EmptyState.NONE
    }

    /**
     * Builds the plan from the project's designs.
     *
     * @param inputs one (name, type name) per saved design, in the order the outcome function expects.
     * @param outcomeFor reads one design. Returning [Outcome.NotScheduled] says the page does not schedule that type;
     *   throwing says its stored result could not be read. Neither is turned into a design with default bars.
     */
    fun plan(inputs: List<Pair<String, String>>, outcomeFor: (Int) -> Outcome): Plan {
        val elementRows = mutableListOf<List<BbsEntry>>()
        val skipped = mutableListOf<Skipped>()
        inputs.forEachIndexed { index, (name, typeName) ->
            val outcome = try {
                outcomeFor(index)
            } catch (e: Exception) {
                skipped += Skipped(name, typeName, SkipReason.UNREADABLE)
                null
            }
            when (outcome) {
                null -> Unit
                is Outcome.NotScheduled -> skipped += Skipped(name, typeName, SkipReason.NOT_SCHEDULED)
                is Outcome.Rows -> if (outcome.rows.isEmpty()) {
                    skipped += Skipped(name, typeName, SkipReason.NO_ROWS)
                } else {
                    elementRows += outcome.rows
                }
            }
        }
        return Plan(inputs.size, elementRows, skipped)
    }
}
