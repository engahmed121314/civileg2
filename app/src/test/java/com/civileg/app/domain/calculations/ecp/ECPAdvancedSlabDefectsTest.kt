package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass

/**
 * ECP 203-2025 Table 4-13, exposure class 1 with the very-dry carbonation row of Table 2-21: 20 mm of cover at fcu
 * above 25 N/mm2. That is the case the old hard-coded 20 mm was silently assuming, so it is named here once and
 * every number in this file is stated on it. A test about another class states its own.
 */
private val EXPOSURE_CLASS = EcpExposureClass.FIRST
private val DURABILITY_ROW = EcpDurabilityRow.CARBONATION_VERY_DRY


/**
 * The defects QA read in ECPAdvancedSlab: the negative punching demand (item 1), the precast span direction and units
 * (item 2), and the fabricated formwork areas (item 4). Item 3 (PT friction) belongs to another lane and is not touched here.
 */
class ECPAdvancedSlabDefectsTest {
    private val engine = ECPAdvancedSlab()

    private fun supports(e: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED) = SlabSupportConditions(e, e, e, e)

    private fun design(slab: SlabType, fcu: Double = 30.0, dead: Double = 6.0, live: Double = 3.0) =
        engine.designSlab(slab, fcu, 420.0, dead, live, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )

    // ---------- item 1: punching ----------

    @Test
    fun panelSmallerThanTheCriticalArea_refusesInsteadOfPassing() {
        val r = design(SlabType.FlatPlate(200.0, 0.5, 0.5, 400.0))
        val p = r.punchingShearCheck
        assertNotNull(p)
        assertFalse(p!!.isSafe)
        assertEquals(0.0, p.appliedShear, 1e-9)
        assertTrue(p.warnings.any { it.contains("does not exceed the critical area") })
        assertTrue(r.warnings.any { it.contains("does not exceed the critical area") })
        assertFalse(r.warnings.any { it.contains("Punching shear failure") })
    }

    @Test
    fun realPunchingDemand_isPositiveAndCanFail() {
        val r = design(SlabType.FlatPlate(150.0, 6.0, 6.0, 400.0), dead = 12.0, live = 8.0)
        val p = r.punchingShearCheck!!
        assertTrue("demand must be positive", p.appliedShear > 0.0)
        assertFalse(p.isSafe)
        assertTrue(r.warnings.any { it.contains("Punching shear failure") })
    }

    @Test
    fun punchingDemand_usesThePanelInSquareMetresOnce() {
        // ECP 203 combination used by the engine: 1.5 (D + L).
        val qu = 1.5 * (6.0 + 3.0)
        val d = 200.0 - 30.0
        val criticalArea = (0.4 + d / 1000.0) * (0.4 + d / 1000.0)
        val r = design(SlabType.FlatPlate(200.0, 6.0, 6.0, 400.0))
        assertEquals(qu * (36.0 - criticalArea), r.punchingShearCheck!!.appliedShear, 1e-6)
    }

    @Test
    fun lineSupportedSlab_hasNoPunchingCheckAtAll() {
        assertNull(design(SlabType.Solid(200.0, 5.0, 5.0, supports())).punchingShearCheck)
        assertNull(design(SlabType.OneWay(200.0, 4.0, 2.0)).punchingShearCheck)
    }

    // ---------- item 2: precast span ----------

    @Test
    fun precastSpanDirection_isAnEnteredFact() {
        val alongLength = design(SlabType.Precast(200.0, 1.2, 6.0, 0.0, PrestressType.PRETENSIONED, PrecastSpanDirection.LENGTH))
        val alongWidth = design(SlabType.Precast(200.0, 1.2, 6.0, 0.0, PrestressType.PRETENSIONED, PrecastSpanDirection.WIDTH))
        assertTrue(alongLength.flexureResult.requiredReinforcement > alongWidth.flexureResult.requiredReinforcement)
        val byDefault = design(SlabType.Precast(200.0, 1.2, 6.0, 0.0, PrestressType.PRETENSIONED))
        assertEquals(alongLength.flexureResult.requiredReinforcement, byDefault.flexureResult.requiredReinforcement, 1e-9)
    }

    @Test
    fun precastSpan_isInMetres_notDividedByAThousand() {
        val r = design(SlabType.Precast(200.0, 1.2, 6.0, 0.0, PrestressType.PRETENSIONED))
        assertTrue("As must reflect a 6 m span", r.flexureResult.requiredReinforcement > 500.0)
        assertEquals(6.0 * 1.2, r.formworkArea, 1e-9)
    }

    // ---------- item 4: formwork ----------

    @Test
    fun formwork_isComputedFromEnteredGeometryForEveryKind() {
        assertEquals(20.0, design(SlabType.Solid(200.0, 4.0, 5.0, supports())).formworkArea, 1e-9)
        assertEquals(8.0, design(SlabType.OneWay(200.0, 4.0, 2.0)).formworkArea, 1e-9)
        assertEquals(24.0, design(SlabType.TwoWay(200.0, 4.0, 6.0, supports())).formworkArea, 1e-9)
        assertEquals(36.0, design(SlabType.FlatPlate(200.0, 6.0, 6.0, 400.0)).formworkArea, 1e-9)
        assertEquals(24.0, design(SlabType.PostTensioned(200.0, 4.0, 6.0, TendonType.BONDED, 800.0, 50.0, supports())).formworkArea, 1e-9)
        assertEquals(7.2, design(SlabType.Precast(200.0, 1.2, 6.0, 0.0, PrestressType.PRETENSIONED)).formworkArea, 1e-9)
        // Waffle: soffit plus the two faces of every rib. 150 mm ribs at 600 mm c/c is 1 + 4 x 150/600 = 2.00 m2 of
        // formwork per m2 of plan, so the 4.0 x 6.0 = 24.00 m2 panel carries 24.00 x 2.00 = 48.00 m2. The bare 1.5
        // that stood here gave 36.00 and stated no basis; the soffit-only figure gave 24.00 and understated the pans.
        val waffle = design(SlabType.Waffle(250.0, 100.0, 150.0, 600.0, 4.0, 6.0, supports()))
        assertEquals(48.0, waffle.formworkArea, 1e-9)
        assertTrue(
            "the note has to show what the number includes: ${waffle.codeNotes}",
            waffle.codeNotes.any {
                it.contains("soffit plus the two faces of every rib") &&
                    it.contains("1 + 4 x 150/600 = 2.00 m2 per m2 of plan") &&
                    it.contains("48.00 m2")
            }
        )
    }

    @Test
    fun hordiFormworkIsTheSoffitPerMetreOfWidth() {
        val r = design(SlabType.Hordi(250.0, 100.0, 500.0, 400.0, 150.0, 6.0, supports()))
        assertEquals(6.0, r.formworkArea, 1e-9)
        assertEquals(0.78, r.concreteVolume, 1e-9)
        assertTrue(r.perMetreOfWidth)
        assertTrue(r.codeNotes.contains("Formwork: soffit per metre of width, span x 1 m. Pans and edge forms are not included"))
    }

    // ---------- item 5: the rib minimum steel is the slab clause, not a bare 0.15 per cent ----------

    @Test
    fun hordiMinimumSteelIsSixTwoOneTwoThreeItemOneOnAc() {
        // Short span and light load so the minimum governs rather than flexure. Ac for the rib = 100 x 250 = 25000 mm2.
        // fy 240 is mild steel, so item 1 asks 0.25 per cent of Ac = 62.5 mm2, and 0.6/fy = 0.0025 agrees with it.
        // The bare 0.15 per cent that stood here gave 37.5, which is 40 per cent of the clause.
        val mild = engine.designSlab(
            SlabType.Hordi(250.0, 100.0, 500.0, 400.0, 150.0, 1.0, supports()),
            25.0, 240.0, 1.0, 1.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
        )
        assertTrue("mild steel needs 62.5 mm2, the design asked ${mild.flexureResult.requiredReinforcement}",
            mild.flexureResult.requiredReinforcement >= 62.5 - 1e-6)

        // At fy 420 the class floor governs instead: 0.15 per cent of Ac = 0.0015 x 25,000 = 37.5 exactly, so the value
        // the old line produced is still right for that grade and the change only bites where 0.6/fy is the larger of
        // the two. The equality is exact: requiredReinforcement is the required area before any bar is chosen.
        val high = engine.designSlab(
            SlabType.Hordi(250.0, 100.0, 500.0, 400.0, 150.0, 1.0, supports()),
            25.0, 420.0, 1.0, 1.0, null, LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
        )
        assertEquals(37.5, high.flexureResult.requiredReinforcement, 1e-6)
        assertTrue("mild steel must ask for more than high grade on the same rib",
            mild.flexureResult.requiredReinforcement > high.flexureResult.requiredReinforcement)
    }

    // ---------- deflection is optional ----------

    @Test
    fun deflection_aSolidSlabPrintsNoInventedNumber() {
        // The fixed-ratio estimate (rho 0.005, 5 kN/m2, x3) is gone: with nothing declared the check does not run.
        assertNull(design(SlabType.Solid(200.0, 6.0, 6.0, supports())).deflectionCheck)
    }
}
