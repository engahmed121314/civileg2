package com.civileg.app.domain.calculations.pilegroup

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * PILE-GEO-1: SBC and ACI single-pile capacity in clay and sand now use the same El-Leithy "Deep Foundations"
 * (2016) method as ECP (PILE-ALPHA-1/2, PILE-SAND-1; printed p.40, p.41, p.42, p.44, p.45), because neither
 * SBC 304-CR-18 nor ACI 318-14 gives a geotechnical capacity method.
 * Same hand values as ECPPileSandCapacityHandCheckTest / ECPPileDragloadHandCheckTest:
 *   clay bored default: Qs 494.801 + Qb 63.617 = 558.418 kN, Qa = 186.139 kN (SF 3)
 *   sand bored phi30:   Qs 905.688 + Qb 510.338 = 1416.026 kN, Qa = 472.009 kN
 *   sand driven phi30:  Qs 1293.840 + Qb 1822.634, Qa = 1038.825 kN
 * Before: SBC clay 179.071, ACI clay 169.638 kN; SBC/ACI sand used Berezantzev Nq with a water-table factor.
 */
class PileBookGeotechSharedHandCheckTest {
    private val engines = listOf(ECPPileFoundation(), SBCPileFoundation(), ACIPileFoundation())

    @Test fun clayBoredDefault() {
        for (e in engines) {
            val r = e.calculatePileCapacity(PileInput())
            assertEquals(494.801, r.shaftResistance, 1e-2)
            assertEquals(63.617, r.endBearingResistance, 1e-2)
            assertEquals(186.139, r.allowableCapacity, 1e-2)
        }
    }

    @Test fun sandBoredPhi30() {
        for (e in engines) {
            val r = e.calculatePileCapacity(PileInput(soilType = SoilType.SAND, phi = 30.0))
            assertEquals(905.688, r.shaftResistance, 1e-2)
            assertEquals(510.338, r.endBearingResistance, 1e-2)
            assertEquals(472.009, r.allowableCapacity, 1e-2)
        }
    }

    @Test fun sandDrivenPhi30() {
        for (e in engines) {
            val r = e.calculatePileCapacity(PileInput(pileType = PileType.DRIVEN, soilType = SoilType.SAND, phi = 30.0))
            assertEquals(1038.825, r.allowableCapacity, 1e-2)
        }
    }
}
