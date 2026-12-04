package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Hand counts: zone = span / 4 unless given; each zone and the middle are laid out end to end with both ends included, and a zone
 * end that lands exactly on a stirrup counts once. count = 2 x support + middle - shared ends.
 */
class BeamStirrupLayoutTest {
    @Test
    fun uniform200On6m_is31() {
        // zone 1500: 2 x ceil(7.5) = 16, middle 3000: ceil(15) = 15
        assertEquals(31, BeamStirrupLayout.count(6000.0, 0.0, 200.0, 200.0))
    }

    @Test
    fun uniform150On6m_is41() {
        // zone 1500 is 10 x 150, so 11 stirrups per zone (0 to 1500 inclusive); middle 3000 is 20 x 150, so 21.
        // Both zone ends land on a stirrup: 22 + 21 - 2 = 41. A ceil of each segment gave 40 and was one stirrup short.
        assertEquals(41, BeamStirrupLayout.count(6000.0, 0.0, 150.0, 150.0))
    }

    @Test
    fun zonedSpacing_is46() {
        // zone 1500 at 100: 16 stirrups per zone; middle 3000 at 200: 16. Both zone ends land on a stirrup: 32 + 16 - 2 = 46.
        // A ceil of each segment gave 45 and was one stirrup short, which the beam sheet printed on a 6 m beam.
        assertEquals(46, BeamStirrupLayout.count(6000.0, 0.0, 100.0, 200.0))
    }

    @Test
    fun uniform100On6m_is61() {
        // zone 1500 at 100: 16 per zone; middle 3000 at 100: 31; both ends shared: 32 + 31 - 2 = 61
        assertEquals(61, BeamStirrupLayout.count(6000.0, 0.0, 100.0, 100.0))
    }

    @Test
    fun shortSpan_losesTheOldFiveStirrupFloor() {
        // 600 mm, zone 150 at 150: 2 per zone, middle 300 at 150 gives 3, both ends shared: 4 + 3 - 2 = 5.
        // 600 mm at 200: zone 150 holds only the face stirrup, middle 300 at 200 gives 2, no shared end: 2 + 2 = 4.
        // The old whole-span formula floored these at 5, which over-counted the 200 case and was right on the 150 case by accident.
        assertEquals(5, BeamStirrupLayout.count(600.0, 0.0, 150.0, 150.0))
        assertEquals(4, BeamStirrupLayout.count(600.0, 0.0, 200.0, 200.0))
    }

    @Test
    fun givenZoneIsCappedAtHalfSpan() {
        assertEquals(3000.0, BeamStirrupLayout.zoneMm(6000.0, 5000.0), 1e-9)
    }

    @Test
    fun ecpStirrupCut_phi10_fy400_clear520_is2350() {
        // D = 6 phi = 60, rc = 35. Perimeter to the axes 2 x 510 x 2 = 2040. Four corners at 90 degrees: 4 x (70 - 54.978) = 60.089.
        // Two hooks at 135 degrees (Fig 4-24): 2 x (82.467 + 100) = 364.934. 2040 - 60.089 + 364.934 = 2344.845 -> 2350.
        assertEquals(2350.0, BeamStirrupLayout.ecpStirrupCutMm(520.0, 520.0, 10.0, 400.0), 1e-9)
    }

    @Test
    fun ecpStirrupCut_phi10_fy400_clear500_is2270() {
        // Same bar and bend: perimeter to the axes 2 x 490 x 2 = 1960, corners 60.089, hooks 364.934 -> 2264.845 -> 2270.
        assertEquals(2270.0, BeamStirrupLayout.ecpStirrupCutMm(500.0, 500.0, 10.0, 400.0), 1e-9)
    }

    @Test
    fun ecpBendDiameter_followsTable47Footnote() {
        assertEquals(40.0, BeamStirrupLayout.ecpBendDiaMm(10.0, 240.0), 1e-9)   // 4 phi, steel 240
        assertEquals(60.0, BeamStirrupLayout.ecpBendDiaMm(10.0, 400.0), 1e-9)   // 6 phi
        assertEquals(224.0, BeamStirrupLayout.ecpBendDiaMm(28.0, 400.0), 1e-9)  // 8 phi above 25
        assertEquals(100.0, BeamStirrupLayout.ecpHookExtensionMm(10.0), 1e-9)
    }
}
