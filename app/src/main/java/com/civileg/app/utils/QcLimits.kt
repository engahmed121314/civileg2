package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode

data class QcLimit(
    val value: Double,
    val unit: String,
    val reference: String
)

enum class ElementType { SLAB, BEAM, COLUMN, FOUNDATION, WALL }

enum class ExposureClass { C0, C1, C2 }

object QcLimits {

    private fun coverReference(code: DesignCode) =
        "${code.version} preliminary cover screen; exposure, fire, and construction conditions are not modeled"

    fun minCover(element: ElementType, code: DesignCode): QcLimit = when (code) {
        DesignCode.ECP -> when (element) {
            ElementType.SLAB -> QcLimit(20.0, "mm", coverReference(code))
            ElementType.BEAM -> QcLimit(40.0, "mm", coverReference(code))
            ElementType.COLUMN -> QcLimit(40.0, "mm", coverReference(code))
            ElementType.FOUNDATION -> QcLimit(75.0, "mm", coverReference(code))
            ElementType.WALL -> QcLimit(20.0, "mm", coverReference(code))
        }
        DesignCode.ACI -> when (element) {
            ElementType.SLAB -> QcLimit(20.0, "mm", coverReference(code))
            ElementType.BEAM -> QcLimit(40.0, "mm", coverReference(code))
            ElementType.COLUMN -> QcLimit(40.0, "mm", coverReference(code))
            ElementType.FOUNDATION -> QcLimit(75.0, "mm", coverReference(code))
            ElementType.WALL -> QcLimit(20.0, "mm", coverReference(code))
        }
        DesignCode.SBC -> when (element) {
            ElementType.SLAB -> QcLimit(20.0, "mm", coverReference(code))
            ElementType.BEAM -> QcLimit(40.0, "mm", coverReference(code))
            ElementType.COLUMN -> QcLimit(40.0, "mm", coverReference(code))
            ElementType.FOUNDATION -> QcLimit(75.0, "mm", coverReference(code))
            ElementType.WALL -> QcLimit(20.0, "mm", coverReference(code))
        }
    }

    fun slumpRange(code: DesignCode): ClosedFloatingPointRange<Double> = when (code) {
        DesignCode.ECP -> 25.0..100.0
        DesignCode.ACI -> 25.0..150.0
        DesignCode.SBC -> 25.0..120.0
    }

    fun airContent(code: DesignCode): ClosedFloatingPointRange<Double> = 3.0..8.0

    fun compactionMin(): QcLimit = QcLimit(95.0, "%", "AASHTO T99 / ASTM D698")

    fun vmaMin(): QcLimit = QcLimit(17.0, "%", "AASHTO / NCHRP")

    fun boltSpacingMin(d: Double): QcLimit = QcLimit(2.66 * d, "mm", "AISC 360-22 §J3.3")

    fun developmentLength(d: Double, fy: Double, fcu: Double, code: DesignCode): QcLimit {
        // The code's own tension development length, not one shared estimate: the matrix run showed 584.24 mm
        // for ECP, ACI and SBC alike, because all three branches returned 0.5 fy / sqrt(fcu) * d.
        val ld = when (code) {
            DesignCode.ECP -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                .ecpTension(fcuMpa = fcu, fyMpa = fy, dbMm = d)
            DesignCode.ACI -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                .aciSbcTension(fcPrimeMpa = fcu, fyMpa = fy, dbMm = d, smallBarLimitMm = 19.0)
            DesignCode.SBC -> com.civileg.app.domain.calculations.beam.RcDevelopmentLength
                .aciSbcTension(fcPrimeMpa = fcu, fyMpa = fy, dbMm = d, smallBarLimitMm = 20.0)
        }
        val clause = if (code == DesignCode.ECP) "Eq 4-66" else "25.4.2"
        return QcLimit(ld.length, "mm", "${code.version} $clause")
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
            "${code.version} preliminary class $spliceClass splice estimate; detailing provisions are not modeled"
        )
    }
}