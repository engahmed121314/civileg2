package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.TankType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 anchorage and lap lengths, hand-derived from the print.
 *
 * Sources, all read from the ECP 203-2025 scan (6th update):
 *   Eq [4-66]: Ld = (alpha beta eta / (4 fbu)) (fy / gammaS) phi
 *   Eq [4-67]: fbu = 0.30 sqrt(fcu / gammaC)
 *   Clause 4-2-5-1 (ج): deformed-bar floor 40 phi and 300 mm
 *   Table (4-7): alpha = 1.00 for a straight end
 *   Table (4-8): beta = 0.75 deformed in tension
 *   Clause 4-2-5-1 (ب): eta = 1.30 horizontal bars with more than 300 mm of concrete below
 *   Clause 4-2-5-4-1 (ب) and (ج): lap = Ld, or 1.3 Ld
 *
 * Hand arithmetic at fcu 30, fy 420, deformed, straight end, gammaC 1.5, gammaS 1.15:
 *   fbu = 0.30 x sqrt(30 / 1.5) = 0.30 x sqrt(20) = 0.30 x 4.472136 = 1.341641 N/mm2
 *   4 fbu = 5.366563
 *   fy / gammaS = 420 / 1.15 = 365.217391
 *   phi 12, eta 1.00: 0.75 / 5.366563 x 365.217391 x 12 = 0.139754 x 365.217391 x 12 = 51.041 x 12 = 612.49 mm
 *   phi 12, eta 1.30: 612.49 x 1.30 = 796.24 mm
 *   phi 10, eta 1.30: 0.975 / 5.366563 x 365.217391 x 10 = 0.181679 x 365.217391 x 10 = 66.352 x 10 = 663.52 mm
 * Floor check at fcu 60, eta 1.00: fbu = 0.30 x sqrt(40) = 1.897367; 0.75 / 7.589467 x 365.217391 = 36.091 per mm
 *   phi 10: 360.91 mm -> the 40 phi = 400 mm floor governs
 *   phi 6:  216.55 mm -> the 300 mm floor governs
 */
class EcpTankBondLengthTest {

    private val fcu = 30.0
    private val fy = 420.0

    @Test
    fun bondStressIsTheClauseFormula() {
        // Eq [4-67]: 0.30 x sqrt(30 / 1.5) = 1.341641
        assertEquals(1.341641, EcpTankBondLength.bondStress(fcu), 1e-5)
    }

    @Test
    fun verticalBarDevelopmentLength() {
        // Eq [4-66], phi 12, eta 1.00 (a bar standing in the wall lift)
        assertEquals(612.49, EcpTankBondLength.developmentLengthMm(12.0, fcu, fy, eta = EcpTankBondLength.ETA_OTHER), 0.5)
    }

    @Test
    fun horizontalBarDevelopmentLengthCarriesEta() {
        // Eq [4-66] with eta 1.30 (clause 4-2-5-1 (ب)): 612.49 x 1.30 = 796.24
        assertEquals(796.24, EcpTankBondLength.developmentLengthMm(12.0, fcu, fy, eta = EcpTankBondLength.ETA_HORIZONTAL), 0.5)
        // phi 10 scales the same length: 66.352 x 10 = 663.52
        assertEquals(663.52, EcpTankBondLength.developmentLengthMm(10.0, fcu, fy, eta = EcpTankBondLength.ETA_HORIZONTAL), 0.5)
    }

    @Test
    fun theFortyDiameterFloorGovernsAtHighStrength() {
        // 36.091 x 10 = 360.91 mm is below 40 phi = 400 mm, so the clause floor is what the engine returns
        assertEquals(400.0, EcpTankBondLength.developmentLengthMm(10.0, 60.0, fy), 1e-9)
    }

    @Test
    fun theThreeHundredMillimetreFloorGovernsForASmallBar() {
        // 36.091 x 6 = 216.55 mm is below both 40 phi = 240 and 300, so 300 mm is the floor
        assertEquals(300.0, EcpTankBondLength.developmentLengthMm(6.0, 60.0, fy), 1e-9)
    }

    @Test
    fun aSpliceAtOneSectionTakesOnePointThreeLd() {
        // clause 4-2-5-4-1 (ج): 612.49 x 1.3 = 796.24
        assertEquals(796.24, EcpTankBondLength.lapLengthMm(612.49, 706.9, 589.0, 1.0), 0.5)
    }

    @Test
    fun aHalfSpliceOnDoubleSteelTakesPlainLdOnlyWhenTheSpacingConditionIsShown() {
        // clause 4-2-5-4-1 (ب): 1200 >= 2 x 589, 50 percent spliced, and the centre spacing at 1.3 Ld = 796.24 mm or
        // more. All three together are item (b), and the lap is Ld itself.
        assertEquals(612.49, EcpTankBondLength.lapLengthMm(612.49, 1200.0, 589.0, 0.5, centreSpacingMm = 800.0), 0.5)
        // the same steel with the bars closer than 1.3 Ld is not item (b) however lightly stressed the section is:
        // item (c)'s length, 1.3 Ld
        assertEquals(796.24, EcpTankBondLength.lapLengthMm(612.49, 1200.0, 589.0, 0.5, centreSpacingMm = 700.0), 0.5)
        // and with no spacing stated at all the condition is not established, which is not the same as met
        assertEquals(796.24, EcpTankBondLength.lapLengthMm(612.49, 1200.0, 589.0, 0.5), 0.5)
        // 60 percent spliced fails item (c)'s fraction, but item (b) carries only the spacing condition, so a splice
        // that qualifies under (b) takes Ld whatever fraction of the section it is: 612.49, not 1.3 Ld
        assertEquals(612.49, EcpTankBondLength.lapLengthMm(612.49, 1200.0, 589.0, 0.6, centreSpacingMm = 800.0), 0.5)
    }

    @Test
    fun theRectangularTankCarriesItsLengths() {
        // The hand case of ECPTankHandCheckTest: L = B = 5 m, H = 3.0 m, hW = 2.7 m, fcu 30, fy 420.
        val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, fcu, fy, TankType.RECTANGULAR_GROUND)
        assertTrue(r.bondLengths.isRecorded)
        assertEquals(612.49, r.bondLengths.wallVerticalDevelopmentMm, 0.5)
        assertEquals(796.24, r.bondLengths.wallVerticalLapMm, 1.0)
        assertEquals(663.52, r.bondLengths.wallHorizontalDevelopmentMm, 0.5)
        assertEquals(862.58, r.bondLengths.wallHorizontalLapMm, 1.0)
        assertEquals(796.24, r.bondLengths.baseDevelopmentMm, 0.5)
        assertEquals(1035.11, r.bondLengths.baseLapMm, 1.0)
    }

    @Test
    fun theSheetPrintsTheLengthsItComputed() {
        val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, fcu, fy, TankType.RECTANGULAR_GROUND)
        val line = r.codeRefs.firstOrNull { it.startsWith("DEVELOPMENT AND LAP") }
        assertTrue("the sheet must carry the anchorage and lap line", line != null)
        assertTrue(line!!.contains("ECP 203 EQ 4-66"))
        assertTrue(line.contains("612"))
        assertTrue(line.contains("1035"))
    }

    @Test
    fun theCircularTankCarriesItsHoopLengths() {
        // L = B = 5 m, so the radius is 2.5 m, H = 3.0 m, hW = 2.7 m, fcu 30, fy 420. The circular engine takes the
        // wall to max(H/12, 200) = 250 mm and the base to max(B/10, floor) = 500 mm, chooses a phi 10 hoop and
        // vertical bar and a phi 14 base bar. Hand arithmetic at 51.041 mm per mm of bar (eta 1.00) and 66.353 mm per
        // mm (eta 1.30):
        //   vertical phi 10, eta 1.00: 51.041 x 10 = 510.41; lap 1.3 x = 663.53
        //   hoop phi 10, eta 1.30:     66.353 x 10 = 663.53; lap 1.3 x = 862.59
        //   base phi 14, eta 1.30:     66.353 x 14 = 928.94; lap 1.3 x = 1207.62
        val r = ECPTank().calculateTank(5000.0, 5000.0, 3000.0, 2700.0, fcu, fy, TankType.CIRCULAR_GROUND)
        assertTrue(r.bondLengths.isRecorded)
        assertEquals(510.41, r.bondLengths.wallVerticalDevelopmentMm, 0.5)
        assertEquals(663.53, r.bondLengths.wallVerticalLapMm, 1.0)
        assertEquals(663.53, r.bondLengths.wallHorizontalDevelopmentMm, 0.5)
        assertEquals(862.59, r.bondLengths.wallHorizontalLapMm, 1.0)
        assertEquals(928.94, r.bondLengths.baseDevelopmentMm, 0.5)
        assertEquals(1207.62, r.bondLengths.baseLapMm, 1.0)
        // the sheet calls the circumferential group what it is on this path
        val line = r.codeRefs.firstOrNull { it.startsWith("DEVELOPMENT AND LAP") }
        assertTrue("the circular sheet must carry the anchorage and lap line", line != null)
        assertTrue(line!!.contains("HOOP Ld 664"))
        assertTrue(line.contains("BASE Ld 929"))
    }

    @Test
    fun aBaseOfThreeHundredMillimetresOrLessDropsEtaToUnity() {
        // Clause 4-2-5-1 (ب) makes eta 1.30 for a horizontal bar only when more than 300 mm of concrete sits below it.
        // A 2 m tank takes a 250 mm base (max(B/10, floor)), so its base bars are the 1.00 case: phi 12 at 51.041 mm
        // per mm is 612.49 mm, where the 1.30 case would have printed 796.23 mm.
        val r = ECPTank().calculateTank(2000.0, 2000.0, 1500.0, 1200.0, fcu, fy, TankType.RECTANGULAR_GROUND)
        assertEquals(250.0, r.baseThickness, 1e-9)
        assertEquals(612.49, r.bondLengths.baseDevelopmentMm, 0.5)
        assertEquals(796.23, r.bondLengths.baseLapMm, 1.0)
    }
}
