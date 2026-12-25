package com.civileg.core.engineering

import com.civileg.app.domain.calculations.base.RetainingWallInput as AppWallInput
import com.civileg.app.domain.calculations.ecp.ECPRetainingWall
import com.civileg.core.calculations.entities.CodeFactors
import com.civileg.core.calculations.entities.CodeFamily
import com.civileg.core.calculations.entities.ConcreteCodeParams
import com.civileg.core.calculations.entities.ConcreteMaterial
import com.civileg.core.calculations.entities.SteelMaterial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Worked cases for the seven corrections in UnifiedRetainingWallDesign.
 *
 * Every number below is arithmetic written out in the test from the input, not a value read back from the engine:
 * that is what makes each case fail without its correction. The default wall is 4.0 m tall, 0.4 m at the stem base
 * and 0.25 m at the top, on a 2.0 m base 0.4 m thick with a 0.5 m toe and a 1.5 m heel, backfill 18 kN/m3 at
 * phi = 30 (ka = 1/3), surcharge 10 kN/m2, water table at the base (dry), fcu 25, fy 420.
 */
class UnifiedRetainingWallDeadEngineTest {

    private fun engine() = UnifiedRetainingWallDesign(
        // The ECP factors are required by the type now, and supplied explicitly here: they were once an optional
        // field that the engine read as 1.0/1.0 when it was left out, which is not ECP 203's 1.5/1.15.
        ConcreteCodeParams(CodeFamily.ECP_203, CodeFactors(gammaC = 1.5, gammaS = 1.15)),
        ConcreteMaterial(25.0, 25.0),
        SteelMaterial(420.0)
    )

    private fun input(q: Double = 10.0) = RetainingWallInput(
        wallHeight = 4.0,
        stemBaseThickness = 0.4,
        stemTopThickness = 0.25,
        baseWidth = 2.0,
        baseThickness = 0.4,
        toeLength = 0.5,
        heelLength = 1.5,
        soilDensity = 18.0,
        frictionAngle = 30.0,
        surchargeLoad = q,
        waterTableDepth = 4.0,
        fcu = 25.0,
        fy = 420.0
    )

    /** Weights and arms shared by the first three cases, written out from the input. */
    private object Worked {
        const val KA = 1.0 / 3.0
        // stem: 0.5*(0.4+0.25)*(4.0-0.4)*25 = 29.25 kN/m, arm 0.5 + (0.4^2+0.4*0.25+0.25^2)/(3*0.65) = 0.665385 m
        const val STEM_W = 29.25
        const val STEM_ARM = 0.5 + (0.16 + 0.1 + 0.0625) / (3.0 * 0.65)
        // base: 2.0*0.4*25 = 20.0 kN/m at 1.0 m
        const val BASE_W = 20.0
        const val BASE_ARM = 1.0
        // heel soil: 1.5*(4.0-0.4)*18 = 97.2 kN/m at 2.0 - 1.5/2 = 1.25 m
        const val HEEL_W = 97.2
        const val HEEL_ARM = 1.25
        const val TOTAL_W = STEM_W + BASE_W + HEEL_W
        const val M_RESIST = STEM_W * STEM_ARM + BASE_W * BASE_ARM + HEEL_W * HEEL_ARM
    }

    // ── 1. stemArm: the trapezoid centroid, not tBase*(H+2*tTop)/(3*(tBase+tTop)) ──
    @Test
    fun overturningFs_usesTheStemTrapezoidCentroid() {
        // Dry: pDry = 0.5*(1/3)*18*4^2 = 48.0 kN/m at 4/3 m; surcharge 10: (1/3)*10*4 = 13.3333 kN/m at 2.0 m.
        val mOverturn = 48.0 * (4.0 / 3.0) + (1.0 / 3.0) * 10.0 * 4.0 * 2.0
        val expected = Worked.M_RESIST / mOverturn
        // 160.9625 / 90.6667 = 1.7752. With the old arm (0.5 + 0.4*4.5/1.95 = 1.4231) and the old full-height
        // stem weight (32.5) the same wall came out at 2.2850.
        assertEquals(1.7752, expected, 0.001)
        assertEquals(expected, engine().designRetainingWall(input()).overturningFS, 0.002)
    }

    // ── 2. qcu = 0.16*sqrt(fcu/gamma_c), not the 0.24 of Eq 4-39 ──
    @Test
    fun stirrupRow_carriesTheEq4_29ConcreteShearResistance() {
        val qcu = 0.16 * sqrt(25.0 / 1.5)   // 0.65320 N/mm2
        val out = engine().designRetainingWall(input())
        val row = out.safetyChecks.first { it.name == "Shear" }
        assertEquals(0.67 * qcu, row.limit, 1e-3)
        // The 0.24 it used to carry gives 0.67*0.97980 = 0.65647, which this rejects.
        assertFalse(kotlin.math.abs(row.limit - 0.65647) < 1e-3)
    }

    // ── 3. bearing past the middle third is a triangle over 3*(B/2 - e) ──
    @Test
    fun bearingPastTheKern_isTheTriangularDistribution() {
        // Surcharge 20: pSur = (1/3)*20*4 = 26.6667 at 2.0 m -> Mo = 48*(4/3) + 26.6667*2 = 117.3333 kN.m/m.
        val mOverturn = 48.0 * (4.0 / 3.0) + (1.0 / 3.0) * 20.0 * 4.0 * 2.0
        val eccentricity = (Worked.M_RESIST - mOverturn) / Worked.TOTAL_W  // 0.29791 m from the toe-side edge...
        val e = kotlin.math.abs(1.0 - eccentricity)                        // 0.70209 > B/6 = 0.33333
        val expectedMax = 2.0 * Worked.TOTAL_W / (3.0 * (1.0 - e))         // 327.7 kN/m2
        assertTrue(e > 2.0 / 6.0)
        val out = engine().designRetainingWall(input(q = 20.0))
        assertEquals(expectedMax, out.maxBearingPressure, 0.5)
        assertEquals(0.0, out.minBearingPressure, 1e-9)
        // The linear expression it used to run past the kern gives 227.5 here.
        assertFalse(kotlin.math.abs(out.maxBearingPressure - 227.5) < 1.0)
    }

    // ── 4. the toe moment is designed at the 1.6 lateral factor ──
    @Test
    fun toeMoment_carriesTheLateralLoadFactor() {
        val out = engine().designRetainingWall(input(q = 20.0))
        val raw = out.maxBearingPressure * 0.5 * 0.5 / 2.0 - out.minBearingPressure * 0.5 * 0.5 / 6.0
        assertEquals(1.6, out.toeMoment / raw, 1e-6)
    }

    // ── 5. the tapered rows: no stray 0.5, and no verdict they did not compute ──
    @Test
    fun taperedStemRows_areDemandOnlyNotes() {
        val out = engine().designRetainingWall(input())
        // M(y=H) = ka*gamma*H^3/6 = (1/3)*18*64/6 = 64.00 kN.m/m; the stray 0.5 printed 32.00.
        val stemNote = out.codeNotes.first { it.contains("Stem tapered") && it.contains("y=H ") || it.startsWith("Stem tapered: y=H ") }
        assertTrue(stemNote, stemNote.contains("64.00"))
        assertTrue(stemNote, stemNote.contains("demand only"))
        assertFalse(out.safetyChecks.any { it.name.startsWith("Stem y=") })
    }

    // ── 6. end to end against the live engine: same input, both engines ──
    //
    // FINDING, recorded here rather than smoothed over: the two engines do not agree, and the whole disagreement is
    // one line in the live engine. ECPRetainingWall.kt:42 weighs the stem over the full H
    // (0.5*(tBase+tTop)*H*25 = 32.5 kN/m) while :43 weighs the base slab again on its own line, so the slab's
    // thickness is counted twice; this file now weighs the stem over H - tFooting (29.25 kN/m). Correcting only that
    // weight in the live engine's numbers reproduces the dead engine exactly, on all three factors and on qmax.
    @Test
    fun liveEcpEngineDiffersOnlyByItsFullHeightStemWeight() {
        val live = ECPRetainingWall().designRetainingWall(
            AppWallInput(
                wallHeight = 4.0, stemBaseThickness = 0.4, stemTopThickness = 0.25,
                baseWidth = 2.0, baseThickness = 0.4, toeLength = 0.5, heelLength = 1.5,
                soilDensity = 18.0, frictionAngle = 30.0, surchargeLoad = 10.0,
                waterTableDepth = 4.0, fcu = 25.0, fy = 420.0
            )
        )
        val dead = engine().designRetainingWall(input())
        val mOverturn = 48.0 * (4.0 / 3.0) + (1.0 / 3.0) * 10.0 * 4.0 * 2.0
        val pa = 48.0 + (1.0 / 3.0) * 10.0 * 4.0

        // the slab's thickness, counted once in this file and twice in the live one
        val overCount = 0.5 * (0.4 + 0.25) * 4.0 * 25.0 - Worked.STEM_W      // 3.25 kN/m
        val mResistLive = Worked.M_RESIST + overCount * Worked.STEM_ARM
        val wLive = Worked.TOTAL_W + overCount

        // overturning and sliding: the live value is exactly the dead value plus that weight
        assertEquals(dead.overturningFS + overCount * Worked.STEM_ARM / mOverturn, live.overturningFS, 1e-6)
        assertEquals(dead.slidingFS + 0.5 * overCount / pa, live.slidingFS, 1e-6)
        assertTrue(live.overturningFS > dead.overturningFS)

        // bearing: recomputed from the live engine's own weights, which lands on its reported qmax
        val eLive = kotlin.math.abs(1.0 - (mResistLive - mOverturn) / wLive)
        assertTrue(eLive > 2.0 / 6.0)
        assertEquals(2.0 * wLive / (3.0 * (1.0 - eLive)), live.maxBearingPressure, 1e-6)
        assertTrue(live.maxBearingPressure > dead.maxBearingPressure)
    }
}
