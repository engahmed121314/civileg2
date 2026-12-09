package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ECP 203-2025 Table 4-1 and Eq 4-4, read through the one copy of the table in [ECP2025FlexureLimits]. */
class ECP2025FlexureTest {
    @Test fun tabulatedGradesMatchTable41() {
        assertEquals(0.186, ECP2025FlexureLimits.printedRowOrThrow(420.0).rMax, 1e-12)
        assertEquals(0.189, ECP2025FlexureLimits.printedRowOrThrow(400.0).rMax, 1e-12)
        assertEquals(0.214, ECP2025FlexureLimits.printedRowOrThrow(240.0).rMax, 1e-12)
        assertEquals(0.155, ECP2025FlexureLimits.printedRowOrThrow(700.0).rMax, 1e-12)
    }

    @Test fun untabulatedGradeIsRefusedRatherThanSteppedToTheNextRow() {
        // 360 sits between the 350 and 400 rows. It is not a printed grade, so it has no Rmax: it is refused, not
        // stepped to the 400 row, which is what this test used to pin as 0.189.
        val grade = ECP2025Flexure.rowFor(360.0)
        assertTrue(grade is ECP2025FlexureLimits.Grade.NotPrinted)
        assertNull(ECP2025FlexureLimits.printedRowOrNull(360.0))
        val message = (grade as ECP2025FlexureLimits.Grade.NotPrinted).message
        for (printed in listOf("240", "350", "400", "420", "500", "600", "700")) {
            assertTrue("the refusal names the printed grade $printed", message.contains(printed))
        }
    }

    @Test fun kLimitIsRmaxOverGammaC() {
        assertEquals(0.186 / 1.5, ECP2025Flexure.kLimit(ECP2025FlexureLimits.printedRowOrThrow(420.0)), 1e-12)
    }

    @Test fun leverArmCappedAt095d() {
        assertEquals(0.95 * 400.0, ECP2025Flexure.leverArm(0.001, 400.0), 1e-9)
        assertTrue(ECP2025Flexure.leverArm(0.12, 400.0) < 0.95 * 400.0)
    }

    @Test fun footingFlagsSectionAboveRmaxOverGammaC() {
        // K = Mu/(fcu b d^2) = 250e6/(25*1000*300^2) = 0.111 < 0.126 (fy 400): ok; 330 kN.m/m gives 0.147 > limit
        val f = ECPFooting()
        assertTrue(f.calculateFootingReinforcement(25.0, 400.0, 1500.0, 1500.0, 300.0, 250.0,
            com.civileg.app.domain.calculations.base.FootingDirection.SHORT).isSafe)
        assertTrue(!f.calculateFootingReinforcement(25.0, 400.0, 1500.0, 1500.0, 300.0, 330.0,
            com.civileg.app.domain.calculations.base.FootingDirection.SHORT).isSafe)
    }
}
