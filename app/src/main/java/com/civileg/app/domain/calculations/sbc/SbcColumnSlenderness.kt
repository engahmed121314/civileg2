package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ColumnBracing
import java.util.Locale
import kotlin.math.abs

/**
 * SBC 304-CR-18 6.2.5 (printed p.34): when slenderness effects may be neglected, and which limit decides it.
 *
 * 6.2.5(a): columns NOT braced against sidesway, kl/r <= 22.
 * 6.2.5(b): columns braced against sidesway, kl/r <= 34 + 12(M1/M2), M1/M2 negative if the column is bent in single
 * curvature and positive for double curvature.
 * 6.2.5(c): kl/r <= 40, as well as 6.2.5(b). Both limits apply to a braced column, and the smaller governs.
 *
 * Exceeding the limits does not refuse the column. 6.2.6 sends it to a second-order analysis, which on this app's pages is
 * the 6.6.4 moment magnification. SBC 304 has no "not permitted" slenderness ceiling of the kind ECP 203 Table 6-8 has,
 * so this classifier never returns one, and no ECP limit number appears here.
 *
 * M1/M2 is formed from the two end moments of one combination, as the frame analysis reports them: FrameAnalysisEngine's
 * diagram convention, which is sagging positive (M(0) = -m_i at the I end and +m_j at the J end). In that convention two
 * end moments of the SAME sign are single curvature, so the ratio carries a minus sign, and opposite signs give the
 * positive ratio of double curvature. Both values are reduced to M1/M2 with M1 the smaller magnitude.
 */
enum class SbcSlendernessReason { NoEndMoments, NoGeometry }

data class SbcSlendernessResult(
    val assessed: Boolean,
    val reason: SbcSlendernessReason? = null,
    val kluOverR: Double = 0.0,
    val neglected: Boolean = false,
    val limit: Double = 0.0,
    val limitClause: String = "",
    val ratioTerm: Double? = null,
    val m1OverM2: Double? = null,
    val basis: String = ""
)

object SbcColumnSlenderness {

    /** 6.2.5(a): a column not braced against sidesway. */
    const val UNSWAY_LIMIT = 22.0

    /** 6.2.5(b): 34 + 12(M1/M2). */
    const val BRACED_BASE = 34.0

    /** 6.2.5(c): the cap that applies as well as 6.2.5(b). */
    const val BRACED_CAP = 40.0

    private fun fmt(v: Double): String = String.format(Locale.ROOT, "%.1f", v)

    /**
     * @param kluMm effective length, k * lu, in mm.
     * @param rMm radius of gyration, mm (6.2.5.1: I/A, or 0.30 times the dimension for a rectangular column).
     * @param bracing the declared bracing of the story. The 12-times-stiffness test in 6.2.5 that permits a story to be
     * considered braced is not computed: this app has no such input, so the declaration is what decides, and the basis
     * sentence says so rather than calling the column braced on its own authority.
     * @param mEndIKnM moment at the I end of the governing combination, sagging-positive as the analysis reports it, or
     * null when the analysis gave no such pair.
     * @param mEndJKnM moment at the J end of the same combination.
     */
    fun classify(
        kluMm: Double,
        rMm: Double,
        bracing: ColumnBracing,
        mEndIKnM: Double?,
        mEndJKnM: Double?,
        combinationName: String?
    ): SbcSlendernessResult {
        if (kluMm <= 0.0 || rMm <= 0.0) {
            return SbcSlendernessResult(
                assessed = false, reason = SbcSlendernessReason.NoGeometry,
                basis = "the effective length or the radius of gyration is zero, so kl/r cannot be formed"
            )
        }
        val ratio = kluMm / rMm
        val declared = if (bracing == ColumnBracing.Braced) "declared braced" else "declared unbraced"
        val bracingNote = " (bracing $declared; the 12-times-stiffness test of 6.2.5 that permits a story to be " +
            "considered braced is not computed here)"

        if (bracing != ColumnBracing.Braced) {
            // 6.2.5(a): a column not braced against sidesway.
            return SbcSlendernessResult(
                assessed = true,
                kluOverR = ratio,
                neglected = ratio <= UNSWAY_LIMIT + 1e-9,
                limit = UNSWAY_LIMIT,
                limitClause = "6.2.5a",
                basis = "kl/r = ${fmt(ratio)} against ${fmt(UNSWAY_LIMIT)}, Eq 6.2.5a for a column not braced " +
                    "against sidesway$bracingNote"
            )
        }

        if (mEndIKnM == null || mEndJKnM == null) {
            return SbcSlendernessResult(
                assessed = false, reason = SbcSlendernessReason.NoEndMoments, kluOverR = ratio,
                basis = "no end moments for combination ${combinationName ?: "(none)"}, so M1/M2 of Eq 6.2.5b " +
                    "cannot be formed and the braced limit cannot be decided"
            )
        }
        val m1 = minOf(abs(mEndIKnM), abs(mEndJKnM))
        val m2 = maxOf(abs(mEndIKnM), abs(mEndJKnM))
        if (m2 < 1e-9) {
            return SbcSlendernessResult(
                assessed = false, reason = SbcSlendernessReason.NoEndMoments, kluOverR = ratio,
                basis = "both end moments of combination ${combinationName ?: "(none)"} are zero, so M1/M2 of " +
                    "Eq 6.2.5b cannot be formed and the braced limit cannot be decided"
            )
        }
        val sameSign = (mEndIKnM >= 0.0) == (mEndJKnM >= 0.0)
        val m1OverM2 = (if (sameSign) -1.0 else 1.0) * (m1 / m2)
        val term = BRACED_BASE + 12.0 * m1OverM2
        val limit = minOf(term, BRACED_CAP)
        val clause = if (term <= BRACED_CAP + 1e-9) "6.2.5b" else "6.2.5c"
        val curvature = if (sameSign) "single curvature, negative by 6.2.5" else "double curvature, positive by 6.2.5"
        return SbcSlendernessResult(
            assessed = true,
            kluOverR = ratio,
            neglected = ratio <= limit + 1e-9,
            limit = limit,
            limitClause = clause,
            ratioTerm = term,
            m1OverM2 = m1OverM2,
            basis = "kl/r = ${fmt(ratio)} against 34 + 12(M1/M2) = 34 + 12(${fmt(m1OverM2)}) = ${fmt(term)} " +
                "(Eq 6.2.5b) and 40 (Eq 6.2.5c); the governing limit is ${fmt(limit)} by Eq $clause; " +
                "M1/M2 from the end moments of combination ${combinationName ?: "(none)"}, $curvature$bracingNote"
        )
    }
}
