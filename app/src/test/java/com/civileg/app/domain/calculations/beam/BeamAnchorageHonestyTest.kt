package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.BeamDesignEnginePart2
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The development/lap step has no verified primary-clause basis yet. These tests pin what the code is
 * allowed to claim, not that the numbers are correct for any code edition.
 */
class BeamAnchorageHonestyTest {

    @Test
    fun developmentStepNamesEditionAndDoesNotInventProvidedAnchorage() {
        for (code in DesignCode.values()) {
            val r = BeamDesignEnginePart2.checkDevelopmentLength(
                fcu = 30.0, fy = 400.0, dia = 16, code = code, span = 6.0, d = 500.0
            )
            assertEquals("provided anchorage must not be a span/3 stand-in ($code)", 0.0, r.provided, 0.0)
            assertTrue("step must say anchorage is not evaluated ($code): ${r.step.title}", r.step.title.contains("not evaluated"))
            assertEquals(com.civileg.app.domain.entities.StepStatus.WARNING, r.step.status)
            if (code == DesignCode.ECP) {
                // The requirement pinned here is that the step names the edition. The engine targets ECP 203-2025, so that
                // is the name it must carry; the label was "ECP 203-2020" before the edition label was unified.
                assertTrue("ECP step must name the ECP 203-2025 edition: ${r.step.codeReference}", r.step.codeReference.contains("ECP 203-2025"))
                assertTrue("ECP required length is at least the 300 mm minimum", r.required >= 300.0)
            } else {
                assertEquals("not computed without a resolved fc' basis ($code)", 0.0, r.required, 0.0)
                assertTrue(r.step.codeReference.contains("not computed"))
            }
        }
    }
}
