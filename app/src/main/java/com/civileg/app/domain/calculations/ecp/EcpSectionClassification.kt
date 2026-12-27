// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * ECP 205 LRFD 2.3.1 "Classification of Steel Sections": the limiting width to thickness ratios of
 * compression elements, from Table 2.12a (stiffened webs), Table 2.12b (internal flange elements)
 * and Table 2.12c (outstand flanges), with the unstiffened element buckling factor Ksigma of
 * Table 2.14.
 *
 * The print writes every limit as a coefficient over the square root of Fy in t/cm2. The
 * coefficient depends on three things, and the print tabulates a cell for each combination: the
 * element, whether the shape is rolled or welded, and the stress condition across the element. Every
 * cell is carried here as its own named constant, so a caller selects the cell the print prints for
 * its case instead of one pair of limits per element. The printed page of each row is recorded in
 * docs/CLAUSE_LOG.md and is not repeated in this file.
 *
 * 2.3.1.3 prints the consequence for a class 3 section: it is designed as a non-compact one, with
 * the compression elements' effective widths from Table 2.13 (stiffened) and Table 2.14
 * (unstiffened), be = rho b. That effective width route is not implemented here.
 *
 * The engine's sections are rolled profiles, so the rolled row is the one the engine reads. The
 * welded row is transcribed and is not reachable from the engine until a welded shape path exists.
 */
object EcpSectionClassification {

    /** The print's unit for Fy in these tables: 1 t/cm2 = 98.0665 MPa, the conversion this tree states. */
    const val T_PER_CM2_TO_MPA = EcpSteelStrength.T_PER_CM2_TO_MPA

    /** Rolled or welded. Table 2.12c splits its cells on it; Tables 2.12a and 2.12b do not. */
    enum class Fabrication { ROLLED, WELDED }

    /** The column Table 2.12c prints for a flange: compression alone, or compression with bending. */
    enum class OutstandCondition {
        COMPRESSION_DUE_TO_MX,
        COMPRESSION_AND_BENDING_TIP_IN_COMPRESSION,
        COMPRESSION_AND_BENDING_TIP_IN_TENSION
    }

    /** A pair of limits. lambda = coefficient / sqrt(Fy in t/cm2). */
    data class Limits(val compact: Double, val nonCompact: Double)

    /** The two pairs the engine's flexure path reads: the web and the compression flange. */
    data class ISectionFlexureLimits(val web: Limits, val flange: Limits)

    /** Table 2.14, unstiffened elements, buckling factor at psi = f2/f1 = 1, that is uniform compression. */
    const val K_SIGMA_UNIFORM_COMPRESSION = 0.43

    // Table 2.12a, stiffened webs, printed as dw/tw.
    private const val WEB_BENDING_COMPACT = 127.0                    // web in bending, alpha = 0.5
    private const val WEB_COMPRESSION_COMPACT = 58.0                 // web in compression, alpha = 1.0
    private const val WEB_BENDING_COMPRESSION_NUMERATOR = 699.0      // bending and compression, alpha > 0.5: 699/(13 alpha - 1)
    private const val WEB_BENDING_COMPRESSION_INVERSE = 63.6         // bending and compression, alpha <= 0.5: 63.6/alpha
    private const val WEB_BENDING_NONCOMPACT = 222.0                 // psi = -1
    private const val WEB_COMPRESSION_NONCOMPACT = 64.0              // psi = 1
    private const val WEB_BENDING_COMPRESSION_NONCOMPACT = 222.0     // -1 < psi < 1: 222/(2 + psi)
    private const val WEB_TENSION_GRADIENT_NONCOMPACT = 111.0        // psi < -1: 111 (1 - psi) sqrt|psi|

    // Table 2.12b, internal flange elements, printed as b/tf. Bending and compression share a cell.
    private const val INTERNAL_FLANGE_COMPACT = 58.0
    private const val INTERNAL_FLANGE_NONCOMPACT = 64.0

    // Table 2.12c, outstand flanges, printed as c/tf, with alpha c/tf where alpha is below 1.
    private const val OUTSTAND_ROLLED_COMPACT = 16.9
    private const val OUTSTAND_WELDED_COMPACT = 15.3
    private const val OUTSTAND_ROLLED_COMPRESSION_NONCOMPACT = 33.0
    private const val OUTSTAND_WELDED_COMPRESSION_NONCOMPACT = 28.0
    private const val OUTSTAND_ROLLED_BENDING_NONCOMPACT = 50.0      // 50 sqrt(Ksigma)
    private const val OUTSTAND_WELDED_BENDING_NONCOMPACT = 43.0      // 43 sqrt(Ksigma)

    /** Slack for the alpha and psi values that pick a printed cell by exact equality. */
    private const val CELL_TOLERANCE = 1e-9

    /**
     * Table 2.12a, a stiffened web. [alpha] is the fraction of the web depth in compression and
     * [psi] is f2/f1 across it. The compact cells are keyed on alpha and the non-compact ones on
     * psi, exactly as the table prints them.
     */
    fun web(alpha: Double, psi: Double): Limits = Limits(webCompact(alpha), webNonCompact(psi))

    /** Table 2.12a, compact cell, by alpha. */
    fun webCompact(alpha: Double): Double = when {
        alpha >= 1.0 - CELL_TOLERANCE -> WEB_COMPRESSION_COMPACT
        abs(alpha - 0.5) <= CELL_TOLERANCE -> WEB_BENDING_COMPACT
        alpha > 0.5 -> WEB_BENDING_COMPRESSION_NUMERATOR / (13.0 * alpha - 1.0)
        else -> WEB_BENDING_COMPRESSION_INVERSE / alpha
    }

    /** Table 2.12a, non-compact cell, by psi. */
    fun webNonCompact(psi: Double): Double = when {
        abs(psi - 1.0) <= CELL_TOLERANCE -> WEB_COMPRESSION_NONCOMPACT
        abs(psi + 1.0) <= CELL_TOLERANCE -> WEB_BENDING_NONCOMPACT
        psi > -1.0 -> WEB_BENDING_COMPRESSION_NONCOMPACT / (2.0 + psi)
        else -> WEB_TENSION_GRADIENT_NONCOMPACT * (1.0 - psi) * sqrt(abs(psi))
    }

    /** Table 2.12b, an internal flange element. The print prints one pair for bending and compression. */
    fun internalFlange(): Limits = Limits(INTERNAL_FLANGE_COMPACT, INTERNAL_FLANGE_NONCOMPACT)

    /**
     * Table 2.12c, an outstand flange. [alpha] is the print's alpha on c and on Fy, which is 1 for a
     * flange uniformly compressed; [kSigma] comes from Table 2.14 for the element's psi, and the
     * print's own cell for a flange in compression (33 rolled, 28 welded) is the same value at
     * psi = 1, which is why it is carried as its own constant rather than derived.
     */
    fun outstandFlange(
        fabrication: Fabrication,
        condition: OutstandCondition,
        kSigma: Double = K_SIGMA_UNIFORM_COMPRESSION,
        alpha: Double = 1.0
    ): Limits {
        val uniformCompact =
            if (fabrication == Fabrication.ROLLED) OUTSTAND_ROLLED_COMPACT else OUTSTAND_WELDED_COMPACT
        val compact =
            if (condition == OutstandCondition.COMPRESSION_AND_BENDING_TIP_IN_TENSION) {
                uniformCompact / sqrt(alpha)
            } else {
                uniformCompact
            }
        val nonCompact = when {
            condition == OutstandCondition.COMPRESSION_DUE_TO_MX ->
                if (fabrication == Fabrication.ROLLED) {
                    OUTSTAND_ROLLED_COMPRESSION_NONCOMPACT
                } else {
                    OUTSTAND_WELDED_COMPRESSION_NONCOMPACT
                }
            fabrication == Fabrication.ROLLED -> OUTSTAND_ROLLED_BENDING_NONCOMPACT * sqrt(kSigma)
            else -> OUTSTAND_WELDED_BENDING_NONCOMPACT * sqrt(kSigma)
        }
        return Limits(compact, nonCompact)
    }

    /**
     * The limits for an I section bent about its major axis: the web in bending, alpha = 0.5 and
     * psi = -1, and the compression flange, an outstand element in the print's compression and
     * bending column with the tip in compression, uniformly stressed so that psi = 1 and Ksigma is
     * the uniform value of Table 2.14.
     */
    fun iSectionFlexure(fabrication: Fabrication, tFy: Double): ISectionFlexureLimits {
        val root = sqrt(tFy)
        val web = web(alpha = 0.5, psi = -1.0)
        val flange = outstandFlange(
            fabrication = fabrication,
            condition = OutstandCondition.COMPRESSION_AND_BENDING_TIP_IN_COMPRESSION
        )
        return ISectionFlexureLimits(
            web = Limits(web.compact / root, web.nonCompact / root),
            flange = Limits(flange.compact / root, flange.nonCompact / root)
        )
    }
}
