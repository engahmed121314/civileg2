package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.exposure.ExposureChoice
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An SBC or ACI footing's cover is the row of Table 20.6.1.3.1 the exposure answer selects, and the design says which row
 * it read.
 *
 * Before this, both codes gave every footing one constant, 75 mm, from FootingCover, and said nothing about where it came
 * from: a pad cast on a blinding layer was designed 35 mm thicker than the table gives it, and because the cover is the
 * effective depth that number moved the one-way shear, the punching check and the flexural steel together.
 *
 * The six cases below are the whole rule. The last one is the one the member parameter exists for: Table 20.6.1.3.1's
 * not-exposed block names slabs, joists, walls, beams, columns, pedestals and tension ties and names no footing, so a
 * footing under it keeps the 40 mm and says on its own row that it was read on the beam, column, pedestal and tension tie
 * line. Without that case a later change could quietly hand a footing the column's row again.
 *
 * The bar is the one the isolated path assumes before it has picked one, 16 mm, so the exposed row is the Dia 16 band.
 */
class SbcAciFootingCoverFromExposureTest {

    private fun design(
        code: DesignCode = DesignCode.SBC,
        exposure: ExposureChoice? = null,
        coverMm: Double? = null
    ) = testCalculatorEngine().calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = 1200.0, ps = 900.0, fcu = 30.0, fy = 400.0, soil = 200.0,
        colB = 400.0, colT = 600.0, code = code,
        coverMm = coverMm,
        exposure = exposure
    )

    @Test
    fun `no answer and no typed number uses the named fallback, not a table row`() {
        val r = design()
        assertNull("nothing refused a design that asks nothing", r.refusalEn)
        assertEquals("the fallback is the cast-against value the app used before", 75.0, r.coverMm, 0.0)
        assertNull("no table gave this cover, so none is named", r.coverTable)
        val row = r.coverRow.orEmpty()
        assertTrue("the row says no answer was taken: $row", row.contains("no exposure answer was taken"))
        assertTrue("and that it is the app's fallback, not a row: $row", row.contains("app's fallback cover for the code"))
        assertTrue("and it names the table it is not: $row", row.contains("Table 20.6.1.3.1"))
    }

    @Test
    fun `cast against ground is 75 and the table's own row`() {
        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val r = design(code = code, exposure = ExposureChoice.CAST_AGAINST_SOIL)
            assertEquals("$code cast against ground", 75.0, r.coverMm, 0.0)
            assertEquals("$code names the table", "Table 20.6.1.3.1", r.coverTable)
            assertTrue(
                "$code names the row: ${r.coverRow}",
                r.coverRow.orEmpty().contains("cast against and permanently in contact with ground")
            )
        }
    }

    @Test
    fun `exposed with a 16 mm bar is 40 and the row names the bar band`() {
        val r = design(exposure = ExposureChoice.EXTERIOR_WEATHER)
        assertEquals(40.0, r.coverMm, 0.0)
        assertEquals("Table 20.6.1.3.1", r.coverTable)
        val row = r.coverRow.orEmpty()
        assertTrue("the row is the exposed one: $row", row.contains("exposed to weather or in contact with ground"))
        assertTrue("and it names the Dia 16 band: $row", row.contains("Dia 16"))
        assertTrue("and the smaller bars it covers: $row", row.contains("smaller"))
    }

    @Test
    fun `a typed cover below the row is refused by name, not accepted`() {
        val r = design(exposure = ExposureChoice.EXTERIOR_WEATHER, coverMm = 35.0)
        assertNotNull("a cover below the floor is a refusal, not a design with a warning", r.refusalEn)
        val sentence = r.refusalEn.orEmpty()
        assertTrue("it says what was entered: $sentence", sentence.contains("35"))
        assertTrue("it names the table: $sentence", sentence.contains("Table 20.6.1.3.1"))
        assertTrue("it names the row: $sentence", sentence.contains("exposed to weather or in contact with ground"))
        assertTrue("it states the value the row gives: $sentence", sentence.contains("40 mm"))
        assertTrue("it carries the Arabic twin", !r.refusalAr.isNullOrBlank())
        assertEquals("a refusal carries no design", 0.0, r.width, 0.0)
    }

    @Test
    fun `a typed cover above the row stands, and the row says it was entered`() {
        val r = design(exposure = ExposureChoice.EXTERIOR_WEATHER, coverMm = 50.0)
        assertNull("50 is above the 40 the row gives, so nothing is refused", r.refusalEn)
        assertEquals("the entered number is the cover the design ran on", 50.0, r.coverMm, 0.0)
        assertNull("no table gave this cover, so none is named", r.coverTable)
        assertEquals(
            "the cover entered on the page, not read from a table",
            r.coverRow
        )
    }

    @Test
    fun `interior dry keeps 40 and says the block names no footing`() {
        val r = design(exposure = ExposureChoice.INTERIOR_DRY)
        assertEquals("the not-exposed block's value", 40.0, r.coverMm, 0.0)
        assertEquals("Table 20.6.1.3.1", r.coverTable)
        val row = r.coverRow.orEmpty()
        assertTrue("the row says the block names no footing: $row", row.contains("names no footing"))
        assertTrue(
            "and that it reads the member line, not the footing: $row",
            row.contains("beam, column, pedestal and tension tie line")
        )
    }
}
