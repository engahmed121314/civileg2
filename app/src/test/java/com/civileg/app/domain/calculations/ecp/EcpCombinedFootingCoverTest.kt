package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A combined footing reads its cover the way a single footing does: from Table 4-13 and the clause 2-4-3-2-7 floor of
 * Tables 2-21 to 2-23, through the same function, with the governing table named on the result.
 *
 * It carried a constant before: ECPCombinedFooting.MIN_COVER = 75, which is SBC 304-CR-18's cast-against-ground value
 * under an ECP design. Every effective depth, bar spacing and bar length in the combined engine was measured from it.
 */
class EcpCombinedFootingCoverTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun combined(coverMm: Double? = null, ecpCover: EcpColumnInputs? = null) = engine.calculateFooting(
        type = CalculatorEngine.FootingType.COMBINED,
        p = 1500.0, ps = null, fcu = 30.0, fy = 360.0, soil = 200.0, colB = 400.0, colT = 500.0,
        code = DesignCode.ECP, p2 = 1800.0, distance = 4000.0,
        coverMm = coverMm, ecpCover = ecpCover
    )

    private val humid = EcpColumnInputs(EcpExposureClass.THIRD, 30.0, EcpDurabilityRow.CARBONATION_HUMID)

    @Test
    fun theClassAndTheRowNameTheTableThatGoverned() {
        // Class 3 at fcu 30 is 30 mm in Table 4-13; the continuously humid row of Table 2-21 is 35 mm, so the row governs.
        val r = combined(ecpCover = humid)
        assertEquals(35.0, r.coverMm, 0.0)
        assertEquals("Table 2-21", r.coverTable)
        assertTrue("the row is named: ${r.coverRow}", r.coverRow!!.contains("35"))
    }

    @Test
    fun aTypedCoverIsUsedAsGivenAndNamesItself() {
        val r = combined(coverMm = 60.0)
        assertEquals(60.0, r.coverMm, 0.0)
        assertNull("no table gave this cover, so none is named", r.coverTable)
        assertTrue("and the row says where it came from: ${r.coverRow}", r.coverRow!!.contains("entered"))
    }

    @Test
    fun noCoverInputIsRefusedRatherThanSeventyFive() {
        val e = assertThrows(IllegalArgumentException::class.java) { combined() }
        assertTrue("names the exposure class: ${e.message}", e.message!!.contains("exposure class"))
        assertTrue("and the environment row: ${e.message}", e.message!!.contains("environment row"))
    }

    @Test
    fun theCombinedEngineItselfRefusesToDesignWithoutACover() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            ECPCombinedFooting().design(
                1500.0, 1500.0, 700.0, 700.0, 700.0, 700.0, 4000.0, 200.0, 500.0, 25.0, 360.0
            )
        }
        assertTrue("names the cover: ${e.message}", e.message!!.contains("cover", ignoreCase = true))
    }
}
