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
 * && !isSafe"); this enum is the same rule where the card can read it.
 */
enum class FrameMemberVerdict {
    NOT_ASSESSED,
    SAFE,
    FAIL;

    companion object {
        fun of(assessed: Boolean, isSafe: Boolean): FrameMemberVerdict = when {
            !assessed -> NOT_ASSESSED
            isSafe -> SAFE
            else -> FAIL
        }
    }
}
