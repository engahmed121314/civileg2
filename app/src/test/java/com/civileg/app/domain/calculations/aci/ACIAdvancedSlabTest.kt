package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertTrue(result.flexureResult.requiredReinforcement > 0.0)
    }

    /**
     * A 5.0 x 6.0 m panel at 200 mm carries 21.28 kNm/m in the short direction, not 0.0000213. wu = (5 + 3) x 1.4 =
     * 11.2 kN/m2, lx = 5.0 m, and the governing short-direction coefficient is 0.076, so Mu = 11.2 x 5.0^2 x 0.076 =
     * 21.28 kNm/m. At d = 200 - 20 - 6 = 174 mm that is Rn = 21.28e6 / (0.9 x 1000 x 174^2) = 0.78, the value the
     * strip design prints. The minimum-thickness row reads L/20 = 250 mm, which only comes out right when the strip
     * is handed the span in millimetres.
     */
    @Test
    fun testTwoWayPanel_designMomentAndSpanMatchHandCheck() {
        val slabType = SlabType.TwoWay(
            thickness = 200.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            supportConditions = supportConditions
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

        assertEquals(250.0, result.flexureResult.minThickness, 1e-9)
        val notes = result.flexureResult.codeNotes.joinToString("\n")
        assertTrue(notes, notes.contains("Rn=0.78"))
        assertFalse(notes, notes.contains("Rn=0.00"))
    }

    /**
     * A 5.0 m span at 200 mm: L/240 = 20.8 mm of allowable deflection against 15.9 mm long term, ratio 0.76. Before the
     * fix the same panel read an allowable of 0.02 mm and a ratio of 0.00, because the span was divided by 1000 before
     * it reached the limit.
     */
    @Test
    fun testTwoWayDeflection_allowableAndRatioMatchHandCheck() {
        val slabType = SlabType.TwoWay(
            thickness = 200.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            supportConditions = supportConditions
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

        assertEquals(20.83, result.deflectionCheck.allowableDeflection, 0.05)
        assertEquals(0.76, result.deflectionCheck.ratio, 0.02)
        assertTrue(result.deflectionCheck.isSafe)
    }

    /**
     * The same check has to be able to fail. A 6.0 m span at 120 mm gives L/240 = 25.0 mm against 152.7 mm long term,
     * ratio 6.1, so the check fails - which no span and no thickness could do while the ratio read zero.
     */
    @Test
    fun testTwoWayDeflection_shallowLongSpanFails() {
        val slabType = SlabType.TwoWay(
            thickness = 120.0,
            shortSpan = 6.0,
            longSpan = 6.0,
            supportConditions = supportConditions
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

        assertEquals(25.0, result.deflectionCheck.allowableDeflection, 0.05)
        assertTrue(result.deflectionCheck.ratio > 1.0)
        assertFalse(result.deflectionCheck.isSafe)
    }

    /**
     * A 5.0 m span at 200 mm: wu = 11.2 kN/m2 gives Vu = 11.2 x 5.0 / 2 = 28.0 kN/m against phi Vc = 0.75 x 0.17 x
     * sqrt(24) x 174 = 108.7 kN/m, a utilization of 0.26. Before the fix the span was divided by 1000 first and the
     * utilization read 0.00026.
     */
    @Test
    fun testTwoWayShear_utilizationMatchesHandCheck() {
        val slabType = SlabType.TwoWay(
            thickness = 200.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            supportConditions = supportConditions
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

        assertEquals(28.0, result.shearCheck.appliedShear, 0.05)
        assertEquals(0.26, result.shearCheck.utilizationRatio, 0.01)
        assertTrue(result.shearCheck.isSafe)
    }

    /**
     * The same check has to be able to fail. A 6.0 m span at 150 mm under 20 kN/m2 dead and 10 live gives
     * Vu = 42.0 x 6.0 / 2 = 126.0 kN/m against phi Vc = 0.75 x 0.17 x sqrt(24) x 124 = 77.5 kN/m: utilization 1.63,
     * so the shear check fails. No load could push it there while the span was divided by 1000.
     */
    @Test
    fun testTwoWayShear_heavilyLoadedSlabFails() {
        val slabType = SlabType.TwoWay(
            thickness = 150.0,
            shortSpan = 6.0,
            longSpan = 6.0,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 20.0,
            liveLoad = 10.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertEquals(126.0, result.shearCheck.appliedShear, 0.05)
        assertTrue(result.shearCheck.utilizationRatio > 1.0)
        assertFalse(result.shearCheck.isSafe)
    }

    /**
     * The page supplies the flat-plate panel in metres. A 5.0 x 6.0 m panel under wu = 11.2 kN/m2 gives a static
     * moment Mo = wu x l2 x ln^2 / 8 = 11.2 x 6.0 x 25.0 / 8 = 210.0 kN.m. Before the fix the panel was divided by
     * 1000 first and Mo read 0.0002 kN.m.
     */
    @Test
    fun testFlatPlate_panelIsReadInMetres() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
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

        val notes = result.flexureResult.codeNotes
        assertTrue(notes.any { it.contains("ln=5.00 m, l2=6.00 m") })
        assertTrue(notes.joinToString("\n"), notes.any { it.startsWith("Mo =") && it.contains("210.0") })
    }


    /**
     * The column-strip moment is a moment per metre of strip: 0.75 x 0.65 x 210.0 kN.m over a 2.5 m column strip
     * is 40.95 kN.m/m, which gives Rn = 1.50, rho = 0.0037 and As = 647 mm2/m. Dividing by the strip width times
     * 1000 read 0.041 kN.m/m instead, 1000 times too small, so the design sat on minimum steel.
     */
    @Test
    fun testFlatPlate_columnStripMomentIsPerMetre() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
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

        val notes = result.flexureResult.codeNotes
        assertTrue(notes.joinToString("\n"), notes.any { it.contains("CS: M-=40.95, M+=17.64 kN.m/m") })

        val asReq = Regex("As_req = ([0-9.]+)")
            .find(notes.first { it.startsWith("As_req") })!!.groupValues[1].toDouble()
        assertTrue("As_req = $asReq mm2/m", asReq > 600.0 && asReq < 700.0)
    }


    /**
     * The punching demand is wu x (panel area - punching area). For a 5.0 x 6.0 m panel at 200 mm with a 400 mm
     * column: bo = 2(400+174) + 2(400+174) = 2296 mm, punching area 0.329 m2, so Vu = 11.2 x (30.0 - 0.329)
     * = 332.3 kN and vu = 0.832 MPa against phi vc = 0.75 x 0.33 x sqrt(24) = 1.212 MPa: utilization 0.69.
     * Before the fix the panel arrived in metres, the area came out 3e-5 m2, and the demand was negative.
     */
    @Test
    fun testFlatPlate_punchingDemandIsPositive() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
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

        val punching = result.punchingShearCheck!!
        assertEquals(332.3, punching.appliedShear, 1.0)
        assertEquals(0.69, punching.utilizationRatio, 0.02)
        assertTrue(punching.isSafe)
    }

    /**
     * The same check has to be able to fail. An 8.0 x 8.0 m panel at 200 mm under the same load gives
     * Vu = 11.2 x (64.0 - 0.329) = 713.1 kN, vu = 1.785 MPa against the same phi vc = 1.212 MPa: utilization
     * 1.47, so the column punches through. A negative demand could never get there.
     */
    @Test
    fun testFlatPlate_punchingDemandCanFail() {
        val slabType = SlabType.FlatPlate(
            thickness = 200.0,
            panelLength = 8.0,
            panelWidth = 8.0,
            columnSize = 400.0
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

        val punching = result.punchingShearCheck!!
        assertEquals(713.1, punching.appliedShear, 2.0)
        assertTrue(punching.utilizationRatio > 1.0)
        assertFalse(punching.isSafe)
        assertTrue(punching.shearHeadsRequired)
    }


    /**
     * The flat slab with drop panels takes the panel from the page in metres too. A 5.0 x 6.0 m panel gives
     * Mo = wu x l2 x ln^2 / 8 = 11.2 x 6.0 x 25.0 / 8 = 210.0 kN.m, and the minimum thickness of ln/33 is
     * 5000 / 33 = 151.5 mm. Before the fix the panel was divided by 1000, the minimum thickness came out 0.2 mm
     * and no panel could ever be too thin.
     */
    @Test
    fun testFlatSlab_panelIsReadInMetres() {
        val slabType = SlabType.FlatSlab(
            thickness = 200.0,
            dropPanelThickness = 50.0,
            dropPanelSize = 1.2,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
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

        assertEquals(151.5, result.flexureResult.minThickness, 1.0)
        assertTrue(
            result.flexureResult.codeNotes.joinToString("\n"),
            result.flexureResult.codeNotes.any { it.contains("Mo=210.0 kN.m") }
        )
    }


    /**
     * The drop-panel strip moments are per metre of strip. A 5.0 x 6.0 m panel under 10 kN/m2 dead and 10 live
     * gives wu = 28.0, Mo = 525.0 kN.m and a column-strip negative moment of 0.75 x 0.65 x 525.0 / 2.5
     * = 102.38 kN.m/m. On the 222 mm drop depth that is Rn = 2.31 and As = 1298 mm2/m, so the moment governs the
     * section. Dividing by the strip width times 1000 read 0.102 kN.m/m and left the design on minimum steel at
     * 647 mm2/m whatever the load.
     */
    @Test
    fun testFlatSlab_stripMomentIsPerMetre() {
        val slabType = SlabType.FlatSlab(
            thickness = 200.0,
            dropPanelThickness = 50.0,
            dropPanelSize = 1.2,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 10.0,
            liveLoad = 10.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertTrue(
            result.flexureResult.codeNotes.joinToString("\n"),
            result.flexureResult.codeNotes.any { it.contains("Neg (d=222): Rn=2.31") }
        )
        assertTrue(
            "As_req = ${result.flexureResult.requiredReinforcement} mm2/m",
            result.flexureResult.requiredReinforcement > 1200.0
        )
    }


    /**
     * The page supplies a one-way span in metres, and both the design above it and the base engine have to see it
     * that way. A 5.0 m span at 200 mm under wu = 11.2 kN/m2 gives Mu = 11.2 x 25.0 / 8 = 35.0 kN.m/m, which needs
     * 550 mm2/m at d = 174 against a minimum-steel floor of 313. Dividing the span by 1000 left the design on that
     * floor whatever the load.
     */
    @Test
    fun testOneWay_spanIsReadInMetres() {
        val slabType = SlabType.OneWay(
            thickness = 200.0,
            span = 5.0,
            width = 1.0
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

        val asReq = result.flexureResult.requiredReinforcement
        assertTrue("As = $asReq mm2/m", asReq > 480.0 && asReq < 620.0)
    }


    /**
     * A hordi slab: 5.0 m span, 300 mm total depth, ribs 120 mm wide at 500 mm centres with 200 mm blocks, under
     * wu = 14.0 kN/m2. The load per rib is 7.0 kN/m, so Mu = 7.0 x 25.0 / 10 = 17.5 kN.m per rib and Rn = 2.22 at
     * d = 270, which needs 182 mm2 per rib against a 94.5 mm2 minimum. The span was divided by 1000 and the rib sat
     * on minimum steel.
     */
    @Test
    fun testHordi_spanIsReadInMetres() {
        val slabType = SlabType.Hordi(
            totalThickness = 300.0,
            ribWidth = 120.0,
            ribSpacing = 500.0,
            blockWidth = 380.0,
            blockHeight = 200.0,
            span = 5.0,
            supportConditions = supportConditions
        )

        val result = engine.designSlab(
            slabType = slabType,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 6.0,
            liveLoad = 4.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        val notes = result.flexureResult.codeNotes
        assertTrue(notes.joinToString("\n"), notes.any { it.contains("Mu/rib = 17.5 kN.m") })
        val ribAs = Regex("As_rib=([0-9.]+)")
            .find(notes.first { it.contains("As_rib=") })!!.groupValues[1].toDouble()
        assertTrue("As_rib = $ribAs mm2", ribAs > 165.0 && ribAs < 200.0)
    }


    /**
     * Post-tensioned: a 5.0 m span at 200 mm under wu = 11.2 with 1000 kN of prestress. The balanced net load is
     * max(0.2 x 11.2, 11.2 - 100) = 2.24 kN/m2, so Mu = 2.24 x 25.0 / 12 = 4.67 kN.m/m and Rn = 0.17 at d = 174,
     * which sits on the minimum-steel floor at 507 mm2/m. The span was divided by 1000, so Mu was a million times
     * too small and Rn read 0.00.
     */
    @Test
    fun testPostTensioned_spanIsReadInMetres() {
        val slabType = SlabType.PostTensioned(
            thickness = 200.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            tendonType = TendonType.BONDED,
            prestressForce = 1000.0,
            eccentricity = 50.0,
            supportConditions = supportConditions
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

        val notes = result.flexureResult.codeNotes
        val rn = notes.first { it.startsWith("Rn = Mu") }
        assertTrue(rn, rn.contains("0.17"))
        assertEquals(507.4, result.flexureResult.requiredReinforcement, 15.0)
    }


    /**
     * Precast: a 5.0 m long, 1.0 m wide unit with a 200 mm plank and a 50 mm topping, under wu = 11.2. The load per
     * metre of width is 11.2 x 1.0 kN/m, so Mu = 11.2 x 25.0 / 8 = 35.0 kN.m and Rn = 0.78 at d = 224, which sits
     * on the minimum-steel floor at 653 mm2/m. Both the length and the width were divided by 1000.
     */
    @Test
    fun testPrecast_lengthAndWidthAreReadInMetres() {
        val slabType = SlabType.Precast(
            thickness = 200.0,
            width = 1.0,
            length = 5.0,
            toppingThickness = 50.0,
            prestressType = PrestressType.PRETENSIONED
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

        val notes = result.flexureResult.codeNotes
        val rn = notes.first { it.startsWith("Rn = Mu") }
        assertTrue(rn, rn.contains("0.78"))
        assertEquals(653.2, result.flexureResult.requiredReinforcement, 20.0)
    }


    /**
     * The reinforcement layout takes its bar length from the same span the page supplies, in metres. A 5.0 x 6.0 m
     * two-way panel at 200 mm gets 5.0 m bars across the short direction, and at 200 mm spacing that is 25 of them.
     * Dividing by 1000 printed 5 mm bars and a single bar on every slab kind.
     */
    @Test
    fun testReinforcementLayout_barLengthIsTheSpanInMetres() {
        val slabType = SlabType.TwoWay(
            thickness = 200.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            supportConditions = supportConditions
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

        val top = result.reinforcementLayout.topBars
        assertEquals(5.0, top.length, 0.01)
        assertEquals((5000.0 / top.spacing).toInt(), top.numberOfBars)
    }


    /**
     * The drop panel is a plan dimension the page labels in metres: a 2.0 m drop in a 5.0 x 6.0 m bay is a real
     * detail, and ACI 8.10.3 asks for at least L/6 = 0.83 m, so no warning is raised. The punching perimeter is then
     * 2(2000 + 222) + 2(2000 + 222) = 8888 mm and the demand on the 250 mm total depth is 11.2 x (30.0 - 4.94)
     * = 280.7 kN. While the drop was read as millimetres the extension check failed and the perimeter collapsed to
     * 888 mm.
     */
    @Test
    fun testFlatSlab_dropSizeIsReadInMetres() {
        val slabType = SlabType.FlatSlab(
            thickness = 200.0,
            dropPanelThickness = 50.0,
            dropPanelSize = 2.0,
            panelLength = 5.0,
            panelWidth = 6.0,
            columnSize = 400.0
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

        assertFalse(
            result.flexureResult.warnings.joinToString("\n"),
            result.flexureResult.warnings.any { it.contains("Drop size") }
        )
        val punching = result.punchingShearCheck!!
        assertEquals(8888.0, punching.criticalPerimeter, 1.0)
        assertEquals(280.7, punching.appliedShear, 1.0)
    }

}
