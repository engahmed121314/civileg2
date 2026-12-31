package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The SBC lane carries no coupling beam design of its own.
 *
 * SBCShearWall had a designCouplingBeam override that nothing called: no page, no other engine, no test. Its demand
 * was invented - Vb = 0.3 x the wall's shear force, in both branches - and it went on to size diagonal reinforcement
 * from that number. A dead function is untidy; a dead function whose demand is fabricated is a trap, because the next
 * person to wire it up injects a number nobody entered and the code does not stop them.
 *
 * It is deleted. The interface default returns null, which is what the lane already answered through its own
 * hardcoded null, and the result states the gap: the page says the coupling beam demand is not computed from the wall
 * analysis.
 */
class SBCCouplingBeamNotDesignedTest {

    private fun resFile(path: String): File {
        val candidates = listOf(File(path), File("app/$path"), File("../app/$path"))
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
    }

    private fun input(type: WallType) = ShearWallInput(
        wallType = type,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 5000.0,
        shearForce = 800.0,
        bendingMoment = 3000.0,
        fcu = 30.0,
        fy = 420.0,
        fyv = 420.0,
        clearCover = 25.0,
        couplingBeamLength = 300.0,
        couplingBeamHeight = 700.0,
        couplingBeamClearSpan = 1500.0
    )

    @Test
    fun `the SBC engine holds no coupling beam design of its own`() {
        val source = resFile("src/main/java/com/civileg/app/domain/calculations/sbc/SBCShearWall.kt").readText()
        assertFalse("the invented estimator is gone", source.contains("designCouplingBeam"))
    }

    @Test
    fun `the interface default is what answers, and it answers null`() {
        assertNull(SBCShearWall().designCouplingBeam(input(WallType.COUPLED)))
    }

    @Test
    fun `a coupled SBC wall says the beam demand is not computed`() {
        val r = SBCShearWall().designWall(input(WallType.COUPLED))
        assertNull("no beam result is claimed", r.couplingBeamResult)
        val line = r.unassessed.firstOrNull { it.startsWith("Coupling beam (SBC 304 18.10.7)") }
            ?: throw AssertionError("the gap statement is missing: ${r.unassessed}")
        assertTrue("says the demand is not computed: $line", line.contains("not computed from the wall analysis"))
    }
}
