package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ECP 203 4-1-2-4 — axial strength of a spiral column.
 *
 * The clause carries no strength-reduction multiplier. Pu is the lesser of Eq 4-12-b
 * (which adds the spiral contribution 1.38 fyp v_sp) and Eq 4-12-c. The engine used to
 * return 0.85 x the tied expression, a multiplier the clause does not contain.
 *
 * Every expected value here is recomputed from the clause coefficients and the areas the
 * engine itself reports, so a change to the reinforcement sizing moves the expectation with it.
 */
class ECPSpiralColumnTest {

    private lateinit var engine: ECPAdvancedColumn
    private val endConditions = ColumnEndConditions(
        topCondition = EndCondition.FIXED,
        bottomCondition = EndCondition.FIXED
    )

    private val cover = 40.0
    private val gammaC = 1.5
    private val gammaS = 1.15
    private val fyCap = 420.0

    @Before
    fun setUp() {
        engine = ECPAdvancedColumn()
    }

    private fun spiral(
        diameter: Double,
        fcu: Double,
        fy: Double,
        axialLoad: Double,
        moment: Double,
        length: Double,
        barDiameter: Double = 8.0,
        pitch: Double = 80.0
    ): AdvancedColumnResult = engine.designSpiralColumn(
        fcu = fcu,
        fy = fy,
        diameter = diameter,
        axialLoad = axialLoad,
        moment = moment,
        unsupportedLength = length,
        endConditions = endConditions,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        // The cases below are the capacities of Eqs 4-12-b and 4-12-c and the 30 to 80 mm pitch, none of which depends on
        // the building state; braced is named so the call says which of Table 6-7's two columns the slenderness line uses.
        braced = true,
        spiralBarDiameterMm = barDiameter,
        spiralPitchMm = pitch
    )

    /** Eq 4-12-b: 0.35 fcu (Ak - Asc) + 0.67 fy Asc + 1.38 fyp v_sp, in kN. */
    private fun eq4_12_b(fcu: Double, fy: Double, ac: Double, asc: Double, vSp: Double): Double =
        (0.35 * fcu * (ac - asc) + 0.67 * minOf(fy, fyCap) * asc +
            1.38 * minOf(fy, fyCap) * vSp) / 1000.0

    /** Eq 4-12-c: 0.40 fcu (Ac - Asc) + 0.76 fy Asc, in kN. */
    private fun eq4_12_c(fcu: Double, fy: Double, ac: Double, asc: Double): Double =
        (0.40 * fcu * (ac - asc) + 0.76 * minOf(fy, fyCap) * asc) / 1000.0

    /** v_sp = pi Asp Dk / p, with Dk the core diameter and p the pitch provided. */
    private fun vSp(barDiameter: Double, coreDiameter: Double, pitch: Double): Double =
        Math.PI * (Math.PI * barDiameter * barDiameter / 4.0) * coreDiameter / pitch

    @Test
    fun `Eq 4-12-b governs the spiral column at a large diameter`() {
        val diameter = 1200.0
        val fcu = 30.0
        val fy = 420.0
        val result = spiral(diameter = diameter, fcu = fcu, fy = fy, axialLoad = 8000.0,
            moment = 200.0, length = 4.0)

        val core = diameter - 2.0 * cover
        val ac = Math.PI * core * core / 4.0
        val asc = result.reinforcementResult.astProvided
        val expectedB = eq4_12_b(fcu, fy, ac, asc, vSp(8.0, core, 80.0))
        val expectedC = eq4_12_c(fcu, fy, ac, asc)

        assertTrue("Eq 4-12-b must be the lesser equation for this section, b=$expectedB c=$expectedC",
            expectedB < expectedC)
        assertEquals("capacity is Eq 4-12-b", expectedB, result.axialCapacity, 0.5)
        assertEquals("golden vector", 14860.0, result.axialCapacity, 1.0)
        assertTrue("the note names the governing equation: ${result.codeNotes}",
            result.codeNotes.any { it.contains("Eq 4-12-b governs") })
    }

    @Test
    fun `Eq 4-12-c governs the spiral column at a small diameter`() {
        val diameter = 500.0
        val fcu = 30.0
        val fy = 420.0
        val result = spiral(diameter = diameter, fcu = fcu, fy = fy, axialLoad = 1500.0,
            moment = 50.0, length = 3.0)

        val core = diameter - 2.0 * cover
        val ac = Math.PI * core * core / 4.0
        val asc = result.reinforcementResult.astProvided
        val expectedB = eq4_12_b(fcu, fy, ac, asc, vSp(8.0, core, 80.0))
        val expectedC = eq4_12_c(fcu, fy, ac, asc)

        assertTrue("Eq 4-12-c must be the lesser equation for this section, b=$expectedB c=$expectedC",
            expectedC < expectedB)
        assertEquals("capacity is Eq 4-12-c", expectedC, result.axialCapacity, 0.5)
        assertEquals("golden vector", 2280.2, result.axialCapacity, 1.0)
        assertTrue("the note names the governing equation: ${result.codeNotes}",
            result.codeNotes.any { it.contains("Eq 4-12-c governs") })

        // The page must say plainly that no biaxial check was run, and must not report one.
        assertNull(result.biaxialCheck)
        assertTrue("the notes state that no biaxial check was performed: ${result.codeNotes}",
            result.codeNotes.any { it.contains("No biaxial check was performed for this circular section") })
    }

    @Test
    fun `the old 0_85 multiplier printed 2837_7 kN where the clause gives 2280_2 kN, 557_5 kN lower`() {
        val diameter = 500.0
        val fcu = 30.0
        val fy = 420.0
        val result = spiral(diameter = diameter, fcu = fcu, fy = fy, axialLoad = 1500.0,
            moment = 50.0, length = 3.0)

        val gross = Math.PI * diameter * diameter / 4.0
        val asc = result.reinforcementResult.astProvided
        val oldTiedTimesAlpha = 0.85 * ((0.67 * fcu / gammaC) * (gross - asc) +
            (fy / gammaS) * asc) / 1000.0

        assertEquals("the retired 0.85 expression printed this", 2837.7, oldTiedTimesAlpha, 1.0)
        assertEquals("the clause prints this", 2280.2, result.axialCapacity, 1.0)
        assertEquals("the two differ by 557.5 kN", 557.5, oldTiedTimesAlpha - result.axialCapacity, 1.0)
        assertTrue("the clause value is the lower one", result.axialCapacity < oldTiedTimesAlpha)
    }
}
