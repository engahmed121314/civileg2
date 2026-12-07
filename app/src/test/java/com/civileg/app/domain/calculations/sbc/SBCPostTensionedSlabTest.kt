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
        fci: Double? = null,
        sup: SlabSupportConditions = supports()
    ) = SlabType.PostTensioned(h, lx, ly, tendon, pe, e, sup, aps, fpu, fci)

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
        // Mu = (1.2*6 + 1.6*3) * 6^2 / 8 = 54 kN.m/m
        assertTrue(r.codeNotes.any { it.contains("54.0") })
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
    fun missingTendonArea_namesTheClauseAndTheMissingInput_andDeflectionNamesItsOwnClause() {
        val r = design(slab(aps = null, fpu = null))
        val flexureMissing = r.flexureResult.missingInputWarnings.orEmpty()
        assertTrue(flexureMissing.any { it.contains("20.3.2.3") })
        // The clause, the condition it runs on, and the missing input - not a verdict word.
        assertTrue(flexureMissing.any { it.contains("Aps") && it.contains("fpu") && it.contains("does not run here") })
        assertTrue(flexureMissing.none { it.contains("NOT ASSESSED") })
        assertFalse(r.flexureResult.serviceabilityAssessed)
        assertFalse(r.deflectionCheck.message.startsWith("Deflection check exempt"))
        assertTrue(r.deflectionCheck.message.contains("24.2"))
        assertTrue(r.deflectionCheck.message.contains("does not run on this page"))
        assertTrue(r.deflectionCheck.message.contains("cracked section"))
        assertFalse(r.deflectionCheck.message.contains("NOT ASSESSED"))
        // 24.2 does not run on this page, so the check reports NOT_RUN and cannot read as a pass.
        assertEquals(CheckState.NOT_RUN, r.deflectionCheck.state)
        assertFalse(r.deflectionCheck.isSafe)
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
    fun withoutTransferStrength_theCompressionLimitsDoNotRun_andTheLineSaysWhy() {
        val r = design(slab(fci = null))
        val missing = r.flexureResult.missingInputWarnings.orEmpty()
        assertTrue("the line must name the table and the missing input: $missing",
            missing.any { it.contains("Table 24.5.4.1") && it.contains("f'ci") })
        assertFalse("no compression verdict may be issued without f'ci",
            r.flexureResult.failedCheckReasons.orEmpty().any { it.contains("compression") })
        assertTrue("the page must say the check does not run, in its own voice: $missing",
            missing.any { it.contains("does not run here") })
    }

    @Test
    fun withTransferStrength_theCompressionLimitsUseFci_notFc() {
        // Midspan top fibre compression under total load is 4.08 MPa at the defaults. 0.60 f'ci is 3.6 MPa at
        // f'ci = 6, so the check must fail there; at f'ci = 25 the limit is 15 MPa and it must pass. Applied to
        // f'c = 35 the limit would be 21 MPa and the failing case would pass, which is the defect this pins.
        val low = design(slab(fci = 6.0))
        assertTrue(low.flexureResult.failedCheckReasons.orEmpty().any { it.contains("0.60 f'ci") })
        assertFalse(low.flexureResult.isSafe)
        val normal = design(slab(fci = 25.0))
        assertFalse(normal.flexureResult.failedCheckReasons.orEmpty().any { it.contains("compression") })
    }

    @Test
    fun transferStrengthAboveThe28DayStrength_isFlagged() {
        val r = design(slab(fci = 45.0), fc = 35.0)
        assertTrue(r.flexureResult.warnings.orEmpty().any { it.contains("above f'c") })
    }

    @Test
    fun codeReference_isAci318_14Based_not318_24() {
        val r = design(slab())
        assertTrue(r.slabType.codeReference.contains("318-14"))
        assertFalse(r.slabType.codeReference.contains("318-24"))
    }
}
