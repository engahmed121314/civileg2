package com.civileg.app.domain.calculations.base

/**
 * The state a deflection note carries. The four states are distinct because a reader asks four
 * different questions of them, and a single "not assessed" answers none of them.
 *
 *  - CALCULATED_PASS / CALCULATED_FAIL: a deflection was computed and compared with a limit.
 *  - EXEMPT: a clause exempts the member from the calculation. The note carries that clause so the
 *    reader can check it. This is the only state in which a note may carry no calculated value and
 *    still be a result.
 *  - NOT_CALCULATED: no deflection was computed because an input is missing. The note names that
 *    input, and cites no clause: a missing input is not a code requirement.
 */
enum class DeflectionNoteState { CALCULATED_PASS, CALCULATED_FAIL, EXEMPT, NOT_CALCULATED }

/**
 * The member type a SBC deflection note is about. The code puts the minimum-thickness route in
 * different chapters for slabs and beams, so the clause a note cites depends on the member and not
 * on the engine that happens to be running.
 */
enum class SbcDeflectionMember { ONE_WAY_SLAB, TWO_WAY_SLAB, BEAM }

/**
 * One deflection note, as a value: the sentence a page prints, the state behind it, and the code
 * references it rests on. Sites print [text]; gates read [state] rather than scanning [text] for a
 * phrase, so a wording change cannot flip a verdict.
 *
 * [clauses] holds clause and table numbers as the code prints them, and only ones read from the
 * print for that code. An empty list means no number is established for that code in this lane, and
 * the text says so; it never means the requirement has no clause.
 */
data class SlabDeflectionNote(
    val text: String,
    val state: DeflectionNoteState,
    val clauses: List<String>,
    val missingInput: String? = null,
) {
    /** True when a deflection was actually computed and compared with a limit. */
    val assessed: Boolean
        get() = state == DeflectionNoteState.CALCULATED_PASS || state == DeflectionNoteState.CALCULATED_FAIL

    /** True when the member is exempt from the calculation by a clause rather than assessed. */
    val exempt: Boolean
        get() = state == DeflectionNoteState.EXEMPT
}

/**
 * Builders for the deflection notes of each code.
 *
 * The clause sets are read from the print, not from the sites that already cite them:
 *  - ECP 203/2025: 4-3-1-2 holds the permissible limits (Eq 4-74 L/250, Eq 4-75 L/450 for
 *    cantilevers, Eq 4-76 L/360 for the immediate live-load deflection, Eq 4-77 for the increment,
 *    Eq 4-78 L/480 and Eq 4-79 L/240 for what happens after partitions and cladding). 4-3-1-3 with
 *    4-3-1-3-1 and the span-to-depth table is the exemption route, with the steel adjustment of
 *    Eq 4-81 and the item (ب) limits.
 *  - SBC 304-CR-18: 8.3.2 is the calculated-deflection clause for two-way slabs and 9.3.2 for
 *    beams; both send the numbers to 24.2.2 and its limit table. 9.3.1 with its table is the
 *    minimum-depth route for beams.
 *  - ACI 318M: no print of it is held in this lane, so no ACI number is written here. A note for an
 *    ACI path says the number is not established rather than borrowing an SBC one.
 */
object SlabDeflectionNotes {

    const val ACI_NUMBER_NOT_ESTABLISHED = "the ACI clause number is not established in this lane (no ACI print held)"

    fun ecpCalculated(text: String, passes: Boolean): SlabDeflectionNote = SlabDeflectionNote(
        text = text,
        state = if (passes) DeflectionNoteState.CALCULATED_PASS else DeflectionNoteState.CALCULATED_FAIL,
        clauses = listOf("4-3-1-2"),
    )

    /**
     * [exemptedBy] must say which table or clause was satisfied, by which dimension, against which
     * limit. A note that reads exempt without those is a verdict with nothing behind it, so an empty
     * one is a programming error rather than a wording choice.
     */
    fun ecpExempt(text: String, exemptedBy: String): SlabDeflectionNote {
        require(exemptedBy.isNotBlank()) { "an ECP exemption note must name the table, the dimension and the limit that exempted the member" }
        return SlabDeflectionNote(
            text = "$text (exempted by $exemptedBy)",
            state = DeflectionNoteState.EXEMPT,
            clauses = listOf("4-3-1-3", "4-3-1-3-1"),
        )
    }

    fun ecpNotCalculated(text: String, missingInput: String): SlabDeflectionNote = SlabDeflectionNote(
        text = text,
        state = DeflectionNoteState.NOT_CALCULATED,
        clauses = emptyList(),
        missingInput = missingInput,
    )

    fun sbcCalculated(text: String, passes: Boolean, member: SbcDeflectionMember): SlabDeflectionNote = SlabDeflectionNote(
        text = text,
        state = if (passes) DeflectionNoteState.CALCULATED_PASS else DeflectionNoteState.CALCULATED_FAIL,
        clauses = listOf(calculatedClause(member), "24.2.2"),
    )

    fun sbcExempt(text: String, exemptedBy: String, member: SbcDeflectionMember): SlabDeflectionNote {
        require(exemptedBy.isNotBlank()) { "an SBC exemption note must name the table, the dimension and the limit that exempted the member" }
        return SlabDeflectionNote(
            text = "$text (exempted by $exemptedBy)",
            state = DeflectionNoteState.EXEMPT,
            clauses = exemptionClauses(member),
        )
    }

    fun sbcNotCalculated(text: String, missingInput: String, member: SbcDeflectionMember): SlabDeflectionNote = SlabDeflectionNote(
        text = text,
        state = DeflectionNoteState.NOT_CALCULATED,
        clauses = listOf(calculatedClause(member), "24.2.2"),
        missingInput = missingInput,
    )

    /** 7.3.2 is the calculated-deflection clause for one-way slabs, 8.3.2 for two-way slabs, 9.3.2 for beams; all three send the numbers to Table 24.2.2. */
    private fun calculatedClause(member: SbcDeflectionMember): String = when (member) {
        SbcDeflectionMember.ONE_WAY_SLAB -> "7.3.2"
        SbcDeflectionMember.TWO_WAY_SLAB -> "8.3.2"
        SbcDeflectionMember.BEAM -> "9.3.2"
    }

    /** 7.3.1.1 with Table 7.3.1.1 is the minimum-thickness route for one-way slabs, 8.3.1.2 with Table 8.3.1.2 for two-way slabs with beams, 9.3.1 with Table 9.3.1.1 for beams. */
    private fun exemptionClauses(member: SbcDeflectionMember): List<String> = when (member) {
        SbcDeflectionMember.ONE_WAY_SLAB -> listOf("7.3.1.1", "Table 7.3.1.1")
        SbcDeflectionMember.TWO_WAY_SLAB -> listOf("8.3.1.2", "Table 8.3.1.2")
        SbcDeflectionMember.BEAM -> listOf("9.3.1", "Table 9.3.1.1")
    }

    fun aciNotCalculated(text: String, missingInput: String): SlabDeflectionNote = SlabDeflectionNote(
        text = "$text ($ACI_NUMBER_NOT_ESTABLISHED)",
        state = DeflectionNoteState.NOT_CALCULATED,
        clauses = emptyList(),
        missingInput = missingInput,
    )

    /** ACI exemption: the state is certain, the clause number is not, and the note says both. */
    fun aciExempt(text: String, exemptedBy: String): SlabDeflectionNote {
        require(exemptedBy.isNotBlank()) { "an ACI exemption note must name the table, the dimension and the limit that exempted the member" }
        return SlabDeflectionNote(
            text = "$text (exempted by $exemptedBy; $ACI_NUMBER_NOT_ESTABLISHED)",
            state = DeflectionNoteState.EXEMPT,
            clauses = emptyList(),
        )
    }
}
