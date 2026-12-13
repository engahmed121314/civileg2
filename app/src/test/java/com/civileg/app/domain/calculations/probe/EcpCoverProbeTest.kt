package com.civileg.app.domain.calculations.probe

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.exposure.CoverOutcome
import com.civileg.app.domain.calculations.exposure.EcpColumnCover
import com.civileg.app.domain.calculations.exposure.EcpCoverGroup
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Test

/**
 * PROBE - NOT A TEST OF BEHAVIOUR, AND NOT A CANDIDATE FOR MERGE.
 *
 * This file exists to make the engine print its own numbers at the ECP cover the page now reads from Table 4-13 and
 * the durability tables, so the ECP isolated-footing tests can be re-pinned from the engine's output instead of from
 * arithmetic done outside the build. It fails on purpose: the failure message carries every case's numbers.
 *
 * It is deleted as soon as the log has been read. A red run here is the expected result.
 */
class EcpCoverProbeTest {

    private val footing = ECPFooting()

    private data class Case(
        val name: String,
        val fcu: Double, val fy: Double,
        val colW: Double, val colD: Double,
        val pKn: Double, val sbc: Double, val depthMm: Double, val serviceKn: Double
    )

    /** The cases the ECP isolated-footing tests pin numbers on, with the arguments those tests pass. */
    private val cases = listOf(
        Case("FoundationFixes/oneWayShearAtHalfDepth", 25.0, 360.0, 300.0, 300.0, 1500.0, 209.375, 375.0, 1000.0),
        Case("FoundationFixes/thicknessRaisedToColumnSide", 25.0, 360.0, 400.0, 400.0, 1500.0, 209.375, 375.0, 1000.0),
        Case("MinSteel/thicknessRaisedToColumn", 25.0, 360.0, 700.0, 700.0, 1500.0, 200.0, 500.0, 1000.0),
        Case("ECPFootingTest/default", 25.0, 360.0, 300.0, 300.0, 800.0, 200.0, 400.0, 533.3333333333),
        Case("LoadPair/factored1440service1000", 25.0, 360.0, 300.0, 300.0, 1440.0, 200.0, 500.0, 1000.0),
        Case("LoadPair/factored1460service1000", 25.0, 360.0, 300.0, 300.0, 1460.0, 200.0, 500.0, 1000.0),
        Case("LoadPair/factored1280service1000", 25.0, 360.0, 300.0, 300.0, 1280.0, 200.0, 500.0, 1000.0)
    )

    /** Three realistic exposures, so the log shows what the cover does to the same case. */
    private val choices = listOf(
        Triple("class1/dry", EcpExposureClass.FIRST, EcpDurabilityRow.CARBONATION_DRY),
        Triple("class2/dry", EcpExposureClass.SECOND, EcpDurabilityRow.CARBONATION_DRY),
        Triple("class2/humid", EcpExposureClass.SECOND, EcpDurabilityRow.CARBONATION_HUMID)
    )

    @Test
    fun probe() {
        val log = StringBuilder("ECP COVER PROBE\n")
        val factor = LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.ECP)
        for (c in cases) {
            for ((label, cls, row) in choices) {
                val cover = when (val read = EcpColumnCover.cover(cls, c.fcu, 16.0, row, EcpCoverGroup.GENERAL)) {
                    is CoverOutcome.Cover -> read.mm
                    is CoverOutcome.Refused -> {
                        log.append("PROBE ${c.name} $label REFUSED ${read.reasonEn}\n"); continue
                    }
                }
                val r = footing.designIsolatedFooting(
                    c.fcu, c.fy, c.colW, c.colD, c.pKn, 0.0, 0.0, c.sbc, c.depthMm,
                    LoadCombination.DEAD_LIVE, BoundaryConstraints(), c.serviceKn, coverMm = cover
                )
                log.append(
                    "PROBE ${c.name} $label cover=$cover t=${r.requiredThickness} " +
                        "B=${r.requiredWidth} L=${r.requiredLength} q=${r.soilPressure} qmax=${r.maxSoilPressure} " +
                        "safe=${r.isSafe} rebar=${r.reinforcement} punching=${r.punchingShearCheck} " +
                        "oneWay=${r.oneWayShearCheck} warns=${r.warnings}\n"
                )
            }
        }
        log.append("service-to-factored factor used by these tests: $factor\n")
        throw AssertionError(log.toString())
    }
}
