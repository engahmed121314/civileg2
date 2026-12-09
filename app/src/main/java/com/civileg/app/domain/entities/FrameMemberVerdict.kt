package com.civileg.app.domain.entities

/**
 * The verdict a frame member's card may print, decided in one place and in one order.
 *
 * Whether the member was assessed comes first, because an unassessed member has no verdict at all: its
 * [FrameColumnDesign.isSafe] is false only because nothing was designed, and reading it first paints a red card
 * around a member nothing was checked on, with the reason line printed inside it. isSafe is therefore read only
 * after [assessed], and only an assessed member can come out SAFE or FAIL.
 *
 * The frame summary already applies this order when it counts unsafe members ("(column == null || column.assessed)
 * && !isSafe"); this enum is the same rule where the card can read it, and the column sheet, its PDF and its card
 * read it through ColumnStatus.of, so the three surfaces cannot disagree.
 *
 * [failedCheck] is the one thing that outranks that order, because a check that ran and failed is itself an
 * assessment of that check: a column whose axial value falls outside the formula's domain can still fail its
 * reinforcement ratio, and that failure is a verdict, not a gap. A caller with no per-check state leaves it false
 * and gets the member order unchanged.
 */
enum class FrameMemberVerdict {
    NOT_ASSESSED,
    SAFE,
    FAIL;

    companion object {
        fun of(assessed: Boolean, isSafe: Boolean, failedCheck: Boolean = false): FrameMemberVerdict = when {
            failedCheck -> FAIL
            !assessed -> NOT_ASSESSED
            isSafe -> SAFE
            else -> FAIL
        }
    }
}
