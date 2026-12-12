package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Positive side of the sheet-language guard for tanks. ECP tank warnings were Arabic only, so without
 * an English twin the export would have printed Arabic or nothing. fy 400 is not one of the tabulated
 * 240 / 350 / 420, so the rectangular wall must warn that its reinforcement is indicative.
 */
class TankWarningExportTest {

    // The ECP tank needs both cover conditions. A water tank is class 3 of Table 4-11 by the print's own item, and a full
    // tank sits in the near-continuous wetting row of Table 2-21, so this is the case every hand check below was run on.
    private val ECP_TEST_COVER = com.civileg.app.domain.calculations.base.TankCoverInputs(
        com.civileg.app.domain.calculations.base.TankExposureClass.THREE,
        com.civileg.app.domain.calculations.base.TankEnvironment.NEAR_CONTINUOUS_WETTING
    )

    @Test
    fun ecpTankExportsItsWarningsInEnglish() {
        val res = ECPTank().calculateTank(
            5000.0, 5000.0, 3000.0, 2700.0, 30.0, 400.0, TankType.RECTANGULAR_GROUND, ECP_TEST_COVER
        )
        assertTrue("the worked case must warn at all, or this test proves nothing", res.warnings.isNotEmpty())
        assertEquals("one English string per warning", res.warnings.size, res.warningsEn.orEmpty().size)

        val exported = exportWarnings(res.warnings, res.warningsEn)
        assertEquals("the export keeps every warning", res.warnings.size, exported.size)
        assertTrue(
            "expected the beta_cr table warning in $exported",
            exported.any { it.startsWith("fy = 400 is not in the beta_cr tables") }
        )
        assertFalse(
            "no exported warning may carry Arabic characters: $exported",
            exported.any { w -> w.any { it.code in 0x0600..0x06FF } }
        )
        assertFalse("the sheet is plain ASCII: $exported", exported.any { w -> w.any { it.code > 127 } })
    }
}
