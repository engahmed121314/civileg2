package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unassessed is not a pass, a failing ratio must still fail, and the row carries the number. */
class HordiDeemedSeparationTest {
    @Test fun undeclaredInputsAreNotEvaluated() {
        val r = HordiDeemedToSatisfy.sbc(4000.0, 250.0, 420.0, SlabSupportCondition.UNSPECIFIED, DeflectionLoadingApplicability.UNDECLARED)
        assertFalse(r.evaluated)
    }
    @Test fun failingRatioStaysEvaluatedAndFailing() {
        val r = HordiDeemedToSatisfy.sbc(9000.0, 150.0, 420.0, SlabSupportCondition.SIMPLY_SUPPORTED, DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS)
        assertTrue(r.evaluated)
        assertFalse(r.safe)
    }

    @Test fun theRowLineCarriesTheRatioAndItsLimit() {
        // 9000 / 150 = 60.0 against the l/16 row, 9.3.1.1.1 factor 0.4 + 420/700 = 1.000, so limit 16.0
        val r = HordiDeemedToSatisfy.sbc(9000.0, 150.0, 420.0, SlabSupportCondition.SIMPLY_SUPPORTED, DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS)
        assertEquals("l/h = 60.0 vs 16.0 (Table 9.3.1.1)", r.checkLine)
        val a = HordiDeemedToSatisfy.aci(9000.0, 150.0, 420.0, SlabSupportCondition.SIMPLY_SUPPORTED, DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS)
        assertEquals("l/h = 60.0 vs 16.0 (Table 9.3.1.1)", a.checkLine)
    }

    @Test fun theEcpRowLineKeepsItsOwnSymbolAndTable() {
        // 4000 / 250 = 16.0 against Ln/t = 20 / (0.40 + 420/700) = 20.00, no T-section delta
        val r = HordiDeemedToSatisfy.ecp(4000.0, 250.0, 420.0, SlabSupportCondition.SIMPLY_SUPPORTED, DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS)
        assertEquals("Ln/t = 16.0 vs 20.00 (Table 4-10)", r.checkLine)
    }
}
