package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.InputGuard
import kotlin.math.max

/**
 * The two ratios the results carry, each in one pure function.
 *
 * Both were assembled inside the function that also sized the member, so no test could hand in the two
 * numbers that make the ratio and read it back: the only assertion available was "the ratio equals what
 * the function returned", which cannot fail unless the engine contradicts itself. The sizing functions
 * now call these, and each ratio is pinned at its limit and one step past it in RatioSeamsTest.
 */
object RatioSeams {

    /**
     * Service soil pressure over the allowable: q / q_allow. 1.0 is the limit, and nothing above it is
     * capped - a footing the engine could not size down prints its real ratio.
     *
     * The allowable is the quantity that can be undefined, so it is guarded here as well as at each
     * engine entry point: a zero or negative divisor has no ratio to report.
     */
    fun soilPressure(pressure: Double, allowable: Double): Double {
        InputGuard.positive("allowable soil pressure", allowable)
        return pressure / allowable
    }

    /**
     * Required steel over provided: As,req / As,prov. 1.0 is the limit.
     *
     * The denominator is floored at 1 mm2/m so that a provided area handed in as zero gives a finite
     * quotient instead of an infinity. The floor is on the divisor, not on the ratio: a slab carrying
     * far more steel than the moment needs reads its real fit, which is the case the removed 0.1 floor
     * on this ratio used to hide.
     */
    fun steelFit(required: Double, provided: Double): Double = required / max(provided, 1.0)

    /**
     * Flexural demand over flexural capacity: M / phi Mn. 1.0 is the limit and nothing above it is
     * capped, so a beam at 220 per cent reads 2.2.
     */
    fun momentUtilization(demand: Double, capacity: Double): Double = demand / divisorFloor(capacity)

    /**
     * Shear demand over shear capacity: Vu / (phi Vc + phi Vs). A name of its own on purpose: a beam that
     * fails in shear fails for a different reason than one that fails in flexure, and the name is what a
     * reader chasing a red value sees before the line number.
     */
    fun shearUtilization(demand: Double, capacity: Double): Double = demand / divisorFloor(capacity)

    /**
     * The depth of the stress block against the balanced depth.
     *
     * The engines reach this quantity by two routes and it is one quantity: K over K_bal in the ECP
     * coefficient method (K = M / (fcu b d^2)), and Rn over Rn,bal in the ACI index method
     * (Rn = M / (phi b d^2)). Both say how far the section has gone toward the balanced block depth.
     * 1.0 is the limit; above it the block has passed the balanced depth and the section needs
     * compression steel or a deeper section. Nothing here caps the ratio, so a section at 1.4 reads 1.4.
     *
     * Named for the quantity rather than as a generic ratio on purpose: a reader chasing a red value
     * needs to know it is the block depth against the balanced depth before the line number.
     */
    fun blockDepthAgainstBalanced(applied: Double, balanced: Double): Double = applied / divisorFloor(balanced)

    /**
     * The divisor floor the beam ratios carried, in one place and unchanged, now shared by every ratio
     * that divides by a computed quantity.
     *
     * There is no clause behind 1e-9. It is a division guard, so that a capacity of zero gives a finite
     * and enormous ratio instead of an infinity. It is not a limit on the ratio - nothing here caps one -
     * and it stays at exactly 1e-9 so that no number this engine reports moves. For
     * [blockDepthAgainstBalanced] it is inert: the balanced coefficient is 0.186 on the ECP slab path
     * and a computed positive coefficient on the beam paths.
     */
    private fun divisorFloor(capacity: Double): Double = max(capacity, 1e-9)

    /**
     * Wall and base steel of a tank: As,req / As,prov, with the 1e-9 divisor floor the tank engine carried.
     *
     * The same quantity as [steelFit] under a different floor, and the two are kept apart on purpose: unifying
     * them would move the ratio in the one state where they differ, a provided area below 1 mm2/m, and that
     * area comes from the tank engine's own bar selection rather than from a caller, so it cannot be ruled out
     * from here. Both floors are division guards; neither is a limit on the ratio.
     */
    fun tankSteelFit(required: Double, provided: Double): Double = required / max(provided, 1e-9)

    /**
     * The largest of the ratios a member reports, with the name of the one that produced it.
     *
     * A max over quantities of different meaning hides which one governs. The result carries the name beside
     * the number, so a wall reading 1.4 says whether the wall steel, the base steel or the shear is at 1.4. On
     * a tie the first candidate named wins, so the caller's list order is the tie-break.
     */
    fun governing(candidates: List<Pair<String, Double>>): Pair<String, Double>? =
        candidates.maxByOrNull { it.second }
}
