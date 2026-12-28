package com.civileg.app.domain.calculations.ecp

// The effective-depth assertions read the placed bar off the result and halve it. maxOf over longBottomBarDia,
// longTopBarDia and transBottomBarDia is the deepest placed bar only while those three are the only places this
// engine places a bar; a fourth row (a side-face or a hook-leg bar) makes the maxOf the wrong rule, not a stale
// number, so grow the maxOf with the row rather than re-pinning a literal here.

import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.CombinedTopBar
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        col2B = 400.0, col2T = 500.0,
        code = DesignCode.ECP, p2 = 1800.0, distance = 4000.0,
        coverMm = coverMm, ecpCover = ecpCover,
        // The combined path refuses a design with no service load; the ECP averaged factor is 1.5.
        serviceLoad1Kn = 1500.0 / 1.5, serviceLoad2Kn = 1800.0 / 1.5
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
    fun aTypedCoverAtOrAboveTheMinimumIsUsedAsGivenAndNamesItself() {
        // The class and the humid row give 35 mm. 60 is his own number and above that minimum, so it stands as typed.
        val r = combined(coverMm = 60.0, ecpCover = humid)
        assertEquals(60.0, r.coverMm, 0.0)
        assertNull("no table gave this cover, so none is named", r.coverTable)
        assertTrue("and the row says where it came from: ${r.coverRow}", r.coverRow!!.contains("entered"))
    }

    @Test
    fun aTypedCoverBelowTheMinimumIsRefusedByName() {
        // 20 mm typed against a class and row that give 35: refused, and the sentence names the table and the number.
        // It is not raised to 35 either - a design on a number he did not enter is the defect this row is about.
        // The refusal is a result, not a throw: it is what the card prints, and nothing is designed behind it.
        val r = combined(coverMm = 20.0, ecpCover = humid)
        val m = r.refusalEn.orEmpty()
        assertTrue("the refusal is on the result: $m", m.isNotEmpty())
        assertTrue("names the table: $m", m.contains("Table 2-21"))
        assertTrue("names the minimum: $m", m.contains("35"))
        assertTrue("names what was entered: $m", m.contains("20"))
        assertEquals("nothing is designed behind a refusal", 0.0, r.width, 0.0)
        assertFalse(r.isSafe)
    }

    @Test
    fun noCoverInputIsRefusedRatherThanSeventyFive() {
        val r = combined()
        val m = r.refusalEn.orEmpty()
        assertTrue("the refusal is on the result: $m", m.isNotEmpty())
        assertTrue("names the exposure class: $m", m.contains("exposure class"))
        assertTrue("and the environment row: $m", m.contains("environment row"))
        assertEquals("nothing is designed behind a refusal", 0.0, r.length, 0.0)
    }

    @Test
    fun theCombinedEngineItselfRefusesToDesignWithoutACover() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            ECPCombinedFooting().design(
                1500.0, 1500.0, 700.0, 700.0, 700.0, 700.0, 4000.0, 200.0, 500.0, 25.0, 360.0
            , p1Service = (1500.0) / 1.5, p2Service = (1500.0) / 1.5)
        }
        assertTrue("names the cover: ${e.message}", e.message!!.contains("cover", ignoreCase = true))
    }

    @Test
    fun thePrintIsFlooredAtTheLargestBarTheCombinedSelectorCanChoose() {
        // Class 1 at fcu 30 is 20 mm and the very dry row is 20 mm, but the selector can pick a 25 mm bar, and
        // Table 4-13's footnote makes the cover not less than that diameter. The floor is the selector's largest, not
        // the 16 mm the page happens to pass as its preferred diameter.
        val r = combined(ecpCover = EcpColumnInputs(EcpExposureClass.FIRST, 30.0, EcpDurabilityRow.CARBONATION_VERY_DRY))
        assertEquals(ECPCombinedFooting.LARGEST_BAR_MM, r.coverMm, 0.0)
        assertEquals("Table 4-13", r.coverTable)
        assertTrue(
            "the row says the floor was applied: ${r.coverRow}",
            r.coverRow.orEmpty().contains("raised to the largest bar diameter")
        )
    }

    @Test
    fun theBarFloorGovernsEvenWhenTheTableWouldAllowLess() {
        // Class 1 at fcu 30 gives 20 mm and the very dry row gives 20 mm, but the selector can pick a 25 mm bar, so
        // the minimum this footing needs is 25. A typed 20 is refused by name against that 25, which is the floor
        // reaching the comparison rather than only the record.
        val r = combined(
            coverMm = 20.0,
            ecpCover = EcpColumnInputs(EcpExposureClass.FIRST, 30.0, EcpDurabilityRow.CARBONATION_VERY_DRY)
        )
        val m = r.refusalEn.orEmpty()
        assertTrue("the refusal is on the result: $m", m.isNotEmpty())
        assertTrue("names the bar floor as the minimum: $m", m.contains("25"))
        assertTrue("names the table: $m", m.contains("Table 4-13"))
    }

    @Test
    fun theEffectiveDepthIsTheThicknessLessTheCoverAndHalfABar() {
        // The depth is measured from the cover the engine runs on, not from a constant of its own.
        val cover = 40.0
        val r = ECPCombinedFooting().apply { coverMm = cover }.design(
            1500.0, 1800.0, 400.0, 500.0, 400.0, 500.0, 4000.0, 200.0, 600.0, 30.0, 360.0
        , p1Service = (1500.0) / 1.5, p2Service = (1800.0) / 1.5)
        // Half a bar, read off the result: whichever of the placed bars is deepest is the one that sets the depth.
        val placed = maxOf(r.longBottomBarDia, r.longTopBarDia, r.transBottomBarDia)
        assertEquals(r.footingThickness - cover - placed / 2.0, r.effectiveDepth, 1e-9)
    }

    @Test
    fun thePricedBottomBarLengthIsThePlanLengthLessTwiceTheRecordCover() {
        // The schedule prices the record's length, and that length is the plan dimension less two covers of the
        // record's own cover: the cover has to reach the priced bar, not stop at the drawing.
        val sixty = combined(coverMm = 60.0)
        assertEquals(
            "the priced length is the record's length less its own cover twice",
            CombinedTopBar.straightMm(sixty.length, sixty.coverMm), sixty.bottomBarDesignLengthXMm, 1e-6
        )
        val forty = combined(coverMm = 40.0)
        assertEquals(
            "the priced length follows the record's cover on the second design too",
            CombinedTopBar.straightMm(forty.length, forty.coverMm), forty.bottomBarDesignLengthXMm, 1e-6
        )
        assertTrue(
            "a 20 mm cover difference has to reach the priced length",
            kotlin.math.abs(forty.bottomBarDesignLengthXMm - sixty.bottomBarDesignLengthXMm) > 1.0
        )
    }
}
