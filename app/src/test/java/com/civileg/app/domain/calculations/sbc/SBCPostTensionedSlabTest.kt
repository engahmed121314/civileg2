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
    ) = engine.designSlab(s, fc, 420.0, dead, live, null, combo, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15)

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
        // Mu = wu lx^2/8 with wu = 1.4*6 + 1.7*3 = 13.5 (SBC 304 Table 5.3.1 Eq 5.3.1b): 13.5*6^2/8 = 60.75
        // kN.m/m, and nothing is added to it: a dead load below the slab's own weight raises a warning, it is
        // not folded into the moment. The note prints one decimal, and the double that carries 60.75 lands a
        // hair under the tie (60.749999999999986), so the note prints 60.7 and not 60.8.
        val printedMu = r.codeNotes.first { it.contains(" vs Mu = ") }
            .substringAfter(" vs Mu = ").substringBefore(" kN.m/m").toDouble()
        assertEquals(60.7, printedMu, 0.0)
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
        val check = r.deflectionCheck ?: throw AssertionError("deflectionCheck was null: the not-calculated row must exist so its reason can be read")
        assertFalse("message was: ${check.message}", check.message.startsWith("Deflection check exempt"))
        assertFalse("calculated was ${check.calculated}", check.calculated)
        assertFalse("isSafe was ${check.isSafe} on a row whose message reads: ${check.message}", check.isSafe)
        assertTrue("message was: ${check.message}", check.message.contains("not calculated"))
        assertTrue("message was: ${check.message}", check.message.contains("7.3.2.1"))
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
}
