package com.civileg.app.domain.calculations.deepbeam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * The distributed web steel is chosen as a LEG SET, and the provided area the result carries is the one those legs
 * give, never the requirement.
 *
 * 9.9.3.1 states the requirement as Av >= 0.0025 bw s, a section total for the direction at the spacing used. On this
 * page the spacing is entered, so what one layer has to carry is the requirement over that spacing, and the legs are
 * added until the set carries it. When the widest set the engine models cannot, the design is refused and the refusal
 * prints the required area: a requirement in the provided column would be a design that does not exist.
 *
 * ECP 203 4-2-2-7-1 item k branches the ratio on the steel type, and this page has no steel-type input, so the ratio
 * comes from the grade: 240 MPa is the mild-steel branch and 0.0030, anything above it is 0.0025. The tests below use
 * 240 MPa where the 0.0030 branch is wanted, so the expected numbers are the ones the branch actually gives.
 */
class DeepBeamWebSteelLegsTest {

    private lateinit var design: DeepBeamDesign

    @Before
    fun setup() {
        design = DeepBeamDesign()
    }

    private fun input(
        width: Double = 1000.0,
        fy: Double = 240.0,
        spacing: Double = 50.0,
        legs: Int = 2,
        dia: Double = 12.0,
        typedArea: Double = 0.0
    ) = DeepBeamInput(
        code = DeepBeamCode.ECP,
        span = 2.0,
        width = width,
        depth = 1000.0,
        fcu = 30.0,
        fy = fy,
        deadLoad = 10.0,
        liveLoad = 10.0,
        providedTieArea = 0.0,
        providedStirrupArea = typedArea,
        stirrupLegs = legs,
        stirrupBarDiaMm = dia,
        stirrupSpacing = spacing
    )

    private fun avRow(result: DeepBeamResult) =
        result.checks.first { it.name == "Distributed transverse steel Av" }

    @Test
    fun legsAreAddedUntilTheRequirementIsMet() {
        // width 1000 at the 0.0030 branch: 0.0030 x 1000 x 1000 = 3000 mm2/m required. At s = 50 mm one layer must
        // carry 3000 x 50 / 1000 = 150 mm2. One dia 12 bar is 113.1, which is short; two are 226.2, which carries it.
        val result = design.design(input(legs = 1, dia = 12.0))
        val row = avRow(result)
        assertEquals(3000.0, row.calculated, 1e-6)
        assertEquals(4523.89, row.limit, 1e-2)
        assertTrue("the check does not pass on the legs it chose: " + row.limit, row.passed)
        assertEquals("required", row.labelA)
        assertEquals("provided", row.labelB)
        val note = result.notes.joinToString("\n")
        assertTrue("the note does not name the legs chosen: " + note, note.contains("2 bars of dia 12 mm"))
        assertTrue("the note does not print the provided area: " + note, note.contains("4524 mm²/m provided against 3000 mm²/m required"))
    }

    @Test
    fun theBarStepsUpWhenTheWidestCountOfTheSmallestBarCannotReach() {
        // At s = 200 mm one layer must carry 600 mm2. Eight dia 8 bars are 402.1 and still short, so the bar steps up
        // and eight dia 10 bars are 628.3, which carries it.
        val result = design.design(input(spacing = 200.0, legs = 2, dia = 8.0))
        val row = avRow(result)
        // The row prints per metre on both sides, so both sides are asserted per metre: 3000 required, 3141.6 provided.
        assertEquals(3000.0, row.calculated, 1e-6)
        assertEquals(3141.59, row.limit, 1e-2)
        assertTrue(row.passed)
        // The step inside the engine is per layer, and it gets its own assertion in its own unit: one layer must carry
        // 600 mm² and the legs chosen carry 628.3. Neither assertion mixes the two units.
        assertEquals(600.0, result.webSteelRequiredPerLayerMm2, 1e-6)
        assertEquals(628.319, result.webSteelProvidedPerLayerMm2, 1e-3)
        val note = result.notes.joinToString("\n")
        assertTrue("the note does not name the bar it stepped up to: " + note, note.contains("8 bars of dia 10 mm"))
    }

    @Test
    fun theWidestSetRefusesByNameAndPrintsTheRequirement() {
        // width 3000 at the 0.0030 branch and s = 300 mm: one layer must carry 2700 mm2. The widest set this engine
        // models, eight dia 16 bars, is 1608.5, so no leg count reaches it and the design must be refused.
        val e = assertThrows(IllegalArgumentException::class.java) {
            design.design(input(width = 3000.0, spacing = 300.0, legs = 2, dia = 8.0))
        }
        val m = e.message.orEmpty()
        assertTrue("the refusal does not print the required area: " + m, m.contains("2700.0"))
        assertTrue("the refusal does not print the widest set it models: " + m, m.contains("8 bars of dia 16"))
        assertTrue("the refusal does not print what the widest set carries: " + m, m.contains("1608.5"))
        assertTrue("the refusal does not name the clause: " + m, m.contains("4-2-2-7-1"))
    }

    @Test
    fun aTypedAreaStillWorksWhenNoLegsAreGiven() {
        // The page does not collect a leg set yet, so the typed area stays the input and the area printed is its own.
        val result = design.design(input(legs = 0, dia = 0.0, typedArea = 157.0, spacing = 150.0))
        val row = avRow(result)
        assertEquals(157.0 * 1000.0 / 150.0, row.limit, 1e-6)
        val note = result.notes.joinToString("\n")
        assertTrue("a legs note was printed for a typed area: " + note, !note.contains("bars of dia"))
    }
}
