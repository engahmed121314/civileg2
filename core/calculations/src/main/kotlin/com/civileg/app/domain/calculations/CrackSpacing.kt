package com.civileg.app.domain.calculations

import kotlin.math.min

/**
 * The crack-control rule of SBC 304-CR-18 and ACI 318-14, 24.3: distribution of flexural reinforcement in
 * one-way slabs and beams.
 *
 * Neither code limits a calculated crack width in 24.3. What 24.3.2 limits is the spacing of the bonded
 * reinforcement closest to the tension face, by Table 24.3.2, where cc is the least distance from the surface of
 * the reinforcement to that face:
 *
 *   s <= lesser of  380 (280 / fs) - 2.5 cc      and      300 (280 / fs)      [mm, fs in MPa]
 *
 * fs is the stress in the reinforcement closest to the tension face at service loads, calculated from the
 * unfactored moment, or permitted to be taken as (2/3) fy (24.3.2.1). The two are kept apart here: the permitted
 * value is a permission the clause grants, not a stress the section computed, and a result that used it says so.
 *
 * The z form (Gergely-Lutz), the 145 and 175 kip/in limits, the 0.25 and 0.30 mm allowables and the 1.15 and 1.20
 * hot-climate multipliers that this app carried are not in either document. They are not reproduced here.
 */
object CrackSpacing {

    const val SBC_24_3_2 = "SBC 304-CR-18 24.3.2, Table 24.3.2"
    const val ACI_24_3_2 = "ACI 318-14 24.3.2, Table 24.3.2"

    /**
     * Table 24.3.2, deformed bars or wires, in mm. The first limit falls with cc and with fs; the second does not
     * see cc at all. Neither is clamped: a stress high enough to drive the first limit below zero is the table's
     * own answer that no spacing satisfies it, and clamping it to zero would hide that.
     */
    fun maxSpacingMm(fsMpa: Double, ccMm: Double): Double {
        val ratio = 280.0 / fsMpa
        return min(380.0 * ratio - 2.5 * ccMm, 300.0 * ratio)
    }

    /** 24.3.2.1: fs from the unfactored (service) moment, on the section's own lever arm. */
    fun fsFromServiceMomentMpa(
        serviceMomentKNm: Double,
        asProvidedMm2: Double,
        effectiveDepthMm: Double,
        leverArmFactor: Double = 0.875
    ): Double = serviceMomentKNm * 1e6 / (asProvidedMm2 * leverArmFactor * effectiveDepthMm)

    /** 24.3.2.1: the stress the clause permits in place of the calculated one, 2/3 fy. */
    fun fsPermittedTwoThirdsFyMpa(fyMpa: Double): Double = 2.0 * fyMpa / 3.0

    /**
     * The centre-to-centre spacing the section provides, from the bars it carries: the clear width between the
     * outermost bars, shared out over the gaps between them, plus one bar diameter. A single bar has no neighbour
     * to be spaced from, so its spacing is the clear width the section leaves beside it plus its own diameter.
     *
     * This is the same arithmetic the advanced beam pages run, kept here so the live beam page and those pages
     * cannot drift into two spacings for one section.
     */
    fun spacingProvidedMm(
        widthMm: Double,
        coverMm: Double,
        numberOfBars: Int,
        barDiameterMm: Double
    ): Double {
        require(numberOfBars >= 1) { "a spacing needs at least one bar" }
        val clearWidth = widthMm - 2.0 * coverMm
        val clear = if (numberOfBars > 1) {
            (clearWidth - numberOfBars * barDiameterMm) / (numberOfBars - 1)
        } else {
            clearWidth
        }
        return clear + barDiameterMm
    }
}
