package com.civileg.app.viewmodel

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.aci.ACIPileFoundation
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The pile PDF must name the code the numbers were computed with, and name it with the same string the
 * sheet header prints (foundationCodeTitle). Before this, the PDF's input rows carried no code row at all:
 * an ACI or SBC pile report was indistinguishable from an ECP one.
 *
 * The expected strings are the labels the sheet header prints, not a second vocabulary: ECP 203-2025,
 * SBC 304-CR-2018, and the family label for ACI (no edition is claimed for ACI 318 in this app).
 */
class PilePdfDesignCodeRowTest {

    private fun codeRow(engine: String): String? {
        val result = when (engine) {
            "ECP" -> ECPPileFoundation().designPile(PileInput())
            "ACI" -> ACIPileFoundation().designPile(PileInput())
            else -> SBCPileFoundation().designPile(PileInput())
        }
        return pilePdfInputs(result, 1.5, 0.5, 0.1)["Design Code"]
    }

    @Test
    fun everyCodePrintsItsOwnEditionInThePdfInputRows() {
        assertEquals("ECP 203-2025", codeRow("ECP"))
        assertEquals("SBC 304-CR-2018", codeRow("SBC"))
        // ACI 318 is evaluated from the SBC 304-CR-18 text in this app, so no edition is claimed for it.
        assertEquals("ACI 318 (edition not verified)", codeRow("ACI"))
    }

    @Test
    fun theResultCarriesTheCodeItWasComputedWith() {
        assertEquals(com.civileg.app.domain.entities.DesignCode.ECP, ECPPileFoundation().designPile(PileInput()).code)
        assertEquals(com.civileg.app.domain.entities.DesignCode.ACI, ACIPileFoundation().designPile(PileInput()).code)
        assertEquals(com.civileg.app.domain.entities.DesignCode.SBC, SBCPileFoundation().designPile(PileInput()).code)
    }
}
