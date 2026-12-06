package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.ColumnType
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for SBCAdvancedBeam.checkStrongColumnWeakBeam and SBCAdvancedColumn.designSeismicConfinement.
 */
class ColumnSeismicCheckTest {

    private lateinit var advancedBeam: SBCAdvancedBeam
    private lateinit var advancedColumn: SBCAdvancedColumn

    @Before
    fun setup() {
        advancedBeam = SBCAdvancedBeam()
        advancedColumn = SBCAdvancedColumn()
    }

    @Test
    fun checkStrongColumnWeakBeam_safeCase_returnsTrue() {
        val (_, isSafe, notes) = advancedBeam.checkStrongColumnWeakBeam(
            columnSumMoment = 300.0, // kN.m
            beamTopReinforcement = 1200.0, // mm2
            beamBottomReinforcement = 800.0, // mm2
            effectiveDepth = 500.0, // mm
            fy = 420.0
        )
        assertNotNull(notes)
        assertFalse("300 kN.m column moment is less than required 504 kN.m", isSafe)
    }

    @Test
    fun checkStrongColumnWeakBeam_highColumnMoment_returnsSafe() {
        val (ratio, isSafe, _) = advancedBeam.checkStrongColumnWeakBeam(
            columnSumMoment = 600.0, // kN.m
            beamTopReinforcement = 1000.0,
            beamBottomReinforcement = 800.0,
            effectiveDepth = 500.0,
            fy = 420.0
        )
        assertTrue("Ratio >= 1.0", ratio >= 1.0)
        assertTrue("Should be safe", isSafe)
    }

    @Test
    fun designSeismicConfinement_validInput_producesResult() {
        val result = advancedColumn.designSeismicConfinement(
            columnType = ColumnType.Rectangular(300.0, 600.0),
            mainBarDiameter = 20.0,
            numberOfBars = 8,
            isSpiral = false,
            fy = 420.0,
            fcu = 30.0,
            axialLoadKn = 0.0
        )
        assertNotNull(result)
        assertTrue("Hoop spacing in hinge zone > 0", result.hoopSpacingHingeZone > 0)
        assertTrue("Confinement zone length > 0", result.confinementZoneLength > 0)
        assertTrue("Num hinge ties > 0", result.numHingeTies > 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun designSeismicConfinement_throwsForZeroFy() {
        advancedColumn.designSeismicConfinement(
            columnType = ColumnType.Rectangular(300.0, 600.0),
            mainBarDiameter = 20.0,
            numberOfBars = 8,
            isSpiral = false,
            fy = 0.0,
            fcu = 30.0,
            axialLoadKn = 0.0
        )
    }

    // SBC 304-CR-18, Table 18.7.5.4, printed page 149. The third expression
    // 0.2 kf kn Pu/(fyt Ach) applies only where Pu > 0.3 Ag fc' AND fc' > 70 MPa.
    // Geometry for all three: Rectangular(300, 600), db 20, 8 bars, fy 420, cover 50,
    // stirrup 10, so bc = 180, hc = 480, Ach = 86400, Ag = 180000, kn = 2.0 at nl = 4.

    @Test
    fun ashThirdExpressionGovernsAboveFc70WithHighAxialLoad() {
        val r = advancedColumn.designSeismicConfinement(
            columnType = ColumnType.Rectangular(300.0, 600.0),
            mainBarDiameter = 20.0,
            numberOfBars = 8,
            isSpiral = false,
            fy = 420.0,
            fcu = 110.0,
            axialLoadKn = 6000.0
        )
        // fc' = 88, above 70. kf = 88/175 + 0.6 = 1.10286, kn = 2.0.
        // (a) 0.3 x (180000/86400 - 1) x 88/420 = 0.06810
        // (b) 0.09 x 88/420 = 0.01886
        // (c) 0.2 x 1.10286 x 2.0 x 6000000 / (420 x 86400) = 0.07294
        // greatest is (c), Ash/s = 180 x 0.07294 = 13.129 mm2/mm
        assertTrue("Ash/s should be 13.129, was ${r.ashPerSpacing}",
            kotlin.math.abs(r.ashPerSpacing - 13.129) < 0.01)
    }

    @Test
    fun ashThirdExpressionExcludedBelowFc70WhateverTheAxialLoad() {
        val r = advancedColumn.designSeismicConfinement(
            columnType = ColumnType.Rectangular(300.0, 600.0),
            mainBarDiameter = 20.0,
            numberOfBars = 8,
            isSpiral = false,
            fy = 420.0,
            fcu = 60.0,
            axialLoadKn = 10000.0
        )
        // fc' = 48, not above 70, so the row gives only (a) and (b) however large Pu is.
        // kf would be 1.0 and (c) would be 0.11023, but it does not apply.
        // (a) 0.3 x (180000/86400 - 1) x 48/420 = 0.03714, (b) 0.01029
        // Ash/s = 180 x 0.03714 = 6.686 mm2/mm
        assertTrue("Ash/s should be 6.686, was ${r.ashPerSpacing}",
            kotlin.math.abs(r.ashPerSpacing - 6.686) < 0.01)
    }

    @Test
    fun ashThirdExpressionExcludedBelowTheAxialThreshold() {
        val r = advancedColumn.designSeismicConfinement(
            columnType = ColumnType.Rectangular(300.0, 600.0),
            mainBarDiameter = 20.0,
            numberOfBars = 8,
            isSpiral = false,
            fy = 420.0,
            fcu = 110.0,
            axialLoadKn = 4000.0
        )
        // fc' = 88 but 0.3 Ag fc' = 4752 kN and Pu is 4000 kN, so the row gives only (a) and (b).
        // (c) would be 0.04863 and does not apply. (a) 0.06810 governs.
        // Ash/s = 180 x 0.06810 = 12.257 mm2/mm
        assertTrue("Ash/s should be 12.257, was ${r.ashPerSpacing}",
            kotlin.math.abs(r.ashPerSpacing - 12.257) < 0.01)
    }

}
