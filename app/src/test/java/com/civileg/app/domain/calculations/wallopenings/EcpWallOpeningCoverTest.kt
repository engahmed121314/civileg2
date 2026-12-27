// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.exposure.Exposure
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cover check on the ECP lane of the wall opening page.
 *
 * ECP gives a wall its cover in Table 4-13, in the group the table prints for walls and solid slabs, keyed on the
 * exposure class of the tension surface (Table 4-11) and on fcu, with the footnote making it not less than the
 * largest bar. Clause 2-4-3-2-7 makes it not less than the values of Tables 2-21 to 2-23 as well; both are minimums,
 * so the larger governs. A cover below that is a FAIL, not a warning: a 15 mm cover on a wall is a detail that does
 * not meet the code, and a warning on a sheet reads as advice.
 */
class EcpWallOpeningCoverTest {

    private fun inputs(
        coverMm: Double,
        exposureClass: EcpExposureClass?,
        durability: EcpDurabilityRow?
    ) = WallOpeningDesign.Inputs(
        wallHeightMm = 4000.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 4000.0,
        openingHeightMm = 1500.0,
        openingFromBaseMm = 1600.0,
        wallLengthMm = 6000.0,
        fcu = 25.0,
        fy = 400.0,
        loadAboveOpeningKNm = 80.0,
        loadBasisConfirmed = true,
        openingOffsetFromLeftMm = null,
        coverMm = coverMm,
        ecpExposureClass = exposureClass,
        ecpDurabilityRow = durability
    )

    // Table 4-13, walls and solid slabs, fcu at or below 25 N/mm2, class 2: 25 mm. The durability row below it is
    // 20 mm, so the table governs and 25 mm is the minimum this wall has to meet.
    private val second = EcpExposureClass.SECOND
    private val veryDry = EcpDurabilityRow.CARBONATION_VERY_DRY

    @Test
    fun aCoverBelowTheTableMinimumFailsAndNamesTheFieldAndTheNumber() {
        val res = ECPWallOpening().design(inputs(coverMm = 15.0, exposureClass = second, durability = veryDry))
        assertEquals("15 mm on this wall is below the 25 mm Table 4-13 prints for it",
            WallOpeningDesign.Status.FAIL, res.status)
        val warning = res.warningsEn.orEmpty().firstOrNull { it.contains("25 mm") }
        assertTrue("no warning names the 25 mm minimum: ${res.warningsEn}", warning != null)
        assertTrue("the warning names the field: $warning", warning!!.startsWith("Cover:"))
        assertTrue("the warning states the entered cover: $warning", warning.contains("15"))
    }

    @Test
    fun aLegalCoverStillDesigns() {
        val res = ECPWallOpening().design(inputs(coverMm = 25.0, exposureClass = second, durability = veryDry))
        assertTrue("25 mm meets the 25 mm minimum, so the cover is not what decides this design: ${res.status}",
            res.status != WallOpeningDesign.Status.FAIL)
        assertTrue("the report carries the table and the row it read: ${res.calculationStepsEn}",
            res.calculationStepsEn.any { it.contains("Table 4-13") && it.contains("walls and solid slabs") })
    }

    @Test
    fun theDurabilityFloorGovernsWhereItIsLarger() {
        // Class 1 in the walls group at fcu 25 is 20 mm, and the humid row of Table 2-21 prints 35 mm: the floor is
        // larger, so 25 mm - legal against the table alone - is below the minimum this wall actually has.
        val res = ECPWallOpening().design(
            inputs(coverMm = 25.0, exposureClass = EcpExposureClass.FIRST, durability = EcpDurabilityRow.CARBONATION_HUMID)
        )
        assertEquals("the floor of clause 2-4-3-2-7 governs at 35 mm",
            WallOpeningDesign.Status.FAIL, res.status)
        assertTrue("the refusal names the 35 mm minimum: ${res.warningsEn}",
            res.warningsEn.orEmpty().any { it.contains("35 mm") })
    }

    @Test
    fun theSurfaceExposureCarriesTheClassWhereTable411NamesIt() {
        // INTERIOR is the class the print calls protected interior elements, so the page is not asked for the class
        // a second time: class 1 in the walls group at fcu 25 is 20 mm, the durability row below it is 20 mm, and a
        // 15 mm cover is below both.
        val withSurface = inputs(coverMm = 15.0, exposureClass = null, durability = veryDry)
            .copy(exposure = Exposure(SurfaceExposure.INTERIOR))
        val res = ECPWallOpening().design(withSurface)
        assertEquals("the class is read from the surface the caller already gave",
            WallOpeningDesign.Status.FAIL, res.status)
        assertTrue("the refusal names the 20 mm minimum: ${res.warningsEn}",
            res.warningsEn.orEmpty().any { it.contains("20 mm") })
    }

    @Test
    fun aGroundContactSurfaceRefusesBecauseThePrintSplitsItInTwo() {
        // The print puts a permanently buried, dry element in class 1 and one in damp that cannot be isolated in
        // class 2. "In contact with ground" names neither, so the page refuses and says which two rows it is
        // choosing between instead of inventing a class.
        val withSurface = inputs(coverMm = 25.0, exposureClass = null, durability = veryDry)
            .copy(exposure = Exposure(SurfaceExposure.IN_CONTACT_WITH_GROUND))
        val res = ECPWallOpening().design(withSurface)
        assertEquals("no class can be read from that surface, so the check does not pass",
            WallOpeningDesign.Status.NOT_ASSESSED, res.status)
        val warning = res.warningsEn.orEmpty().firstOrNull { it.contains("in contact with ground") }
        assertTrue("the refusal names the surface: ${res.warningsEn}", warning != null)
        assertTrue("the refusal says which classes the print separates: $warning",
            warning!!.contains("class 1") && warning.contains("class 2"))
    }

    @Test
    fun anExplicitClassIsUsedWhenTheSurfaceHasNone() {
        // The ground rows carry no class, so the page asks for it there: the chip is the answer, and it is read.
        val withSurface = inputs(coverMm = 15.0, exposureClass = second, durability = veryDry)
            .copy(exposure = Exposure(SurfaceExposure.CAST_AGAINST_GROUND))
        val res = ECPWallOpening().design(withSurface)
        assertEquals("the entered class governs over a surface that carries none",
            WallOpeningDesign.Status.FAIL, res.status)
        assertTrue("the refusal names the 25 mm minimum of class 2: ${res.warningsEn}",
            res.warningsEn.orEmpty().any { it.contains("25 mm") })
    }

    @Test
    fun noDurabilityRowRefusesTheCheckRatherThanReadingTable413Alone() {
        val res = ECPWallOpening().design(inputs(coverMm = 15.0, exposureClass = second, durability = null))
        assertEquals("the floor cannot be read without a row, so the check refuses",
            WallOpeningDesign.Status.NOT_ASSESSED, res.status)
        assertTrue("the refusal says the row is missing: ${res.warningsEn}",
            res.warningsEn.orEmpty().any { it.contains("2-21") })
    }
}
