package com.civileg.app.domain.calculations.utils

/**
 * What a project's saved designs did when the master schedule was built.
 *
 * The page used to answer that with a count of the designs that exist, which is a different question. A design whose
 * stored result cannot be read, a design whose schedule could not be generated, a design of a type this page does not
 * schedule, a beam whose schedule this page does not issue, and a design whose generator ran and produced no rows all
 * end the same way - no bars - and each is fixed in a different place. So each one is carried with its own reason, and
 * no design is silently absent from a schedule that is still printed.
 *
 * No exception's own text ever reaches the page. A reason is a closed code the screen turns into its own sentence, so
 * a library message, a path, a field name or a stack frame cannot be printed as if it were a finding. A refusal earns
 * its own reason only when it is a typed domain refusal ([Refused]), which is the one case where the wording has been
 * approved; anything else the generator raises is [SkipReason.FAILED] and says only that the schedule could not be
 * generated.
 *
 * This says what is not in the schedule and why. It does not say the schedule is complete: a printed list of omissions
 * is not a completeness claim, and nothing here issues a beam takeoff or a cutting length.
 */
object MasterBbsPlan {

    enum class SkipReason {
        /** The stored result could not be read back into its result type. The record is the fault. */
        UNREADABLE,

        /**
         * A typed domain refusal ([Refused]): the record was read and the schedule declined it on a rule it states.
         * Reserved for refusals that carry approved wording; an exception with a message of its own is
         * [SkipReason.FAILED], because this page must not print wording nobody approved.
         */
        REFUSED,

        /**
         * The schedule could not be generated for this record. The page says that much and nothing more: no exception
         * text, no field name, no library message. It is still a design that contributed no bars, so it is named.
         */
        FAILED,

        /** No schedule is produced for this type on this page. Not a fault: the page does not schedule it here. */
        NOT_SCHEDULED,

        /**
         * A beam: [BbsGenerator.generateBeamBbs] issues no beam schedule at all, so no rows exist for it. This is not a
         * failed takeoff and not a design fault; it is the page's own withholding, and it is named rather than counted.
         */
        BEAM_NOT_ISSUED,

        /** The generator ran and produced no rows: this element is scheduled here and its rows are missing. */
        NO_ROWS
    }

    /** A design that is not in the schedule. There is no free-text field on purpose: the reason is the whole story. */
    data class Skipped(val name: String, val typeName: String, val reason: SkipReason)

    /** Thrown when the stored result cannot be read back into its result type. */
    class Unreadable : Exception()

    /**
     * Thrown when a typed domain refusal declines a record the page could read. It carries no message, so nothing it
     * raises can be printed: the screen's own approved sentence is what the reader sees.
     */
    class Refused : Exception()

    /** One design's outcome. A throw from the outcome function is read as [SkipReason.UNREADABLE] only if typed. */
    sealed class Outcome {
        data class Rows(val rows: List<BbsEntry>) : Outcome()
        object BeamNotIssued : Outcome()
        object NotScheduled : Outcome()
    }

    data class Plan(
        val designCount: Int,
        val elementRows: List<List<BbsEntry>>,
        val skipped: List<Skipped>
    ) {
        /** The project schedule: every design's rows, combined the way the page prints them. */
        val combined: List<BbsEntry> get() = BbsGenerator.combineProjectBbs(elementRows)

        /** Designs that should have contributed rows and did not: unreadable, refused, failed, no rows, or a beam. */
        val dropped: List<Skipped> get() = skipped.filter { it.reason != SkipReason.NOT_SCHEDULED }

        /** True when a beam in this project contributed no rows, so the page owes the reader the reason it did not. */
        val beamsNotInSchedule: Boolean get() = skipped.any { it.typeName == "BEAM" }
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
     * @param outcomeFor reads one design. Returning [Outcome.NotScheduled] says the page does not schedule that type,
     *   [Outcome.BeamNotIssued] says this page issues no beam schedule, throwing [Unreadable] says its stored result
     *   could not be read, throwing [Refused] says a typed refusal declined it, and any other throw says the schedule
     *   could not be generated. None of them is turned into a design with default bars, and none of them carries the
     *   exception's text to the page.
     */
    fun plan(inputs: List<Pair<String, String>>, outcomeFor: (Int) -> Outcome): Plan {
        val elementRows = mutableListOf<List<BbsEntry>>()
        val skipped = mutableListOf<Skipped>()
        inputs.forEachIndexed { index, input ->
            val name = input.first
            val typeName = input.second
            val outcome = try {
                outcomeFor(index)
            } catch (e: java.util.concurrent.CancellationException) {
                // A cancelled load is not a finding about a design.
                throw e
            } catch (e: Unreadable) {
                skipped += Skipped(name, typeName, SkipReason.UNREADABLE)
                null
            } catch (e: Refused) {
                skipped += Skipped(name, typeName, SkipReason.REFUSED)
                null
            } catch (e: Exception) {
                skipped += Skipped(name, typeName, SkipReason.FAILED)
                null
            }
            when (outcome) {
                null -> Unit
                is Outcome.NotScheduled -> skipped += Skipped(name, typeName, SkipReason.NOT_SCHEDULED)
                is Outcome.BeamNotIssued -> skipped += Skipped(name, typeName, SkipReason.BEAM_NOT_ISSUED)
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
