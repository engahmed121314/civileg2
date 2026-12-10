package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Crack width and deflection are service checks: they read the loads the section carries in service, not the
 * factored load the design is sized on.
 *
 * The engine used to hand both checks the factored load, so on the default ECP dead-plus-live pair (factor 1.5) a
 * crack width came out about half again too wide and the deflection likewise, on a section that is fine in service.
 * Both tests below are written to fail on that basis and pass on the service one.
 */
class EcpAdvancedBeamServiceabilityBasisTest {

    private fun design(dead: Double, live: Double, combination: LoadCombination) =
        ECPAdvancedBeam().designBeam(
            BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR, 30.0, 420.0, dead, live,
            300.0, 600.0, inventory = null, loadCombination = combination
        )

    @Test
    fun `the crack width is read on the service moment, not the factored one`() {
        val r = design(dead = 20.0, live = 10.0, combination = LoadCombination.DEAD_LIVE)
        val crack = r.crackWidthCheck!!
        val flex = r.flexureResult
        // Hand arithmetic from the entered loads: a simply supported 6 m span carries wL²/8.
        val serviceMoment = (20.0 + 10.0) * 6.0 * 6.0 / 8.0   // 135.0 kN.m
        val factoredMoment = serviceMoment * 1.5              // what the engine used to pass
        val d = 600.0 - 50.0
        fun width(moment: Double): Double {
            val fs = moment * 1e6 / (flex.astProvided * 0.85 * d)
            val acr = 40.0 + if (flex.spacing > 0.0) flex.spacing / 2.0 else 75.0
            return 3.3 * (fs / 200000.0) * acr
        }
        val onService = width(serviceMoment)
        val onFactored = width(factoredMoment)
        assertTrue("this case has to be able to tell the two bases apart", abs(onService - onFactored) > 1e-3)
        assertEquals("crack width must follow the service moment", onService, crack.calculatedWidth!!, 1e-6)
    }

    @Test
    fun `neither serviceability check moves when only the load combination changes`() {
        // Dead load only, so the service load is the same under both combinations. The design sits at minimum steel
        // either way, so the provided area is the same too, and only the factored load differs (1.4 against 1.5).
        val deadOnly = design(dead = 5.0, live = 0.0, combination = LoadCombination.DEAD_ONLY)
        val deadLive = design(dead = 5.0, live = 0.0, combination = LoadCombination.DEAD_LIVE)
        assertEquals("the two combinations must design the same steel here",
            deadOnly.flexureResult.astProvided, deadLive.flexureResult.astProvided, 1e-9)
        assertEquals("crack width is a service check and cannot follow the combination factor",
            deadOnly.crackWidthCheck!!.calculatedWidth!!, deadLive.crackWidthCheck!!.calculatedWidth!!, 1e-9)
        assertEquals("deflection is a service check and cannot follow the combination factor",
            deadOnly.deflectionCheck.calculatedDeflection, deadLive.deflectionCheck.calculatedDeflection, 1e-9)
    }
}
