package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Crack width and deflection are service checks: they read the loads the section carries in service, not the
 * factored load the design is sized on.
 *
 * The engine used to hand both checks the factored load, so on the default ECP dead-plus-live pair (factor 1.5) a
 * crack width came out about half again too wide and the deflection likewise, on a section that is fine in service.
 * Both tests below are written to fail on that basis and pass on the service one.
 *
 * The crack-width arithmetic here was rewritten when the width moved from the app's 3.3 * eps * acr form to the
 * print's Eq 4-83 to 4-85 (see EcpCrackWidth). The old hand numbers could not survive that change and would have
 * pinned the formula the patch replaces, so the expected width is recomputed from the equations above rather than
 * from what the engine returns. The exposure class is now an input and is passed explicitly here.
 */
class EcpAdvancedBeamServiceabilityBasisTest {

    private fun design(dead: Double, live: Double, combination: LoadCombination) =
        ECPAdvancedBeam().designBeam(
            BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR, 30.0, 420.0, dead, live,
            300.0, 600.0, inventory = null, loadCombination = combination,
            exposureClass = EcpExposureClass.FIRST
        )

    @Test
    fun `the crack width is read on the service moment, not the factored one`() {
        val r = design(dead = 20.0, live = 10.0, combination = LoadCombination.DEAD_LIVE)
        val crack = r.crackWidthCheck!!
        val flex = r.flexureResult
        // Hand arithmetic from the entered loads: a simply supported 6 m span carries wL²/8.
        val serviceMoment = (20.0 + 10.0) * 6.0 * 6.0 / 8.0   // 135.0 kN.m
        val factoredMoment = serviceMoment * 1.5              // what the engine used to pass
        val b = 300.0
        val h = 600.0
        val d = 600.0 - 50.0
        val ast = flex.astProvided
        val phi = flex.barDiameter
        fun width(moment: Double): Double {
            // ECP 203 4-6-2, Eq 4-83 to 4-85, with Acef from Fig 4-24(a) and fctr = 0.6 sqrt(fcu).
            val n = 200000.0 / (4400.0 * sqrt(30.0))
            val x = (-n * ast + sqrt((n * ast) * (n * ast) + 2.0 * b * n * ast * d)) / b
            val icr = b * x * x * x / 3.0 + n * ast * (d - x) * (d - x)
            val mcr = 0.6 * sqrt(30.0) * (b * h * h * h / 12.0) / (h / 2.0) / 1e6
            val fs = n * moment * 1e6 * (d - x) / icr
            val fsr = n * mcr * 1e6 * (d - x) / icr
            val eps = (fs / 200000.0) * (1.0 - 0.80 * 1.00 * (fsr / fs) * (fsr / fs))
            val acef = b * 2.5 * (h - d)
            val srm = 50.0 + 0.25 * 0.80 * 0.50 * phi / (ast / acef)
            return 1.70 * srm * eps
        }
        val onService = width(serviceMoment)
        val onFactored = width(factoredMoment)
        assertTrue("this case has to be able to tell the two bases apart", abs(onService - onFactored) > 1e-3)
        assertEquals("crack width must follow the service moment", onService, crack.calculatedWidth!!, 1e-6)
    }

    @Test
    fun `the sheet states which fctr branch the width was read at`() {
        val r = design(dead = 20.0, live = 10.0, combination = LoadCombination.DEAD_LIVE)
        val basis = r.codeNotes.firstOrNull { it.contains("fctr") }
        assertTrue("the serviceability basis has to name the branch: ${r.codeNotes}", basis != null)
        assertTrue("grade 420 is Eq 4-71-b: $basis", basis!!.contains("Eq 4-71-b"))
        assertTrue("the grade it was read at is on the sheet: $basis", basis.contains("fy = 420 N/mm2"))
        assertTrue(
            "the result carries the same sentence the sheet does: ${r.crackWidthCheck!!.basis}",
            basis.endsWith(r.crackWidthCheck!!.basis)
        )
    }

    @Test
    fun `a grade above 500 puts Eq 4-71-c on the result`() {
        // fcu 35 with fy 600 is the permitted pair: Table 2-13 puts fcu 30 with fy 600 in the not-permitted block,
        // so this case designs a legal section and the refusal below is the other side of the same rule.
        val r = ECPAdvancedBeam().designBeam(
            BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR, 35.0, 600.0, 20.0, 10.0,
            300.0, 600.0, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
            exposureClass = EcpExposureClass.FIRST
        )
        val basis = r.crackWidthCheck!!.basis
        assertTrue("a 600 grade is read at Eq 4-71-c: $basis", basis.contains("Eq 4-71-c"))
        assertTrue("the grade is named: $basis", basis.contains("fy = 600 N/mm2"))
    }

    @Test
    fun `a grade above 500 on fcu 30 is refused rather than designed`() {
        // The refusal is pinned, not incidental: ECP 203 Table 2-13 puts this pair in the not-permitted block, and a
        // design that quietly ran it would be a number under a citation that forbids it.
        val refused = assertThrows(IllegalArgumentException::class.java) {
            ECPAdvancedBeam().designBeam(
                BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR, 30.0, 600.0, 20.0, 10.0,
                300.0, 600.0, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
                exposureClass = EcpExposureClass.FIRST
            )
        }
        val message = refused.message.orEmpty()
        assertTrue("the refusal must name the table that forbids the pair: $message",
            message.contains("Table 2-13"))
        assertTrue("the refusal must say the pair is not permitted: $message",
            message.contains("not-permitted block"))
        assertTrue("the refusal must say what the grade needs: $message",
            message.contains("fcu >= 35.0 N/mm2"))
    }

    @Test
    fun `neither serviceability check moves when only the load combination changes`() {
        // Dead load only, so the service load is the same under both combinations. The design sits at minimum steel
        // either way, so the provided area is the same too, and only the factored load differs (1.4 against 1.5).
        val deadOnly = design(dead = 5.0, live = 0.0, combination = LoadCombination.DEAD_ONLY)
        val deadLive = design(dead = 5.0, live = 0.0, combination = LoadCombination.DEAD_LIVE)
        assertEquals("the two combinations must design the same steel here",
            deadOnly.flexureResult.astProvided, deadLive.flexureResult.astProvided, 1e-9)
        // 5 kN/m over 6 m is 22.5 kN.m in service, below this section's Mcr of about 59 kN.m at fcu 30, so the
        // section stays uncracked and the width is a real zero on both combinations.
        assertEquals("this section stays uncracked at its service moment",
            0.0, deadOnly.crackWidthCheck!!.calculatedWidth!!, 0.0)
        assertEquals("crack width is a service check and cannot follow the combination factor",
            deadOnly.crackWidthCheck!!.calculatedWidth!!, deadLive.crackWidthCheck!!.calculatedWidth!!, 1e-9)
        assertEquals("deflection is a service check and cannot follow the combination factor",
            deadOnly.deflectionCheck.calculatedDeflection, deadLive.deflectionCheck.calculatedDeflection, 1e-9)
    }
}
