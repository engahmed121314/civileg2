package com.civileg.app.ui.compose.screens

/**
 * What a member's badge may say, decided in one place rather than in each card.
 *
 * The frames page can print a verdict that is not the record's. When a reopened record's load-bearing settings were
 * never stated and nobody has reviewed them, FrameAnalysisViewModel.verdictTrusted is false and the recomputed result
 * is not the one the record was designed under. A green badge on that result still reads as a pass to anyone who
 * scrolls past the banner, so an untrusted pass gets its own state instead of borrowing the pass.
 *
 * Two things this deliberately does not do. It does not launder a computed failure into a neutral badge: a member the
 * engine failed stays failed whether or not the settings were reviewed, because hiding a failure is the more expensive
 * mistake. And it does not invent a fourth colour for a member no check ran for: NOT_ASSESSED already means exactly
 * that, and an unassessed member is not a verdict to trust or distrust.
 */
enum class FrameVerdictBadge {
    /** No check ran for this member: neither a pass nor a failure was computed. */
    NOT_ASSESSED,

    /** A pass was computed, but on settings the record did not state and nobody has confirmed. */
    NOT_VERIFIED,

    /** A check ran and passed, on settings the record states or the engineer confirmed. */
    PASS,

    /** A check ran and failed. Trust does not change this one. */
    FAIL;

    companion object {
        fun of(assessed: Boolean, isSafe: Boolean, verdictTrusted: Boolean): FrameVerdictBadge = when {
            !assessed -> NOT_ASSESSED
            !isSafe -> FAIL
            !verdictTrusted -> NOT_VERIFIED
            else -> PASS
        }
    }
}
