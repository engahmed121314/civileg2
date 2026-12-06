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
        assertTrue(inputs.containsKey("f'cu"))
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

    @Test fun steelRowStatesItsBasisWhateverIsLeftBlank() {
        // The layout is minimum steel, never a designed schedule, so the row says so even with hu left blank.
        val st = ShearWallUiState(designCode = "ECP", shearDepth = "3200")
        val res = com.civileg.app.domain.calculations.ecp.ECPShearWall().designWall(ecpInput)
        assertTrue(shearWallPdfResults(st, res)["Steel/Story"].orEmpty()
            .endsWith("kg (indicative bar layout, not designed bars)"))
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
            assertFalse(code, inputs.containsKey("f'cu"))
            assertEquals(code, if (code == "ACI") "ACI 318-14 evaluated from SBC 304-CR-18 text" else "SBC", rows["Code basis"])
        }
    }

    @Test fun familyWithoutRowPrintsNoRow() {
        // ECP ordinary wall: no ordinary-wall shear clause is implemented, so no Wall shear row exists,
        // and nothing stands in for it - no placeholder and no status text.
        val res = com.civileg.app.domain.calculations.ecp.ECPShearWall().designWall(ordinary)
        val rows = shearWallPdfResults(ShearWallUiState(designCode = "ECP"), res)
        assertFalse(rows.containsKey("Wall shear"))
        assertFalse(rows.containsKey("Flexure"))
        assertFalse(rows.containsKey("Not assessed"))
        // An incomplete design states NOT ASSESSED instead of printing no verdict row at all: the page
        // and the report both say what they do not cover rather than leaving the reader to notice a gap.
        // The verdict word moved from PRELIMINARY to NOT ASSESSED with the verdict-word patch; the row still
        // exists, still carries no verdict, and still must not read as a softer pass.
        assertEquals("NOT ASSESSED", rows["Overall verdict"])
        assertFalse(rows.values.any { it.contains("PRELIMINARY") })
    }
}
