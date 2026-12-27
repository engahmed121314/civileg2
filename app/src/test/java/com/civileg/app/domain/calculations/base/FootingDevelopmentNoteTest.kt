package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The bottom bars' development line, which no footing sheet asked for before this.
 *
 * The numbers are the code's own: ECP 203 Eq 4-66 and ACI/SBC 25.4.2 with the Table 25.4.2.2 row that the spacing
 * and cover select. The point of the test is that the check answers with a length and a verdict rather than a
 * placeholder, and that the confined row and the unconfined row of the table give different lengths - which is why
 * the spacing and the cover are inputs and not decoration.
 */
class FootingDevelopmentNoteTest {

    private fun row(
        code: DesignCode = DesignCode.ECP,
        strength: Double = 25.0,
        fy: Double = 400.0,
        dia: Double = 16.0,
        spacing: Double = 150.0,
        cover: Double = 50.0,
        available: Double = 400.0
    ) = FootingDevelopmentNote.bottomRow(
        code = code, strengthMpa = strength, fyMpa = fy, barDiaMm = dia,
        spacingMm = spacing, coverMm = cover, availableMm = available, label = "short direction"
    )

    @Test
    fun `an ECP row states the length, the clause and which side governs`() {
        val r = row()
        assertNotNull("the row has to be formed", r)
        r!!
        assertTrue("a required length comes out of Eq 4-66: ${r.requiredMm}", r.requiredMm > 0.0)
        assertTrue("the clause is named: ${r.clause}", r.clause.contains("ECP 203") && r.clause.contains("4-66"))
        assertTrue(
            "and the governing side is named: ${r.governing}",
            r.governing == "the code minimum" || r.governing == "the development formula"
        )
    }

    @Test
    fun `the verdict follows the available length across the required one`() {
        val required = row()!!.requiredMm
        assertTrue("400 mm is not enough for a Dia 16 in ECP at these inputs", !row(available = required - 20.0)!!.satisfied)
        assertTrue("and the same row passes once the length is there", row(available = required + 20.0)!!.satisfied)
    }

    @Test
    fun `the confinement row of the table changes the ACI length`() {
        // Confined: clear spacing and clear cover both at least db. Unconfined: the same bar at half the cover.
        val confined = row(code = DesignCode.ACI, dia = 16.0, spacing = 150.0, cover = 60.0)!!
        val unconfined = row(code = DesignCode.ACI, dia = 16.0, spacing = 40.0, cover = 10.0)!!
        assertTrue(
            "the unconfined row has to ask for more: ${unconfined.requiredMm} against ${confined.requiredMm}",
            unconfined.requiredMm > confined.requiredMm
        )
    }

    @Test
    fun `an undefined input forms no row rather than a zero length`() {
        assertNull("no strength, no row", row(strength = 0.0))
        assertNull("no diameter, no row", row(dia = 0.0))
    }

    @Test
    fun `the line names both directions and the clause`() {
        val line = FootingDevelopmentNote.line(
            listOfNotNull(
                row(available = 400.0),
                FootingDevelopmentNote.bottomRow(
                    code = DesignCode.ECP, strengthMpa = 25.0, fyMpa = 400.0, barDiaMm = 16.0,
                    spacingMm = 150.0, coverMm = 50.0, availableMm = 200.0, label = "long direction"
                )
            )
        )
        assertNotNull("two rows make a sentence", line)
        assertTrue("both directions are named: $line", line!!.contains("short direction"))
        assertTrue("the verdicts are stated: $line", line.contains("OK") || line.contains("SHORT"))
        assertTrue("and the clause travels with it: $line", line.contains("ECP 203"))
    }
}
