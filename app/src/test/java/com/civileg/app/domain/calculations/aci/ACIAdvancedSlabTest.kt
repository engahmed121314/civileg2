package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ACIAdvancedSlabTest {

    private lateinit var engine: ACIAdvancedSlab
    private val supportConditions = SlabSupportConditions(
        edgeA = EdgeCondition.SIMPLY_SUPPORTED,
        edgeB = EdgeCondition.SIMPLY_SUPPORTED,
        edgeC = EdgeCondition.SIMPLY_SUPPORTED,
        edgeD = EdgeCondition.SIMPLY_SUPPORTED
    )

    @Before
    fun setUp() {
        engine = ACIAdvancedSlab()
    }

    @Test
    fun testSolidSlab_goldenVector() {
        val slabType = SlabType.Solid(
            thickness = 160.0,
            shortSpan = 4.5,
            longSpan = 5.5,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 4.5,
            liveLoad = 3.5,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull(result)
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
        assertTrue(result.flexureResult.providedReinforcement >= result.flexureResult.requiredReinforcement)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testNegativeDeadLoad_rejectedByInputGuard() {
        val slabType = SlabType.Solid(
            thickness = 160.0,
            shortSpan = 4.5,
            longSpan = 5.5,
            supportConditions = supportConditions
        )

        engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = -4.5,
            liveLoad = 3.5,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )
    }

    @Test
    fun testFlatPlate_goldenVector() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 6.0,
            panelWidth = 6.0,
            columnSize = 450.0
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 5.0,
            liveLoad = 3.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertNotNull(result)

        // The panel is entered in metres. 6 x 6 m at wu = (5 + 3) x 1.4 = 11.2 kN/m2 gives
        // Mo = 11.2 x 6 x 6^2 / 8 = 302.4 kN.m, and ACI Table 8.3.1.1 gives h_min = 6000 / 30 = 200 mm.
        // Reading the panel as millimetres made those 3.02e-7 kN.m and 0.2 mm.
        assertEquals(200.0, result.flexureResult.minThickness, 1e-6)
        val moNote = result.flexureResult.codeNotes.single { it.startsWith("Mo = wu") }
        assertEquals(302.4, moNote.substringAfterLast("= ").removeSuffix(" kN.m").toDouble(), 0.05)

        // ACI 8.10.4: M- = 0.70 Mo = 211.68 kN.m, the governing negative share of Table 8.10.4.2 for a slab
        // without beams, because the page states neither the span position nor the edge restraint. 75% of it sits
        // in the column strip (8.10.5.1 at alpha_f1 l2/l1 = 0), which is min(ln/2, l2/2) = 3.0 m wide, so
        // 52.92 kN.m/m. With d = 200 - 20 - 6 = 174 mm, fc' = 24 MPa and fy = 420: Rn = 1.9421, rho = 0.004868,
        // As = 847.0 mm2/m. The positive side is 45.97 kN.m/m in the middle strip, below that, so the negative
        // governs. The interior-span pair of 8.10.4.1 would give 783.4 and understate the support moment.
        assertEquals(847.0, result.flexureResult.requiredReinforcement, 0.1)
    }

    /**
     * The page enters the one-way span in metres - the field is labelled Span (m) and AdvancedDesignScreen.kt:570
     * passes it through unchanged - so 6.0 is a six-metre span. The engine used to divide it by a thousand for
     * the moment and hand it to the base engine as millimetres, which designed a 6 mm slab: As = 328.9 mm2/m,
     * minimum thickness 0.30 mm, utilization 2.75e-06, and a green result on every row.
     *
     * Executed against the engine, 6.0 now gives As = 956.7 mm2/m and a 300 mm minimum thickness (8.3.1.1 for a
     * one-way slab), so a 200 mm section is below the minimum and the utilization is 2.909 - the honest answer
     * for this thickness, not a pass.
     */
    @Test
    fun aSixMetreOneWaySpanIsDesignedAsSixMetres() {
        val slab = SlabType.OneWay(thickness = 200.0, span = 6.0, width = 4.0)
        val f = engine.designSlab(slab, 30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE).flexureResult
        assertEquals("steel for a 6 m span on a 200 mm slab", 956.7, f.requiredReinforcement, 1.0)
        assertEquals("8.3.1.1 minimum thickness for a 6 m one-way span", 300.0, f.minThickness, 0.5)
        assertTrue("a 200 mm slab is below that minimum, so the design does not pass", f.utilizationRatio > 1.0)
    }

    /** The millimetre reading of the same field must not read as a design at all: 0.006 m is a 6 mm span. */
    @Test
    fun aSixMillimetreSpanIsNotAOneWayDesign() {
        val slab = SlabType.OneWay(thickness = 200.0, span = 0.006, width = 4.0)
        val f = engine.designSlab(slab, 30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE).flexureResult
        assertTrue("a 6 mm span cannot carry a 300 mm minimum thickness", f.minThickness < 1.0)
        assertTrue("and its utilization is numerically meaningless", f.utilizationRatio < 1e-3)
    }

    /**
     * The shear demand used to be computed on the span divided by a thousand, so a 6.0 m panel reported
     * appliedShear = 0.0378 kN/m against a capacity of 144.9 and passed on a number no panel produces.
     *
     * Hand: the engine's factored load for dead 6.0 and live 3.0 is 1.4 x (6.0 + 3.0) = 12.6 kN/m2, so
     * Vu = wu l / 2 = 12.6 x 6.0 / 2 = 37.8 kN/m for every slab type on the page. Executed against the engine
     * after the fix, all three report 37.8.
     */
    @Test
    fun theShearDemandIsTheRealShearOnTheRealSpan() {
        val hand = 37.8
        val cases = listOf(
            "OneWay" to SlabType.OneWay(thickness = 200.0, span = 6.0, width = 4.0),
            "Solid" to SlabType.Solid(thickness = 200.0, shortSpan = 6.0, longSpan = 7.0, supportConditions = supportConditions),
            "TwoWay" to SlabType.TwoWay(thickness = 200.0, shortSpan = 6.0, longSpan = 7.0, supportConditions = supportConditions)
        )
        for ((name, slab) in cases) {
            val c = engine.designSlab(slab, 30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE).shearCheck
            assertEquals("$name: Vu must be the shear on the 6.0 m span", hand, c.appliedShear, 0.1)
        }
    }

    /** And a span read as millimetres is now visibly impossible instead of silently passing: 6000 m is not a design. */
    @Test
    fun aSpanTypedInMillimetresDoesNotPassTheShearCheck() {
        val c = engine.designSlab(
            SlabType.OneWay(thickness = 200.0, span = 6000.0, width = 4.0),
            30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE
        ).shearCheck
        assertTrue("a 6000 m span cannot pass", !c.isSafe)
    }

    /**
     * The Hordi branch divided the span by a thousand before using it, so the rib moment and the rib shear were
     * computed on 0.006 m instead of 6.0 m - a million times low on the moment, since it carries the span squared.
     *
     * Hand: wu = 12.6 kN/m2, rib spacing 0.5 m, so w = 6.3 kN/m per rib, Mu = w L^2 / 10 = 22.68 kN.m per rib and
     * Vu = w L / 2 = 18.9 kN per rib. Executed after the fix the section needs As = 252.6 mm2 per rib.
     */
    @Test
    fun aHordiRibIsDesignedOnTheSpanInMetres() {
        val hordi = SlabType.Hordi(
            totalThickness = 300.0, ribWidth = 120.0, ribSpacing = 500.0,
            blockWidth = 400.0, blockHeight = 200.0, span = 6.0, supportConditions = supportConditions
        )
        val r = engine.designSlab(hordi, 30.0, 400.0, 6.0, 3.0, null, LoadCombination.DEAD_LIVE)
        val f = r.flexureResult
        // Hand check. Loads: dead 6.0 + live 3.0 at the ACI factor 1.4 -> wu = 12.6 kN/m2; per rib 12.6 x 0.5 = 6.3 kN/m.
        // Mu = 6.3 x 6.0^2 / 10 = 22.68 kN.m per rib. f'c = 0.8 x 30 = 24 MPa, fy 400, phi 0.90, bw 120 mm.
        // Bar and depth are resolved together. The chooser takes the smallest diameter whose bars fit ONE row in the
        //   120 mm rib at 25.2.1 clear spacing (2 fit per row at 27 mm clear for every diameter up to phi20), then
        //   d = 300 - 20 - db/2. 4 phi10 = 314.2 mm2 would carry the steel but needs two rows, and this page measures
        //   d to one layer, so phi10 is out; 3 phi12 also needs two rows; 2 phi14 = 307.9 mm2 fits one row.
        //   d = 300 - 20 - 14/2 = 273 mm.
        // Rn = 22.68e6 / (0.90 x 120 x 273^2) = 2.8177 MPa; 2 Rn / (0.85 f'c) = 5.6354 / 20.4 = 0.27625;
        //   rho = (0.85 x 24 / 400) (1 - sqrt(1 - 0.27625)) = 0.051 x 0.149262 = 0.0076124;
        //   As = 0.0076124 x 120 x 273 = 249.4 mm2 per rib.
        // Floor: rho_min = max(0.0018, 0.25 sqrt(24)/400 = 0.0030619) -> max(0.0030619 x 120 x 273 = 100.3,
        //   0.0015 x 120 x 300 = 54.0) = 100.3, so flexure governs and not the floor.
        // The check this replaces said 252.6 on a fixed d = 270, which is cover 20 + half a phi20: a bar this rib never
        //   gets. On the bar it does get, phi14, the rib carries 249.4 mm2 at d = 273.
        // What the hand check sits on. ACI 1.4D and 1.2D + 1.6L are being read as a real pair across the app right
        // now; this engine still applies one averaged factor, 1.4 (D + L) = 12.6 here, and 6.3 kN/m per rib follows.
        // When the combination lands this fails first and names the load, instead of the As assertion failing and
        // sending the next reader into the flexure formula after a bug that is not there.
        assertTrue("the engine's factored load is wu = 1.4 (D + L) = 12.6 kN/m2 today", r.codeNotes.any { it.contains("= 12.6 kN/m") })
        assertTrue("and the rib demand that follows: Mu = 6.3 x 6.0^2 / 10 = 22.7 kN.m per rib", f.codeNotes.any { it.contains("Mu/rib = 22.7 kN.m") })
        // And which rule decided: 100.3 mm2 is the 7.6.1.1 floor at this depth (rho_min 0.0030619 x 120 x 273). If a
        // load change ever drops the demand that far, this says the floor took over rather than leaving the As number
        // to change its meaning silently.
        assertTrue("the 7.6.1.1 floor (100.3 mm2) did not decide the steel, flexure did", f.requiredReinforcement > 101.0)
        assertEquals("steel per rib for a 6 m span on a 300 mm ribbed slab", 249.4, f.requiredReinforcement, 0.5)
        assertEquals("the rib bar the depth is formed on", 14.0, f.barDiameter, 0.0)
        assertTrue("and it fits the 120 mm rib in one row", f.codeNotes.any { it.contains("2 dia 14: one row of 2") })
        assertTrue("and the section must not be designed as a 6 mm span", f.utilizationRatio < 1.0)
    }
}
