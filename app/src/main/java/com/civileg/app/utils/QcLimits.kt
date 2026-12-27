// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode

data class QcLimit(
    val value: Double,
    val unit: String,
    val reference: String
)

enum class ElementType { SLAB, BEAM, COLUMN, FOUNDATION, WALL }

enum class ExposureClass { C0, C1, C2 }

/**
 * The screening limits a quality-control page compares an inspector's reading against.
 *
 * Each number is read under the code the page is running, from the same place the design pages read it:
 *  - cover, ACI and SBC: the rows of Table 20.6.1.3.1 the slab, wall and column pages detail from. ACI and
 *    SBC take different rows because the app's design defaults do: ACI details the not-exposed row, SBC the
 *    exposed one its hot, saline environment calls for.
 *  - cover, ECP: [CodeProvisions]' values, the same ones the ECP beam and column pages design to.
 *  - development length: [RcDevelopmentLength], the engine the beam, slab and detailing pages call. The QC
 *    page had a second expression of its own here, and it was 25% short of the ECP length the app's own lap
 *    tool reports for the same bar.
 *
 * What this page still does not collect is the exposure condition, and every cover reference says which row
 * it therefore stands on rather than presenting one row as the code's only answer.
 */
object QcLimits {

    private fun coverReference(code: DesignCode, member: String, mm: Double, exposed: Boolean): String {
        val row = if (exposed) "exposed to weather or in contact with ground" else
            "not exposed to weather or in contact with ground"
        return "${code.version} Table 20.6.1.3.1: $row; $member — ${mm.toInt()} mm. This page collects no " +
            "exposure condition, so it takes the row the ${code.name} design pages detail this member with"
    }

    private fun ecpCoverReference(element: ElementType): String = when (element) {
        ElementType.FOUNDATION ->
            "ECP 203 preliminary foundation cover screen; Table 4-13 gives cover by exposure class and " +
                "fcu, which this page does not collect"
        else ->
            "ECP 203 Table 4-13 preliminary cover screen; the exposure class and fcu the table keys on " +
                "are not collected on this page"
    }

    /**
     * Cover, read per code from the source the design pages read it from.
     *
     * ACI and SBC come from [CodeProvisions], whose cover values are the rows of Table 20.6.1.3.1 those pages
     * detail with: ACI the not-exposed rows (slab and wall 20 mm, beam and column 40 mm) and SBC the exposed
     * rows its hot, saline environment calls for (slab and wall 40 mm, beam and column 50 mm). ECP comes from
     * the same provisions object (slab and wall 25 mm, beam and column 40 mm). A foundation is cast against
     * ground under every code, which is Table 20.6.1.3.1's 75 mm row; ECP's Table 4-13 keys that cover on the
     * exposure class, so its 75 mm is the app's preliminary value and its reference says so.
     *
     * The single table this replaces returned 20 mm for a slab under all three codes, so an SBC slab detailed to
     * the app's own 40 mm passed by twice the margin the code requires, and an ECP slab was screened against
     * 20 mm where the app designs 25 mm.
     */
    fun minCover(element: ElementType, code: DesignCode): QcLimit {
        if (code == DesignCode.ECP) {
            val provisions = CodeProvisions.forCode(code)
            val value = when (element) {
                ElementType.SLAB, ElementType.WALL -> provisions.coverSlab
                ElementType.BEAM -> provisions.coverBeam
                ElementType.COLUMN -> provisions.coverColumn
                ElementType.FOUNDATION -> 75.0
            }
            return QcLimit(value, "mm", ecpCoverReference(element))
        }
        val provisions = CodeProvisions.forCode(code)
        val exposed = code == DesignCode.SBC
        val (member, value) = when (element) {
            ElementType.SLAB -> "slabs, joists and walls" to provisions.coverSlab
            ElementType.WALL -> "slabs, joists and walls" to provisions.coverSlab
            ElementType.BEAM -> "beams, columns, pedestals and tension ties" to provisions.coverBeam
            ElementType.COLUMN -> "beams, columns, pedestals and tension ties" to provisions.coverColumn
            ElementType.FOUNDATION -> "cast against and permanently in contact with ground" to 75.0
        }
        val reference = if (element == ElementType.FOUNDATION) {
            "${code.version} Table 20.6.1.3.1: cast against and permanently in contact with ground; all " +
                "members — ${value.toInt()} mm"
        } else coverReference(code, member, value, exposed)
        return QcLimit(value, "mm", reference)
    }

    fun slumpRange(code: DesignCode): ClosedFloatingPointRange<Double> = when (code) {
        DesignCode.ECP -> 25.0..100.0
        DesignCode.ACI -> 25.0..150.0
        DesignCode.SBC -> 25.0..120.0
    }

    fun airContent(code: DesignCode): ClosedFloatingPointRange<Double> = 3.0..8.0

    fun compactionMin(): QcLimit = QcLimit(95.0, "%", "AASHTO T99 / ASTM D698")

    fun vmaMin(): QcLimit = QcLimit(17.0, "%", "AASHTO / NCHRP")

    fun boltSpacingMin(d: Double): QcLimit = QcLimit(2.66 * d, "mm", "AISC 360 §J3.3")

    /**
     * Straight ribbed bar in tension, as the app's development-length engine computes it for each code:
     * ECP 203-2025 Eq. 4-66 (alpha 1.0, beta 0.75, fbu = 0.30 sqrt(fcu/1.5), minimum 40 db or 300 mm) and
     * ACI 318M-14 / SBC 304-CR-18 25.4.2 (f'c = 0.8 fcu, minimum 300 mm). No epoxy coating, no bundling, no
     * lightweight concrete, and available anchorage is not checked - the reference line carries that scope.
     */
    fun developmentLength(d: Double, fy: Double, fcu: Double, code: DesignCode): QcLimit {
        val result = when (code) {
            DesignCode.ECP -> RcDevelopmentLength.ecpTension(fcuMpa = fcu, fyMpa = fy, dbMm = d)
            // 25.4.2.3's small-bar coefficient: ACI prints "No. 19 and smaller" (19 mm), SBC "Dia 20 and smaller".
            DesignCode.ACI -> RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = 0.8 * fcu, fyMpa = fy, dbMm = d, smallBarLimitMm = 19.0
            )
            DesignCode.SBC -> RcDevelopmentLength.aciSbcTension(
                fcPrimeMpa = 0.8 * fcu, fyMpa = fy, dbMm = d, smallBarLimitMm = 20.0
            )
        }
        // The reference is written here rather than taken from the engine's basis line, because that line names
        // the editions its equations were read from and no edition year may reach a reader.
        val basis = when (code) {
            DesignCode.ECP -> "ECP 203 Eq. 4-66: alpha 1.0, beta 0.75 (ribbed bar), fbu = 0.30 sqrt(fcu/1.5); " +
                "minimum 40 db or 300 mm"
            DesignCode.ACI -> "ACI 318 25.4.2: f'c = 0.8 fcu, psi_t = 1.0, spacing and cover condition not " +
                "confirmed (k from 25.4.2.3); minimum 300 mm"
            DesignCode.SBC -> "SBC 304 25.4.2: f'c = 0.8 fcu, psi_t = 1.0, spacing and cover condition not " +
                "confirmed (k from 25.4.2.3); minimum 300 mm"
        }
        return QcLimit(
            result.length,
            "mm",
            "${code.version}: $basis. Straight ribbed bar in tension; anchorage not checked"
        )
    }

    fun lapSpliceLength(d: Double, fy: Double, fcu: Double, code: DesignCode, spliceClass: String): QcLimit {
        require(spliceClass == "A" || spliceClass == "B") {
            "Unsupported splice class: $spliceClass"
        }
        val ld = developmentLength(d, fy, fcu, code).value
        val factor = if (spliceClass == "A") 1.0 else 1.3
        return QcLimit(
            factor * ld,
            "mm",
            "${code.version} class $spliceClass splice: ${"%.2f".format(factor)} × the development length above; " +
                "lap detailing is not modelled"
        )
    }
}
