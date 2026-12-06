package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The circular tank's two repaired rules, asserted on the engine.
 *
 *  - The hoop minimum is the water-retaining per-face band (clause 4-3-4-7 (e)(1)), not less than half the
 *    horizontal total (clause 6-2-5-6-2). It used to be 0.80% / 0.40% of b*t, which are the vertical totals
 *    for wholly-in-tension and wholly-in-compression, applied to a hoop as if either were a hoop minimum.
 *  - The hoop service stress is designed to, and the comparison is a check row, so it reaches the tank
 *    verdict instead of only writing a warning.
 */
class CircularTankAcceptanceTest {

    private val engine = ECPTank()

    /** R = 3 m, wall 3 m, water 2.7 m: t = 250 mm, hoop tension 79.5 kN/m, so the minimum governs. */
    private fun small() =
        engine.calculateTank(6000.0, 6000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)

    /** R = 20 m, wall 5 m, water 4.7 m: hoop tension 922.1 kN/m, far above every minimum. */
    private fun wide() =
        engine.calculateTank(40000.0, 40000.0, 5000.0, 4700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)

    @Test
    fun `hoop minimum is the water-retaining per-face band`() {
        val r = small()
        val t = r.wallThickness                       // 250 mm
        val band = (0.0015 + 0.0015 * (t - 200.0) / 400.0) * 1000.0 * t   // 0.16875% per face = 421.9 mm2/m
        assertEquals(421.9, band, 0.5)
        assertEquals("the minimum governs: 79.5 kN/m of hoop tension needs 305 mm2/m", band, r.wallReinforcement.astRequired, 0.5)
    }

    @Test
    fun `hoop service stress is a check row that is met, not a warning`() {
        val r = wide()
        val row = r.safetyChecks.first { it.name == "Service Steel Stress (Crack)" }
        assertFalse("fy 420 is a tabulated grade, so the row is assessed", row.notAssessed)
        assertTrue("the design meets the limit it prints: ${row.value} / ${row.limit} MPa", row.isSafe)
        assertTrue(row.value <= row.limit)
        assertEquals("no warning is left behind once the area is designed to the limit", 0, r.wallReinforcement.warnings.size)
    }

    @Test
    fun `hoop bar diameter and spacing rows follow the horizontal-steel clause`() {
        val r = small()
        val dia = r.safetyChecks.first { it.name == "Hoop Bar Diameter" }
        val sp = r.safetyChecks.first { it.name == "Hoop Bar Spacing" }
        assertTrue(dia.isSafe)
        assertTrue(sp.isSafe)
        assertEquals("the spacing cap is 15 vertical bar diameters or 200 mm, whichever is smaller",
            minOf(15.0 * r.wallReinforcement.tiesDiameter, 200.0), sp.limit, 1e-9)
        assertTrue(sp.value <= sp.limit)
    }

    @Test
    fun `base minimum is the bending tension-face ratio`() {
        // R = 3 m, wall 3 m: base 600 mm, demand 1367.4 mm2/m. The old 0.40% of b*t would have forced 2400.
        val r = small()
        assertEquals(600.0, r.baseThickness, 1e-9)
        assertEquals(1367.4, r.baseReinforcement.astRequired, 1.0)
        assertTrue("never below the tension-face ratio of the actual section",
            r.baseReinforcement.astRequired >= ECPTank.tensionFaceRatio(420.0, 30.0) * 1000.0 * 600.0)
    }

    @Test
    fun `vertical minimum is the greatest of the bending ratio, the wall band and half the total`() {
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 420.0, TankType.CIRCULAR_ELEVATED)
        val t = r.wallThickness                       // 350 mm
        val min = engine.verticalMinPerFace(t, 420.0, 35.0)
        assertEquals(0.0020625, min, 1e-9)            // the band at 350 mm beats 0.165% bending and the 0.20% half
        val provided = (1000.0 / r.wallReinforcement.tiesSpacing) *
            Math.PI * r.wallReinforcement.tiesDiameter * r.wallReinforcement.tiesDiameter / 4.0
        assertTrue("vertical provided $provided must cover the minimum ${min * 1000.0 * t}",
            provided >= min * 1000.0 * t)
    }

    @Test
    fun `the ratio helpers follow the printed columns`() {
        // bending tension face, clause 6-2-5-6-1
        assertEquals(0.0015, ECPTank.tensionFaceRatio(420.0, 30.0), 1e-12)
        assertEquals(0.0018, ECPTank.tensionFaceRatio(420.0, 40.0), 1e-12)
        assertEquals(0.00165, ECPTank.tensionFaceRatio(420.0, 35.0), 1e-12)
        assertEquals("mild steel column", 0.0025, ECPTank.tensionFaceRatio(240.0, 30.0), 1e-12)
        assertEquals("a grade between the columns takes the mild column", 0.0025, ECPTank.tensionFaceRatio(300.0, 30.0), 1e-12)
        // total horizontal steel, clause 6-2-5-6-2
        assertEquals(0.0030, ECPTank.rhoHorizontalTotal(240.0), 1e-12)
        assertEquals(0.0025, ECPTank.rhoHorizontalTotal(350.0), 1e-12)
        assertEquals("between the columns takes the 240 column", 0.0030, ECPTank.rhoHorizontalTotal(300.0), 1e-12)
        // vertical minimum per face, the greatest of the three
        assertEquals(0.0020, engine.verticalMinPerFace(200.0, 420.0, 30.0), 1e-12)
        assertEquals(0.0025, engine.verticalMinPerFace(200.0, 240.0, 30.0), 1e-12)
    }
    @Test
    fun `an untabulated grade leaves the service-stress row not assessed and warns nothing`() {
        // Tables 4-14/4-15 tabulate fy 240, 350 and 420 only. At fy 400 there is no allowable to compare against,
        // so the row reports and does not judge, and the hoop must not read as an unsafe design or raise the
        // shortfall warning for a limit that does not exist.
        val r = engine.calculateTank(6000.0, 6000.0, 4000.0, 3500.0, 35.0, 400.0, TankType.CIRCULAR_ELEVATED)
        val row = r.safetyChecks.first { it.name == "Service Steel Stress (Crack)" }
        assertTrue("fy 400 is not a tabulated grade: ${row.description}", row.notAssessed)
        assertEquals("a row that compared nothing carries no numbers", 0.0, row.value, 0.0)
        assertEquals(0.0, row.limit, 0.0)
        assertTrue("a grade with no allowable is not an unsafe hoop", r.wallReinforcement.isSafe)
        assertEquals("and it must not raise the shortfall warning", 0, r.wallReinforcement.warnings.size)
        assertTrue("the reason names the grade: ${row.description}", row.description.contains("400"))
    }
}
