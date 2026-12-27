// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import org.junit.Assert.*
import org.junit.Test

/** Export and drawing use the calculated snapshot; an edit after calculation must be detected (inputsChanged). */
class ShearWallStaleInputTest {
    private val base = ShearWallUiState()

    @Test fun noResultMeansNoStaleFlag() {
        assertFalse(base.inputsChanged())
    }

    @Test fun unchangedInputsAreNotStale() {
        val shown = base.copy(calcSnapshot = base)
        assertFalse(shown.inputsChanged())
    }

    @Test fun editedFieldOrCodeIsStale() {
        val shown = base.copy(calcSnapshot = base)
        assertTrue(shown.copy(shearForce = "900").inputsChanged())
        assertTrue(shown.copy(designCode = "SBC").inputsChanged())
        assertTrue(shown.copy(shearDepth = "3200").inputsChanged())
        // The end-zone bars feed the flexure, so editing any of the three clears a shown result.
        assertTrue(shown.copy(endBarCount = "12").inputsChanged())
        assertTrue(shown.copy(endBarDiameter = "16").inputsChanged())
        assertTrue(shown.copy(endZoneLength = "800").inputsChanged())
    }
}

/** PDF row sets follow the selected code: ECP-only rows never print under SBC or ACI. */
class ShearWallPdfRowsTest {
    private val ecpInput = com.civileg.app.domain.ShearWallInput(
        com.civileg.app.domain.WallType.SPECIAL, 4000.0, 300.0, 3000.0, 10, 5000.0, 800.0, 3000.0, 30.0, 400.0, 250.0, 25.0,
        shearDepth = 3200.0)
    private val ordinary = ecpInput.copy(wallType = com.civileg.app.domain.WallType.ORDINARY, shearDepth = null)

    @Test fun ecpWithoutHuHasNoThicknessRow() {
        // The thickness row comes from the bw >= hu/10 check, so it prints only when hu was entered.
        val st = ShearWallUiState(designCode = "ECP", shearDepth = "3200")
        val res = com.civileg.app.domain.calculations.ecp.ECPShearWall().designWall(ecpInput)
        val rows = shearWallPdfResults(st, res)
        assertFalse(rows.containsKey("Thickness check bw >= hu/10"))
        assertEquals("-", rows["hu / bw"])   // no hu: no ratio exists, so the row carries no figure
        val inputs = shearWallPdfInputs(st)
        assertEquals("3200 mm", inputs["Effective depth d (Eq 6-65)"])
        assertEquals("not entered", inputs["Clear storey height hu"])
        assertTrue(inputs.containsKey("fcu"))
        assertTrue(res.safetyChecks.any { it.name.startsWith("Wall shear") })
        assertFalse(rows.containsKey("Wall shear"))   // the row comes from the check list, so no NOT ASSESSED placeholder
    }

    @Test fun ecpWithHuHasThicknessAndSlendernessRows() {
        // hu = 3000 mm on a 300 mm wall gives hu/bw = 10.0, the 6-8-3-2 limit, so the check runs and passes.
        val withHu = ecpInput.copy(clearHeight = 3000.0)
        val st = ShearWallUiState(designCode = "ECP", shearDepth = "3200", clearHeight = "3000")
        val res = com.civileg.app.domain.calculations.ecp.ECPShearWall().designWall(withHu)
        val rows = shearWallPdfResults(st, res)
        assertTrue(rows.containsKey("Thickness check bw >= hu/10"))
        assertEquals("PASS", rows["Thickness check bw >= hu/10"])
        assertTrue(rows.containsKey("hu / bw"))
        assertEquals("3000 mm", shearWallPdfInputs(st)["Clear storey height hu"])
    }

    @Test fun steelRowCarriesTheWeightAndNoQualifier() {
        // The row prints the weight of the bars the engine selected and nothing else: the qualifier this test used
        // to pin is the sentence the change deletes, and an undesigned result is labelled PRELIMINARY by the verdict
        // row rather than by one row of the sheet. Both halves are asserted, so a qualifier that comes back fails
        // here rather than passing quietly.
        val st = ShearWallUiState(designCode = "ECP", shearDepth = "3200")
        val res = com.civileg.app.domain.calculations.ecp.ECPShearWall().designWall(ecpInput)
        val row = shearWallPdfResults(st, res)["Steel/Story"].orEmpty()
        assertTrue("the row must carry a weight in kg, got: " + row, row.endsWith("kg"))
        assertFalse("the row must not carry the deleted qualifier, got: " + row, row.contains("indicative"))
    }

    @Test fun sbcAndAciHaveNoEcpOnlyRows() {
        for (code in listOf("SBC", "ACI")) {
            val st = ShearWallUiState(designCode = code)
            val res = if (code == "SBC") com.civileg.app.domain.calculations.sbc.SBCShearWall().designWall(ordinary)
                else com.civileg.app.domain.calculations.aci.ACIShearWall().designWall(ordinary)
            val rows = shearWallPdfResults(st, res)
            assertFalse(code, rows.containsKey("Thickness check bw >= hu/10"))
            assertFalse(code, rows.containsKey("hu / bw"))
            val inputs = shearWallPdfInputs(st)
            assertFalse(code, inputs.containsKey("Effective depth d (Eq 6-65)"))
            assertFalse(code, inputs.containsKey("Clear storey height hu"))
            assertTrue(code, inputs.containsKey("f'c (cylinder)"))
            assertFalse(code, inputs.containsKey("fcu"))
            assertEquals(code, if (code == "ACI") "ACI 318 evaluated from SBC 304 text" else "SBC", rows["Code basis"])
        }
    }

    @Test fun tieRowPrintsWhatTheScreenPrints() {
        // The PDF row reads the result, so it says the same three things the result card says: the tie and the spacing
        // the design computed, the bound when no diameter was entered, and the refusal when the field was emptied. The
        // row must never print the bound where the engine refused s0: that is the sheet disagreeing with itself.
        val st = ShearWallUiState(designCode = "ECP", shearDepth = "3200")
        val withEndZone = ecpInput.copy(endBarCount = 8, endBarDiameter = 20.0, endZoneLength = 400.0)
        val ecp = com.civileg.app.domain.calculations.ecp.ECPShearWall()
        val entered = shearWallPdfResults(st, ecp.designWall(withEndZone.copy(tieDiameter = 5.0)))
        assertEquals("Φ5 @ 120 mm", entered["End-zone ties (6-8-2-3-2)"])
        val blank = shearWallPdfResults(st, ecp.designWall(withEndZone))
        assertEquals("150 mm (bound: tie diameter not entered)", blank["End-zone ties (6-8-2-3-2)"])
        val cleared = shearWallPdfResults(st, ecp.designWall(withEndZone.copy(tieDiameter = null, tieDiameterCleared = true)))
        assertEquals("not computed: tie diameter field emptied", cleared["End-zone ties (6-8-2-3-2)"])
        // No end zone, no tie row: an ordinary wall has nothing to tie.
        val ordinaryRows = shearWallPdfResults(ShearWallUiState(designCode = "ECP"), ecp.designWall(ordinary))
        assertFalse(ordinaryRows.containsKey("End-zone ties (6-8-2-3-2)"))
    }

    @Test fun familyWithoutRowPrintsNoRow() {
        // ECP ordinary wall: the print gives no shear strength clause for a reinforced ordinary wall
        // (6-5-2 sets minimum steel only; the wall shear equation, 6-8-3-5, is the seismic rule), so no
        // Wall shear row exists, and nothing stands in for it - no placeholder and no status text.
        val res = com.civileg.app.domain.calculations.ecp.ECPShearWall().designWall(ordinary)
        val rows = shearWallPdfResults(ShearWallUiState(designCode = "ECP"), res)
        assertFalse(rows.containsKey("Wall shear"))
        assertFalse(rows.containsKey("Flexure"))
        assertFalse(rows.containsKey("Not assessed"))
        // The row carries the engine's own verdict, never a stand-in for one it did not compute. An ordinary
        // ECP wall now computes every row it prints, so PRELIMINARY is not a state this wall can reach and the
        // row must say what the engine decided.
        assertTrue("no open item is left to hold the verdict", res.unassessed.isEmpty())
        assertEquals(res.verdict.name, rows["Overall verdict"])
        assertNotEquals("PRELIMINARY", rows["Overall verdict"])
        assertFalse(rows.values.any { it.contains("NOT ASSESSED") || it.contains("not assessed") })
    }
}
