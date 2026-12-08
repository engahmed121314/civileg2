package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SlendernessClass
import kotlin.math.sqrt

/**
 * The second direction of a column: the slenderness ratio in the direction perpendicular to the plane that was
 * designed, from an effective buckling length the engineer DECLARES.
 *
 * A plane analysis cannot produce that length - its end-stiffness ratios belong to the plane - so it is an input and is
 * never derived here. While it is blank the direction is not evaluated, and the caller carries that state to the
 * verdict: an unchecked direction that reads as a passed one is the defect this rule exists to close.
 *
 * The side is the section dimension in the direction under consideration, which is what the codes say it is:
 * ACI 318-14 6.2.5.1(b)/(c) takes r as 0.30 times the dimension in the direction stability is being considered for a
 * rectangular column and 0.25 D for a circular one, SBC 304-CR-18 6.2.5.1 carries the same words, and ECP 203-2025
 * 6-4-4 defines lambda_t = He/t and lambda_b = He/b, each with He in the direction under consideration. One section
 * side for both directions is not one of the code's definitions.
 *
 * One rule, both pages: the frames page (FrameColumnDesigner) and the standalone columns page (CalculatorEngine) call
 * this, so the two cannot drift on lambda_b, on which Table 6-7 / 6-8 pair applies, or on what counts as above the
 * ceiling.
 */
object OutOfPlaneSlenderness {

    /** ACI 318-14 6.2.5(a) / SBC 304-CR-18 6.2.5(a): the 22 the app applies to both directions of both codes. */
    const val ACI_SBC_LIMIT = 22.0

    /**
     * @param evaluated false when no length was declared, or the side is not known: [lambda] and [band] are then not a
     *                  verdict and no caller may print them as one.
     * @param band      Short / Slender / NotPermitted against the pair that applies. Null when not evaluated.
     */
    data class Result(
        val evaluated: Boolean,
        val effectiveLengthMm: Double,
        val sideMm: Double,
        val lambda: Double,
        val shortLimit: Double,
        val maxLimit: Double,
        val slender: Boolean,
        val notPermitted: Boolean,
        val band: SlendernessClass?
    )

    /**
     * @param code          the selected code: ECP compares lambda_b with Table 6-7 / 6-8, ACI and SBC with 22.
     * @param declaredHeMm  the out-of-plane effective length the engineer entered, mm, or null when it was not entered.
     * @param sideMm        the section dimension in the out-of-plane direction, mm (b, or D for a circle).
     * @param braced        the minor-axis bracing condition, which picks the ECP Table 6-7 / 6-8 pair. ACI and SBC
     *                      compare with 22 whatever it is, so it is not consulted there.
     * @param circular      a circular section takes the lambda_D pair, and the side is its diameter.
     */
    fun evaluate(
        code: DesignCode,
        declaredHeMm: Double?,
        sideMm: Double,
        braced: Boolean = true,
        circular: Boolean = false
    ): Result {
        val limits = if (code == DesignCode.ECP) {
            EcpColumnRules.slendernessLimits(braced, circular)
        } else {
            EcpColumnRules.SlendernessLimits(ACI_SBC_LIMIT, ACI_SBC_LIMIT)
        }
        val evaluated = declaredHeMm != null && declaredHeMm > 0.0 && sideMm > 0.0
        if (!evaluated) {
            return Result(
                evaluated = false, effectiveLengthMm = 0.0, sideMm = sideMm, lambda = 0.0,
                shortLimit = limits.shortLimit, maxLimit = limits.maxLimit,
                slender = false, notPermitted = false, band = null
            )
        }
        val he = declaredHeMm!!
        // ECP folds the radius of gyration into its own definition (lambda_b = He/b). ACI 6.2.5.1 and SBC 6.2.5.1 give
        // r = 0.30 times the dimension, which is the same ratio the app writes as side / root 12.
        val lambda = if (code == DesignCode.ECP) he / sideMm else he / (sideMm / sqrt(12.0))
        val slender = lambda > limits.shortLimit + 1e-9
        val notPermitted = lambda > limits.maxLimit + 1e-9
        return Result(
            evaluated = true, effectiveLengthMm = he, sideMm = sideMm, lambda = lambda,
            shortLimit = limits.shortLimit, maxLimit = limits.maxLimit,
            slender = slender, notPermitted = notPermitted,
            // NotPermitted is ECP's own band: above Table 6-8 the code gives no method for the member. ACI and SBC
            // have no such ceiling - above 22 the column is slender and gets magnified - so 22 is reported as the
            // limit and the band stays Slender. The caller still sees notPermitted above 22 for ACI and SBC, which is
            // what the frames page refuses on: this page designs one direction, so above 22 the other one is not
            // designed here. That is a fact about the page, not a band of the code.
            band = when {
                code == DesignCode.ECP && notPermitted -> SlendernessClass.NotPermitted
                slender -> SlendernessClass.Slender
                else -> SlendernessClass.Short
            }
        )
    }
}
