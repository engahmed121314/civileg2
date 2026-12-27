// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 205 LRFD 8.10.6 ("Anchor Bolts and Tie Rods") has two sentences and only the second carries the
 * 15% decrease:
 *
 *   "The design shear and tensile strength through the threaded portion as prescribed in Sections 8.5.2 and 8.5.4
 *    are restricted to bolts of different grades."
 *   "For other threaded parts as anchor bolts or threaded tie rods fabricated from round steel bars, the shear and
 *    tensile strength given by Equations 8.2 and 8.5 shall be decreased by 15%."
 *
 * The engine used to apply the 0.85 to every ECP anchor whatever it was made of, so an anchor that is not a round
 * bar was designed 15% under what the code allows, and no reader could see which basis had been taken. The
 * fabrication is now an input and the factor follows it; these vectors pin both sides of the clause and the note
 * that says which one applied.
 */
class ECPAnchorFabricationFactorTest {

    private val designer = SteelBasePlateDesign()
    private val roundBar = SteelBasePlateDesign.Companion.AnchorFabrication.ROUND_STEEL_BAR
    private val otherGrade = SteelBasePlateDesign.Companion.AnchorFabrication.OTHER_GRADE_BOLT

    private fun concentric(fabrication: SteelBasePlateDesign.Companion.AnchorFabrication?) =
        SteelBasePlateDesign.ConcentricInput(
            Pu = 100.0, Mux = 0.0, Muy = 0.0, Vu = 50.0,
            bf = 300.0, dc = 300.0, Fy = 275.0, fpc = 30.0,
            numAnchorBolts = 4, boltDiameter = 20.0, holeDiameter = 22.0,
            boltGrade = SteelBasePlateDesign.Companion.BoltGrade.GRADE_8_8
        ).let { if (fabrication == null) it else it.copy(anchorFabrication = fabrication) }

    @Test
    fun `a round-bar anchor takes the 8_10_6 decrease`() {
        // M20, Fu = 800: 0.75 × 0.75×800 × 314.159 / 1000 = 141.37 kN, × 0.85 = 120.16 kN
        assertEquals(120.16, designer.calculateBoltTensionCapacity(20.0, 800.0, DesignCode.ECP, roundBar), 0.05)
        // 0.75 × 0.45×800 × 314.159 / 1000 = 84.82 kN, × 0.85 = 72.10 kN
        assertEquals(72.10, designer.calculateBoltShearCapacity(20.0, 800.0, DesignCode.ECP, roundBar), 0.05)
    }

    @Test
    fun `a bolt of a different grade takes 8_5_2 and 8_5_4 with no decrease`() {
        assertEquals(141.37, designer.calculateBoltTensionCapacity(20.0, 800.0, DesignCode.ECP, otherGrade), 0.05)
        assertEquals(84.82, designer.calculateBoltShearCapacity(20.0, 800.0, DesignCode.ECP, otherGrade), 0.05)
    }

    @Test
    fun `an unstated fabrication keeps the number the engine produced before this choice existed`() {
        // The default is the round bar, so no design in the app moves because the field was added.
        assertEquals(120.16, designer.calculateBoltTensionCapacity(20.0, 800.0, DesignCode.ECP), 0.05)
        val r = designer.designConcentricBasePlate(concentric(null), DesignCode.ECP)
        assertEquals(120.16, r.anchorBolts.tensionCapacity, 0.05)
        assertEquals(roundBar, r.anchorBolts.anchorFabrication)
    }

    @Test
    fun `the note names the clause and the factor that decided the number`() {
        val round = designer.designConcentricBasePlate(concentric(roundBar), DesignCode.ECP)
        assertEquals("one basis line", 1, round.anchorBolts.notes.size)
        assertTrue("the round-bar note names 8.10.6: " + round.anchorBolts.notes, round.anchorBolts.notes[0].contains("8.10.6"))
        assertTrue("and the factor: " + round.anchorBolts.notes, round.anchorBolts.notes[0].contains("0.85"))

        val other = designer.designConcentricBasePlate(concentric(otherGrade), DesignCode.ECP)
        assertEquals(141.37, other.anchorBolts.tensionCapacity, 0.05)
        assertEquals(otherGrade, other.anchorBolts.anchorFabrication)
        assertTrue(
            "the other-grade note names 8.5.2 and 8.5.4: " + other.anchorBolts.notes,
            other.anchorBolts.notes[0].contains("8.5.2") && other.anchorBolts.notes[0].contains("8.5.4")
        )
        assertFalse(
            "and does not print the decrease it did not apply: " + other.anchorBolts.notes,
            other.anchorBolts.notes[0].contains("0.85")
        )
    }

    @Test
    fun `AISC does not read the fabrication at all`() {
        val round = designer.designConcentricBasePlate(concentric(roundBar), DesignCode.ACI)
        val other = designer.designConcentricBasePlate(concentric(otherGrade), DesignCode.ACI)
        assertEquals(141.37, round.anchorBolts.tensionCapacity, 0.05)
        assertEquals(round.anchorBolts.tensionCapacity, other.anchorBolts.tensionCapacity, 1e-9)
        assertTrue("no ECP basis line on the AISC sheet", round.anchorBolts.notes.isEmpty())
    }

    @Test
    fun `the eccentric and pocket paths follow the same input`() {
        // The eccentric path designs up to e = L/6 and refuses above it (reduced bearing area with the anchors in
        // tension is not implemented), and it does that on master as well. e = M/P = 40/400 = 100 mm against
        // L/6 = 106.7 mm keeps this inside the path's scope: the first version of this test fed it the concentric
        // case's Pu = 200, Mux = 40 (e = 200 mm), which is refused, and an assertion against a refused result's
        // zero passed for the wrong reason. Each path now asserts it was not refused, so a refusal cannot satisfy
        // the numbers again.
        val eccentric = { fabrication: SteelBasePlateDesign.Companion.AnchorFabrication ->
            designer.designEccentricBasePlate(
                SteelBasePlateDesign.EccentricInput(
                    Pu = 400.0, Mux = 40.0, Muy = 0.0, Vu = 30.0,
                    bf = 300.0, dc = 300.0, Fy = 275.0, fpc = 30.0,
                    numAnchorBolts = 4, boltDiameter = 20.0, holeDiameter = 22.0,
                    boltGrade = SteelBasePlateDesign.Companion.BoltGrade.GRADE_8_8,
                    anchorFabrication = fabrication
                ), DesignCode.ECP
            )
        }
        val pocket = { fabrication: SteelBasePlateDesign.Companion.AnchorFabrication ->
            designer.designPocketBasePlate(
                SteelBasePlateDesign.PocketInput(
                    Pu = 200.0, Mux = 40.0, Muy = 0.0, Vu = 30.0,
                    bf = 300.0, dc = 300.0, Fy = 275.0, fpc = 30.0,
                    numAnchorBolts = 4, boltDiameter = 20.0, holeDiameter = 22.0,
                    boltGrade = SteelBasePlateDesign.Companion.BoltGrade.GRADE_8_8,
                    anchorFabrication = fabrication
                ), DesignCode.ECP
            )
        }
        val eccentricRound = eccentric(roundBar)
        val eccentricOther = eccentric(otherGrade)
        assertFalse("the eccentric case is inside e <= L/6, so it must be designed: " + eccentricRound.warnings,
            eccentricRound.refused || eccentricOther.refused)
        assertEquals(120.16, eccentricRound.anchorBolts.tensionCapacity, 0.05)
        assertEquals(141.37, eccentricOther.anchorBolts.tensionCapacity, 0.05)
        assertEquals(roundBar, eccentricRound.anchorBolts.anchorFabrication)
        assertEquals(otherGrade, eccentricOther.anchorBolts.anchorFabrication)

        val pocketRound = pocket(roundBar)
        val pocketOther = pocket(otherGrade)
        assertFalse("the pocket case must be designed: " + pocketRound.warnings,
            pocketRound.refused || pocketOther.refused)
        assertEquals(120.16, pocketRound.anchorBolts.tensionCapacity, 0.05)
        assertEquals(141.37, pocketOther.anchorBolts.tensionCapacity, 0.05)
    }
}
