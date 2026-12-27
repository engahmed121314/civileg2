// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

/**
 * 8.8.1.5 on the SBC 304-CR-18 print: "Vc shall be permitted to be taken as 1.1 times the values calculated in 22.5."
 * The 22.5 value is the least of the three expressions of Table 22.5.5.1, so a rib needs Vu as well as Mu: row (a)
 * uses them at the same section. Driven through the page's own entry point, [SBCAdvancedSlab.designSlab].
 *
 * Hand numbers for the panel below: 350 mm total, 150 x 300 mm ribs at 600 mm centres, adopted d = 316 mm and
 * As = 2 phi16 = 402.1 mm2 per rib, f'c = 30 MPa, Mu = 70 kNm/m.
 */
class SBCWaffleRibShearTest {
    private val engine = SBCAdvancedSlab()
    private val supports = SlabSupportConditions(
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
        EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
    )

    private fun slab(
        vuPerM: Double?,
        muPerM: Double? = 70.0,
        d: Double? = 316.0,
        asPerRib: Double? = 2 * PI * 16 * 16 / 4
    ) = SlabType.Waffle(
        350.0, 150.0, 300.0, 600.0, 6.0, 7.5, supports,
        analysisMomentKnMPerM = muPerM,
        adoptedEffectiveDepthMm = d,
        adoptedSteelAreaMm2PerRib = asPerRib,
        analysisShearKnPerM = vuPerM
    )

    // The engine has no default cover row: Table 20.6.1.3.1 gives cover by exposure condition and bar size, so the
    // page hands it the printed row. Not exposed, slabs and joists, dia 36 and smaller is this panel's row.
    private fun design(s: SlabType.Waffle) = engine.designSlab(
        s, 30.0, 400.0, 5.0, 3.0,
        coverRow = SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER
    )

    @Test
    fun `a rib inside the table passes, with the 1_1 of 8_8_1_5 taken and stated`() {
        val r = design(slab(vuPerM = 50.0))
        val shear = r.shearCheck
        assertTrue("the check has to run once Vu is supplied: ${shear.notAssessedReason}", shear.assessed)
        // Per rib: Vu = 30 kN and Mu = 42 kNm. Table 22.5.5.1 gives (a) 43.08 kN against (b) 48.38 and (c) 75.29, so
        // (a) governs; 8.8.1.5 makes Vc = 1.1 x 43.08 = 47.39 kN, and phi = 0.75 (Table 21.2.1 row (b)) gives 35.54 kN.
        assertEquals(30.0, shear.appliedShear, 1e-9)
        assertEquals(35.5, shear.shearCapacity, 0.1)
        assertEquals(0.84, shear.utilizationRatio, 0.01)
        assertTrue("30 kN is inside 35.5 kN, so the rib passes: ${shear.warnings}", shear.isSafe)
        val note = r.codeNotes.firstOrNull { it.contains("8.8.1.5") && it.contains("1.1 x") }
        assertNotNull("the page has to say the 10 per cent was taken and on what basis: ${r.codeNotes}", note)
        assertTrue("the note has to name the table it multiplied: $note", note!!.contains("Table 22.5.5.1"))
        assertTrue("the note has to say the 1.1 is a permission: $note", note.contains("permits it"))
    }

    @Test
    fun `a rib past the capacity fails and says shear reinforcement is not designed here`() {
        val r = design(slab(vuPerM = 80.0))
        val shear = r.shearCheck
        assertEquals(48.0, shear.appliedShear, 1e-9)
        assertEquals(36.3, shear.shearCapacity, 0.1)
        assertEquals(1.32, shear.utilizationRatio, 0.01)
        assertFalse(shear.isSafe)
        assertTrue(
            "a rib over phi Vc needs shear reinforcement, which this page does not design: ${shear.warnings}",
            shear.warnings.any { it.contains("shear reinforcement") && it.contains("not designed") }
        )
    }

    @Test
    fun `a section past the 22_5_1_2 limit is refused as a section, not sent to shear reinforcement`() {
        val r = design(slab(vuPerM = 300.0))
        assertFalse(r.shearCheck.isSafe)
        assertTrue(
            "the section limit has its own refusal, which an enlargement answers: ${r.shearCheck.warnings}",
            r.shearCheck.warnings.any { it.contains("22.5.1.2") && it.contains("enlarged") }
        )
    }

    @Test
    fun `without Vu the check stays not assessed and names the input that is missing`() {
        val r = design(slab(vuPerM = null))
        assertFalse("no Vu means no check, and it may not read as a pass: ${r.shearCheck}", r.shearCheck.assessed)
        assertTrue(
            "the reason has to name the missing input and the row that needs it: ${r.shearCheck.notAssessedReason}",
            r.shearCheck.notAssessedReason.orEmpty().contains("Vu") &&
                r.shearCheck.notAssessedReason.orEmpty().contains("22.5.5.1")
        )
    }

    @Test
    fun `with the whole group blank the refusal says nothing was supplied`() {
        val r = design(slab(vuPerM = null, muPerM = null, d = null, asPerRib = null))
        assertFalse(r.shearCheck.assessed)
        assertTrue(
            "a blank page has to say the group is missing, not name one field: ${r.shearCheck.notAssessedReason}",
            r.shearCheck.notAssessedReason.orEmpty().contains("none is supplied")
        )
    }
}
