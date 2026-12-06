package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The defects QA read in ECPAdvancedSlab: the negative punching demand (item 1), the precast span direction and units
 * (item 2), and the fabricated formwork areas (item 4). Item 3 (PT friction) belongs to another lane and is not touched here.
 */
class ECPAdvancedSlabDefectsTest {
    private val engine = ECPAdvancedSlab()

    private fun supports(e: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED) = SlabSupportConditions(e, e, e, e)

    private fun design(slab: SlabType, fcu: Double = 30.0, dead: Double = 6.0, live: Double = 3.0) =
        engine.designSlab(slab, fcu, 420.0, dead, live, null, LoadCombination.DEAD_LIVE)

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
        // Waffle: the soffit area, without the old x1.5 uplift that had no basis.
        assertEquals(24.0, design(SlabType.Waffle(250.0, 100.0, 150.0, 600.0, 4.0, 6.0, supports())).formworkArea, 1e-9)
    }

    @Test
    fun hordiFormworkIsTheSoffitPerMetreOfWidth() {
        val r = design(SlabType.Hordi(250.0, 100.0, 500.0, 400.0, 150.0, 6.0, supports()))
        assertEquals(6.0, r.formworkArea, 1e-9)
        assertEquals(0.78, r.concreteVolume, 1e-9)
        assertTrue(r.perMetreOfWidth)
        assertTrue(r.codeNotes.contains("Formwork: soffit per metre of width, span x 1 m. Pans and edge forms are not included"))
    }

    // ---------- commit 14: deflection units ----------

    @Test
    fun deflection_spanIsInMetres_soDemandAndAllowableAreBothReal() {
        // 6.0 x 6.0 m solid slab, h = 200 mm, fcu = 30: a real 6 m span, not 0.006 m.
        val r = design(SlabType.Solid(200.0, 6.0, 6.0, supports()))
        val d = r.deflectionCheck
        // Allowable is span-derived (L/250), so it moves with the span: 6000 / 250 = 24 mm.
        assertEquals(24.0, d.allowableDeflection, 1e-6)
        // Demand: 5 w L^4 / (384 Ec Icr) with w = 5 N/mm on a 1 m strip, L = 6000 mm, Ec = 4400 sqrt(30) MPa.
        val ec = 4400.0 * Math.sqrt(30.0)
        val icr = 1000.0 * 200.0 * 200.0 * 200.0 / 12.0 * 0.5
        val hand = 5.0 * 5.0 * Math.pow(6000.0, 4.0) / (384.0 * ec * icr)
        assertEquals(hand, d.immediateDeflection, 1e-6)
        // Existing engine applies its unchanged (1 + 2.0) long-term multiplier.
        assertEquals(hand * 3.0, d.calculatedDeflection, 1e-6)
        assertEquals(31.509607356476174, d.calculatedDeflection, 1e-6)
        assertFalse(d.isSafe)
    }
}
