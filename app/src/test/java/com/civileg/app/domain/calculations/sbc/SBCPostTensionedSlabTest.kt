package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The post-tensioned kind must compute the entered slab from 20.3.2.3 / 24.5, not return a 5.0 x 5.0 m flat plate with a 400 mm column. */
class SBCPostTensionedSlabTest {
    private val engine = SBCAdvancedSlab()

    private fun supports(e: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED) = SlabSupportConditions(e, e, e, e)

    private fun slab(
        h: Double = 200.0,
        lx: Double = 6.0,
        ly: Double = 8.0,
        pe: Double = 800.0,
        e: Double = 50.0,
        tendon: TendonType = TendonType.BONDED,
        aps: Double? = 700.0,
        fpu: Double? = 1860.0,
        sup: SlabSupportConditions = supports()
    ) = SlabType.PostTensioned(h, lx, ly, tendon, pe, e, sup, aps, fpu)

    private fun design(
        s: SlabType.PostTensioned,
        fc: Double = 35.0,
        dead: Double = 6.0,
        live: Double = 3.0,
        combo: LoadCombination = LoadCombination.DEAD_LIVE
    ) = engine.designSlab(s, fc, 420.0, dead, live, null, combo, false, 1.15)

    private fun refusal(block: () -> Unit): String {
        try {
            block()
        } catch (e: IllegalArgumentException) {
            return e.message ?: ""
        }
        throw AssertionError("expected an IllegalArgumentException, none thrown")
    }

    @Test
    fun computesTheEnteredSlab_andIsNotTheFlatPlateFallback() {
        val r = design(slab())
        assertEquals(200.0, (r.slabType as SlabType.PostTensioned).thickness, 1e-9)
        // Mu = (1.4*6 + 1.7*3) * 6^2 / 8 = 60.75 kN.m/m (SBC 304 Table 5.3.1 Eq 5.3.1b), printed to one decimal.
        // The demand and the number together: a note carrying 60.8 for some other quantity does not satisfy this.
        assertTrue(r.codeNotes.any { it.contains("vs Mu = 60.8 kN.m/m") })
        assertNotNull(r.postTensionCalculations)
        assertTrue(r.postTensionCalculations!!.equivalentLoad > 0.0)
        assertEquals(6.0 * 8.0, r.formworkArea, 1e-9)
    }

    @Test
    fun spanSensitivity_longerSpanChangesTheAnswer() {
        val short = design(slab(lx = 6.0))
        val long = design(slab(lx = 8.0))
        assertTrue(long.shearCheck.appliedShear > short.shearCheck.appliedShear)
        assertTrue(long.postTensionCalculations!!.camber > short.postTensionCalculations!!.camber)
    }

    @Test
    fun inputChange_prestressForceMovesTheServiceCheck() {
        val low = design(slab(pe = 200.0))
        val high = design(slab(pe = 1200.0))
        assertTrue(low.flexureResult.failedCheckReasons.orEmpty().any { it.contains("bottom fibre tension") })
        assertFalse(high.flexureResult.failedCheckReasons.orEmpty().any { it.contains("bottom fibre tension") })
        assertFalse(low.flexureResult.isSafe)
        assertTrue(low.postTensionCalculations!!.equivalentLoad < high.postTensionCalculations!!.equivalentLoad)
    }

    @Test
    fun minimumAveragePrestress_isEnforced() {
        val r = design(slab(pe = 30.0))
        assertTrue(r.flexureResult.failedCheckReasons.orEmpty().any { it.contains("0.9 MPa") })
        assertFalse(r.flexureResult.isSafe)
    }

    @Test
    fun eccentricityBeyondTheSection_failsWithNamedReason() {
        val r = design(slab(e = 120.0))
        assertTrue(r.flexureResult.failedCheckReasons.orEmpty().any { it.contains("does not fit") })
        assertFalse(r.flexureResult.isSafe)
    }

    @Test
    fun missingTendonArea_leavesUltimateFlexureNotAssessed_andDeflectionIncomplete() {
        val r = design(slab(aps = null, fpu = null))
        assertTrue(r.flexureResult.warningsEn.orEmpty().any { it.contains("20.3.2.3") })
        assertTrue(r.flexureResult.warningsEn.orEmpty().any { it.contains("NOT ASSESSED") })
        assertFalse(r.flexureResult.serviceabilityAssessed)
        assertFalse(r.deflectionCheck.message.startsWith("Deflection check exempt"))
        assertTrue(r.deflectionCheck.message.contains("NOT ASSESSED"))
    }

    @Test
    fun continuousEdges_areRefusedNotApproximated() {
        val msg = refusal { design(slab(sup = supports(EdgeCondition.CONTINUOUS))) }
        assertTrue(msg.contains("8.6.2.4"))
    }

    @Test
    fun externalTendons_areRefused() {
        val msg = refusal { design(slab(tendon = TendonType.EXTERNAL)) }
        assertTrue(msg.contains("external"))
    }

    @Test
    fun bondedAndUnbonded_useDifferentFpsClauses() {
        val bonded = design(slab(tendon = TendonType.BONDED))
        val unbonded = design(slab(tendon = TendonType.UNBONDED))
        assertTrue(bonded.flexureResult.codeNotes.any { it.contains("20.3.2.3.1") })
        assertTrue(unbonded.flexureResult.codeNotes.any { it.contains("20.3.2.3.2") })
        assertTrue(unbonded.flexureResult.codeNotes.any { it.contains("24.4.3.2") })
        assertTrue(bonded.flexureResult.codeNotes != unbonded.flexureResult.codeNotes)
    }

    @Test
    fun undersizedTendon_failsUltimateFlexureWithNamedReason() {
        val r = design(slab(aps = 150.0, fpu = 1860.0, pe = 300.0))
        assertTrue(r.flexureResult.failedCheckReasons.orEmpty().any { it.contains("Ultimate flexure") })
        assertFalse(r.flexureResult.isSafe)
    }

    @Test
    fun codeReference_isAci318_14Based_not318_24() {
        val r = design(slab())
        assertTrue(r.slabType.codeReference.contains("318-14"))
        assertFalse(r.slabType.codeReference.contains("318-24"))
    }

    /**
     * The PT card says which load pair its numbers came from, and the pair is the one the engine actually applied:
     * SBC 304 Table 5.3.1 gives 1.4D + 1.7L, not the ACI 1.2D + 1.6L the other codes use.
     */
    @Test
    fun thePostTensionedResultCarriesThePairItUsed() {
        val result = design(slab())
        val pt = result.postTensionCalculations
        assertNotNull(pt)
        assertEquals(1.40, pt!!.deadFactor!!, 1e-9)
        assertEquals(1.70, pt.liveFactor!!, 1e-9)
    }

    /** A dead-only combination has no live factor, and the result says zero rather than a live factor nobody applied. */
    @Test
    fun aDeadOnlyCombinationCarriesNoLiveFactor() {
        val result = design(slab(), combo = LoadCombination.DEAD_ONLY)
        val pt = result.postTensionCalculations
        assertNotNull(pt)
        assertEquals(1.40, pt!!.deadFactor!!, 1e-9)
        assertEquals(0.0, pt.liveFactor!!, 1e-9)
    }
}
