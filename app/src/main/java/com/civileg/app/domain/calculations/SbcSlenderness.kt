// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import kotlin.math.abs
import kotlin.math.min

/**
 * SBC 304 6.2.5, the slenderness limit for a compression member.
 *
 * The clause lets second-order effects be neglected when kl/r is not more than 34 + 12 (M1/M2) and not more than 40. It is a
 * criterion on the ratio, not a single number: 22 is the value of 34 + 12(M1/M2) at M1/M2 = -1 and 40 is the cap, and between
 * them the limit depends on the end moments the frame actually produced.
 *
 * Sign convention, stated because the ratio is meaningless without it: the end moments are the frame's own diagram values at
 * the two ends of the member. M1 is the smaller of the two in magnitude and M2 the larger. Ends bending the member the same
 * way (single curvature) give the ratio a NEGATIVE sign, and ends bending it the opposite way (double curvature) give it a
 * positive sign, so the ratio lies in -1..1 and the limit in 22..40.
 *
 * 6.2.5 offers two criteria, not one formula at two settings: (a) for a column not braced against sidesway, klu/r at most
 * 22, no ratio involved; (b) for a column braced against sidesway, klu/r at most 34 + 12(M1/M2), capped at 40 by (c). An
 * unbraced column therefore takes 22 outright, and the ratio only enters for a braced one.
 *
 * Not checked here, and stated on the page: the clause's bracing condition - bracing elements with at least twelve times the
 * gross lateral stiffness of the columns. The page takes the declared Braced/Unbraced input as the user's answer about his own
 * frame and does not verify that condition.
 */
data class SbcEndMoments(val combination: String, val momentI: Double, val momentJ: Double)

data class SbcSlendernessLimit(
    val limit: Double,
    /** M1/M2 as defined above, negative for single curvature. */
    val ratio: Double,
    /** Which of the clause's two bounds produced the number, with the arithmetic that produced it. */
    val criterion: String,
    /** The combination whose end moments gave this limit; empty for a sway frame, where no ratio enters. */
    val combination: String
)

object SbcSlenderness {

    /** 6.2.5 at M1/M2 = -1, and the whole limit for a sway frame. */
    const val SWAY_LIMIT = 22.0
    const val BASE = 34.0
    const val FACTOR = 12.0
    const val CAP = 40.0

    /** M1/M2 from the two end moments, in the convention stated above. */
    fun ratio(momentI: Double, momentJ: Double): Double {
        val big = maxOf(abs(momentI), abs(momentJ))
        if (big <= 1e-9) return 0.0
        val small = minOf(abs(momentI), abs(momentJ))
        val singleCurvature = (momentI >= 0.0) == (momentJ >= 0.0)
        val r = (small / big).coerceIn(0.0, 1.0)
        return if (singleCurvature) -r else r
    }

    /**
     * The limit for one member. Null when the frame is braced and no combination produced end moments: the ratio cannot be
     * computed, and 22 would be a default nobody asked for.
     */
    fun decide(braced: Boolean, ends: List<SbcEndMoments>): SbcSlendernessLimit? {
        if (!braced) {
            return SbcSlendernessLimit(
                limit = SWAY_LIMIT,
                ratio = 0.0,
                criterion = "6.2.5(a): not braced against sidesway, klu/r <= 22",
                combination = ""
            )
        }
        if (ends.isEmpty()) return null
        var best: SbcSlendernessLimit? = null
        for (end in ends) {
            val r = ratio(end.momentI, end.momentJ)
            val raw = BASE + FACTOR * r
            val limit = min(raw, CAP)
            // (a) and (b) are two different criteria, not one formula at two settings: (a) is the sway limit and does not
            // involve the ratio at all, (b) is the braced limit and does, and (c) caps it.
            val criterion = if (raw > CAP) {
                "6.2.5(b): braced against sidesway, 34 + 12(M1/M2) = %.1f, capped at %.0f by 6.2.5(c)".format(raw, CAP)
            } else {
                "6.2.5(b): braced against sidesway, 34 + 12(M1/M2) = %.1f".format(raw)
            }
            val candidate = SbcSlendernessLimit(limit, r, criterion, end.combination)
            val current = best
            if (current == null || candidate.limit < current.limit) best = candidate
        }
        return best
    }
}
