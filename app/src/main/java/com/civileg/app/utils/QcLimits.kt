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

}
