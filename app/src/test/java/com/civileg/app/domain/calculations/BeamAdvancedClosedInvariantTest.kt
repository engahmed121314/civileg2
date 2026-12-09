package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.beamSelfWeightKnPerM
import com.civileg.app.domain.calculations.utils.defaultBeamCoverMm
import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page now prints the beam's own weight and offers two advanced options on top of the same
 * engine: "this dead load already includes the weight" (the existing autoIncludeSelfWeight parameter,
 * inverted) and a clear cover (a new optional parameter whose default is the code's own value).
 *
 * The promise made to the engineer is that nothing about his numbers moved: with both advanced options
 * closed, the design is exactly the design he got before the page changed. designBeam is a pure function
 * of its arguments, so that promise is checkable rather than assertable: the call shape from before the
 * change and the call with the new parameters at their defaults must return equal results, field by
 * field, for every code, every support and a spread of inputs.
 */
class BeamAdvancedClosedInvariantTest {
    private val engine = testCalculatorEngine()

    private data class Inputs(
        val width: Double, val height: Double, val span: Double,
        val fcu: Double, val fy: Double, val deadLoad: Double, val liveLoad: Double,
        val bar: Int
    )

    private val cases = listOf(
        Inputs(250.0, 600.0, 5.0, 25.0, 360.0, 15.0, 10.0, 16),
        Inputs(200.0, 400.0, 3.0, 30.0, 400.0, 8.0, 5.0, 12),
        Inputs(300.0, 700.0, 8.0, 35.0, 420.0, 22.0, 15.0, 20),
        Inputs(600.0, 600.0, 6.0, 25.0, 360.0, 20.0, 10.0, 16),
        Inputs(150.0, 300.0, 2.0, 20.0, 240.0, 4.0, 2.0, 10),
        Inputs(400.0, 800.0, 12.0, 40.0, 500.0, 30.0, 20.0, 25)
    )

    @Test fun advancedClosedIsIdenticalToTheCallShapeFromBeforeTheChange() {
        for (code in DesignCode.entries) {
            for (support in CalculatorEngine.SupportType.values()) {
                for (c in cases) {
                    // Before the change: no cover parameter existed and the weight was always added.
                    val before = engine.designBeam(
                        width = c.width, height = c.height, span = c.span, fcu = c.fcu, fy = c.fy,
                        deadLoad = c.deadLoad, liveLoad = c.liveLoad, preferredDiameter = c.bar,
                        code = code, supportType = support
                    )
                    // After the change, both advanced options closed: cover left at the code's value.
                    val after = engine.designBeam(
                        width = c.width, height = c.height, span = c.span, fcu = c.fcu, fy = c.fy,
                        deadLoad = c.deadLoad, liveLoad = c.liveLoad, preferredDiameter = c.bar,
                        code = code, supportType = support,
                        autoIncludeSelfWeight = true, coverMm = null
                    )
                    assertEquals("$code/$support/$c", before, after)
                }
            }
        }
    }

    @Test fun passingTheCodesOwnCoverChangesNothing() {
        val c = cases[0]
        for (code in DesignCode.entries) {
            val closed = engine.designBeam(
                c.width, c.height, c.span, c.fcu, c.fy, c.deadLoad, c.liveLoad, c.bar, code
            )
            val explicit = engine.designBeam(
                c.width, c.height, c.span, c.fcu, c.fy, c.deadLoad, c.liveLoad, c.bar, code,
                coverMm = defaultBeamCoverMm(code)
            )
            assertEquals("$code with its own cover typed in", closed, explicit)
        }
        assertEquals(40.0, defaultBeamCoverMm(DesignCode.ECP), 0.0)
        assertEquals(40.0, defaultBeamCoverMm(DesignCode.ACI), 0.0)
        assertEquals(50.0, defaultBeamCoverMm(DesignCode.SBC), 0.0)
    }

    @Test fun thePrintedWeightIsTheEnginesOwnExpression() {
        // The line the page prints and the number the engine adds are one function, and this is the
        // expression the engine used before the page changed.
        for (c in cases) {
            assertEquals(
                25.0 * (c.width / 1000.0) * (c.height / 1000.0),
                beamSelfWeightKnPerM(c.width, c.height),
                0.0
            )
        }
    }

    @Test fun theAdvancedSwitchIsExactlyTheSelfWeightAndNothingElse() {
        val c = cases[0]
        val weight = beamSelfWeightKnPerM(c.width, c.height)
        // Field says "without the weight": the engine adds it. Field says "already includes it": it does not.
        val added = engine.designBeam(
            c.width, c.height, c.span, c.fcu, c.fy, c.deadLoad, c.liveLoad, c.bar, DesignCode.ECP,
            autoIncludeSelfWeight = true
        )
        val notAdded = engine.designBeam(
            c.width, c.height, c.span, c.fcu, c.fy, c.deadLoad, c.liveLoad, c.bar, DesignCode.ECP,
            autoIncludeSelfWeight = false
        )
        assertTrue("adding the weight must raise the moment", added.mu > notAdded.mu)
        // The moment is linear in the factored total load, not in the dead load alone: the live load rides in the
        // same combination, so the ratio of the moments is the ratio of the two factored totals. Dividing the two
        // dead loads instead ignores the live load and asks the engine for a ratio it was never going to return.
        val prov = CodeProvisions.forCode(DesignCode.ECP)
        val factoredWithout = prov.loadFactorDead * c.deadLoad + prov.loadFactorLive * c.liveLoad
        val factoredWith = prov.loadFactorDead * (c.deadLoad + weight) + prov.loadFactorLive * c.liveLoad
        assertEquals(factoredWith / factoredWithout, added.mu / notAdded.mu, 1e-9)
    }
}
