package com.civileg.app.domain.calculations.ecp

import kotlin.math.max
import kotlin.math.sqrt

<<<<<<< HEAD
/** ECP 203-2025 rules, each verified against the supplied ECP 203/2025 scan
 * (per-rule printed citations below).
=======
/** ECP 203-2025 rules transcribed from the supplied primary scan.
>>>>>>> origin/master
 * This is a bounded rule set, not a complete joist design or detailing approval.
 * No hook, support length, exposure or load decomposition is assumed.
 */
object ECP2020JoistRules {
    const val EDITION = "ECP 203-2025"

    data class GeometryCheck(val clause: String, val requirement: String, val passed: Boolean)

<<<<<<< HEAD
    /** ECP 203-2025 6-2-2-1 (printed, Fig 6-4, verified against the page render). Dimensions in mm. */
=======
    /** ECP 203-2025 6-2-2-2-1 hollow-block ribs and Fig 6-4 (printed p.6-14): e <= 700, b >= max(100, t/3), ts >= max(50, e/10). Dimensions in mm. */
>>>>>>> origin/master
    fun geometry(webWidth: Double, ribSpacing: Double, depth: Double, topping: Double): List<GeometryCheck> {
        require(listOf(webWidth, ribSpacing, depth, topping).all { it.isFinite() && it > 0 })
        val clear = ribSpacing - webWidth
        return listOf(
<<<<<<< HEAD
            GeometryCheck("ECP 203-2025 6-2-2-1", "Clear block width must be positive and at most 700 mm", clear > 0 && clear <= 700),
            GeometryCheck("ECP 203-2025 6-2-2-1", "Rib width must be at least max(100 mm, total depth / 3)", webWidth >= max(100.0, depth / 3)),
            GeometryCheck("ECP 203-2025 6-2-2-1", "Topping must be at least max(50 mm, clear block width / 10) and less than total depth", topping >= max(50.0, clear / 10) && topping < depth)
        )
    }

    /** ECP 203-2025 §6-2-3 item 1, printed, verified against the page render): the rib spacing may be increased up to 1.50 m. */
    fun waffleRibSpacingLimitMm(): Double = 1500.0

    /** ECP 203-2025 §6-2-3 item 3, printed, verified against the page render): rib width at least max(t/4, 100 mm), t = total slab thickness. */
    fun waffleRibWidthLimitMm(totalDepthMm: Double): Double {
        require(totalDepthMm.isFinite() && totalDepthMm > 0)
        return max(100.0, totalDepthMm / 4.0)
    }

    /** ECP 203-2025 §6-2-3 item 2, printed, verified against the page render): topping at least max(e/12, 50 mm), e = clear width between ribs. */
    fun waffleToppingLimitMm(clearBlockMm: Double): Double {
        require(clearBlockMm.isFinite() && clearBlockMm > 0)
        return max(50.0, clearBlockMm / 12.0)
    }

    /** ECP 203-2025 §6-2-1-1-1 item أ, printed, verified against
     * the page render), expressly referenced for rib spans by the §6-2-2-4
     * general notes, printed. Total slab thickness,
=======
            GeometryCheck("ECP 203-2025 6-2-2-2-1", "Clear block width must be positive and at most 700 mm", clear > 0 && clear <= 700),
            GeometryCheck("ECP 203-2025 6-2-2-2-1", "Rib width must be at least max(100 mm, total depth / 3)", webWidth >= max(100.0, depth / 3)),
            GeometryCheck("ECP 203-2025 6-2-2-2-1", "Topping must be at least max(50 mm, clear block width / 10) and less than total depth", topping >= max(50.0, clear / 10) && topping < depth)
        )
    }

    /** ECP 203-2025 6-2-1-1-1-أ (printed p.6-3): clear span + slab thickness or 1.05 x clear span,
     * whichever is larger, not more than the centre-to-centre distance; referenced for
     * ribs by 6-2-2-4 (printed p.6-15). Total slab thickness,
>>>>>>> origin/master
     * not topping or effective depth. Simple span only in this workflow.
     */
    fun simpleRibEffectiveSpanMm(clearSpanMm: Double, totalDepthMm: Double,
        leftSupportWidthMm: Double, rightSupportWidthMm: Double): Double {
        require(listOf(clearSpanMm, totalDepthMm, leftSupportWidthMm, rightSupportWidthMm).all { it.isFinite() && it > 0 })
        val centerToCenter = clearSpanMm + leftSupportWidthMm / 2 + rightSupportWidthMm / 2
        return minOf(maxOf(clearSpanMm + totalDepthMm, 1.05 * clearSpanMm), centerToCenter)
    }

<<<<<<< HEAD
    /** ECP 203-2025 §6-2-2-2, printed..6-15, verified
     * against the page render). This gives count only, not cross-rib design.
=======
    /** ECP 203-2025 6-2-2-2 (printed pp.6-14/6-15): live load <= 3 kN/m2 and span > 5.0 m needs one
     * cross rib at midspan; live load > 3 kN/m2 needs one for spans 4.0 to 7.0 m and three above 7.0 m.
     * This gives count only, not cross-rib design.
>>>>>>> origin/master
     * A live-load intensity is required, never inferred from a factored moment.
     */
    fun crossRibCount(effectiveSpanMm: Double, liveLoadKnM2: Double): Int {
        require(effectiveSpanMm.isFinite() && effectiveSpanMm > 0)
        require(liveLoadKnM2.isFinite() && liveLoadKnM2 >= 0)
        return if (liveLoadKnM2 <= 3.0) {
            if (effectiveSpanMm > 5000) 1 else 0
        } else when {
            effectiveSpanMm > 7000 -> 3
            effectiveSpanMm >= 4000 -> 1
            else -> 0
        }
    }

    data class CrossRibMinimums(val count: Int, val minimumWebWidthMm: Double,
        val minimumTotalDepthMm: Double, val minimumBottomAreaMm2: Double,
        val topToActualBottomAreaRatio: Double = 0.5)

<<<<<<< HEAD
    /** ECP 203-2025 §6-2-2-2, printed..6-15. Minimum section and bottom steel
=======
    /** ECP 203-2025 6-2-2-2 (printed p.6-15). Minimum section and bottom steel
>>>>>>> origin/master
     * are no less than the main ribs. Top steel must be at least half the
     * ACTUAL cross-rib bottom steel, not simply half this minimum.
     * No demand, position for three ribs, bar selection or anchorage is inferred.
     */
    fun crossRibMinimums(effectiveSpanMm: Double, liveLoadKnM2: Double,
        mainWebWidthMm: Double, mainTotalDepthMm: Double, mainBottomAreaMm2: Double): CrossRibMinimums? {
        require(listOf(mainWebWidthMm, mainTotalDepthMm, mainBottomAreaMm2).all { it.isFinite() && it > 0 })
        val count = crossRibCount(effectiveSpanMm, liveLoadKnM2)
        return if (count == 0) null else CrossRibMinimums(count, mainWebWidthMm, mainTotalDepthMm, mainBottomAreaMm2)
    }

<<<<<<< HEAD
    /** Eq4-9, ECP 203-2025 printed (; checked: 0.225 sqrt(fcu)/fy >= 1.1/fy, 30% increase of the calculated steel capped at it). Web width for T/L sections.
=======
    /** ECP 203-2025 Eq 4-9 (printed p.4-10). Web width for T/L sections.
>>>>>>> origin/master
     * Ac floors use the gross WEB area, not the flange or effective b*d area.
     * The 30% alternative uses calculated demand and is capped at the Eq4-9
     * amount. Independent gross-area floors remain mandatory.
     */
    fun minimumFlexuralSteelMm2(
        fcu: Double, fy: Double, webWidth: Double, depth: Double,
        effectiveDepth: Double, calculatedArea: Double, deformed: Boolean
    ): Double {
        require(listOf(fcu, fy, webWidth, depth, effectiveDepth).all { it.isFinite() && it > 0 })
        require(effectiveDepth < depth)
        require(calculatedArea.isFinite() && calculatedArea >= 0)
        val equationArea = max(0.225 * sqrt(fcu) / fy, 1.1 / fy) * webWidth * effectiveDepth
        // ECP 203-2025 (4-2-1-2-ح-1): plain/mild 0.25%; high-grade 0.15% (fcu <= 30), 0.18% (fcu >= 40), linear between.
        val floorRatio = if (!deformed) 0.0025 else when {
            fcu <= 30.0 -> 0.0015
            fcu >= 40.0 -> 0.0018
            else -> 0.0015 + 0.0003 * (fcu - 30.0) / 10.0
        }
        val demandAlternative = if (calculatedArea < equationArea) minOf(1.3 * calculatedArea, equationArea) else equationArea
        return max(demandAlternative, floorRatio * webWidth * depth)
    }

<<<<<<< HEAD
    /** §4-2-2-1-6(د)(2), ECP 203-2025 printed, read at 300 dpi): concrete-only shear design per Eq (4-29) is
     * allowed for buried beams and hollow-block slabs when the depth does not exceed 250 mm, 2.5 x the T-flange thickness,
     * or half the stem width (عرض الجذع), whichever is larger. [stemWidthMm] is the web (stem) width of the rib, as printed.
     * [toppingMm] = 0 means the flange thickness was not supplied, so that alternative drops out (stricter, never wider).
=======
    /** ECP 203-2025 4-2-4-1-6-د-2 (printed p.4-23). Geometric eligibility
     * only for concrete-only design of buried beams and hollow-block ribs.
>>>>>>> origin/master
     * Passing this limit is not the shear demand check or full detailing.
     */
    fun concreteOnlyDepthLimitMm(toppingMm: Double, stemWidthMm: Double): Double {
        require(toppingMm.isFinite() && toppingMm >= 0)
        require(stemWidthMm.isFinite() && stemWidthMm > 0)
        return maxOf(250.0, 2.5 * toppingMm, stemWidthMm / 2.0)
    }

<<<<<<< HEAD
    fun concreteOnlyGeometryEligible(depthMm: Double, toppingMm: Double, stemWidthMm: Double): Boolean {
        require(depthMm.isFinite() && depthMm > 0)
        return depthMm <= concreteOnlyDepthLimitMm(toppingMm, stemWidthMm)
    }

    /** ECP 203-2025 Table 4-13, printed, verified against the
     * page render), required by §4-3-6 ب on: general elements,
     * including ribs, not the walls/solid-slab branch. Largest-bar floor also
     * applies (table footnote). Tables2-21..23 durability exposure/mix requirements,
     * fire, execution tolerance and special exposure requirements remain separate.
     * Table4-13 is not the complete durability-cover chain.
=======
    /** ECP 203-2025 Table 4-13 (printed p.4-72), first-to-fourth exposure degrees, general elements incl. ribs,
     * not the walls/solid-slab branch. Largest-bar floor also applies.
     * Durability exposure/mix requirements, fire, execution tolerance
     * and special exposure requirements remain separate. Table 4-13 is not
     * the complete durability-cover chain.
>>>>>>> origin/master
     */
    fun minimumCrackControlRibCoverMm(fcu: Double, exposure: com.civileg.app.domain.calculations.utils.JoistDetailCase.Exposure,
        largestBarMm: Double): Double {
        require(fcu.isFinite() && fcu > 0 && largestBarMm.isFinite() && largestBarMm > 0)
        val lowStrength = fcu <= 25.0
        val table = when (exposure) {
            com.civileg.app.domain.calculations.utils.JoistDetailCase.Exposure.PROTECTED_INTERIOR -> if (lowStrength) 25.0 else 20.0
            com.civileg.app.domain.calculations.utils.JoistDetailCase.Exposure.UNPROTECTED -> if (lowStrength) 30.0 else 25.0
            com.civileg.app.domain.calculations.utils.JoistDetailCase.Exposure.HARMFUL -> if (lowStrength) 35.0 else 30.0
            com.civileg.app.domain.calculations.utils.JoistDetailCase.Exposure.CORROSIVE -> if (lowStrength) 45.0 else 40.0
        }
        return maxOf(table, largestBarMm)
    }

<<<<<<< HEAD
    /** ECP 203-2025 §7-3-1 (under §7-3; the 2020 edition numbered it §7-3-3-1),
     * printed, Figs 7-2a/b on, verified against
     * the page render).
=======
    /** ECP 203-2025 7-3-3-1 (printed p.7-6) and Fig 7-2-a (p.7-7): b = max(bar dia, 1.5 x max aggregate).
>>>>>>> origin/master
     * Individual equal-diameter bars, one layer. No bundles or second layer.
     */
    fun minimumIndividualBarClearMm(diameterMm: Int, aggregateMm: Double): Double {
        require(diameterMm > 0 && aggregateMm.isFinite() && aggregateMm > 0)
        return maxOf(diameterMm.toDouble(), 1.5 * aggregateMm)
    }

    fun individualBarsFit(webWidthMm: Double, coverMm: Double, linkMm: Double,
        diameterMm: Int, count: Int, aggregateMm: Double): Boolean {
        require(count > 0 && listOf(webWidthMm, coverMm, linkMm).all { it.isFinite() && it >= 0 })
        val needed = count.toDouble() * diameterMm + (count - 1).toDouble() * minimumIndividualBarClearMm(diameterMm, aggregateMm)
        return needed <= webWidthMm - 2 * (coverMm + linkMm)
    }

<<<<<<< HEAD
    /** Eq4-29, ECP 203-2025 printed (; checked 0.16 sqrt(fcu/γc)). Concrete-only threshold, not total shear
=======
    /** ECP 203-2025 Eq 4-29 (printed p.4-19). Concrete-only threshold, not total shear
>>>>>>> origin/master
     * resistance where web reinforcement is required. No ACI phi factor.
     */
    fun concreteOnlyShearKn(fcu: Double, webWidth: Double, effectiveDepth: Double): Double {
        require(listOf(fcu, webWidth, effectiveDepth).all { it.isFinite() && it > 0 })
        return 0.16 * sqrt(fcu / 1.5) * webWidth * effectiveDepth / 1000
    }

<<<<<<< HEAD
    /** ECP 203-2025 Eq 4-66 printed, Eq 4-67,
     * Tables 4-7/4-8, verified against the page renders;
     * αβ = 0.75 for straight deformed tension bars; deformed floor max(40φ, 300 mm)
     * on). Straight, individual, deformed tension bars only. No excess-steel
=======
    /** ECP 203-2025 4-2-5-1: Eq 4-66 (printed p.4-50), Eq 4-67 and the 40 phi / 300 mm floor (p.4-51), Table 4-7 (p.4-52), Table 4-8.
     * Straight, individual, deformed tension bars only. No excess-steel
>>>>>>> origin/master
     * reduction, bundling, hooks or laps. Top-position eta is explicit.
     */
    fun straightTensionDevelopmentMm(
        fcu: Double, fy: Double, diameterMm: Int, concreteCastBelowMm: Double
    ): Double {
        require(fcu.isFinite() && fcu in 20.0..60.0)
        require(fy.isFinite() && fy in setOf(350.0, 400.0, 420.0, 500.0))
        require(fy < 500 || fcu >= 30)
        require(diameterMm > 6 && diameterMm <= 50)
        require(concreteCastBelowMm.isFinite() && concreteCastBelowMm >= 0)
        val eta = if (concreteCastBelowMm > 300) 1.3 else 1.0
        val bond = 0.30 * sqrt(fcu / 1.5)
        val length = 0.75 * eta * (fy / 1.15) * diameterMm / (4 * bond)
        return max(length, max(40.0 * diameterMm, 300.0))
    }
}
