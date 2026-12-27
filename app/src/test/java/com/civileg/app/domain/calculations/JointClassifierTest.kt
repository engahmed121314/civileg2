// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

/**
 * Two-storey, two-bay plane frame. Columns 300 (b, out of plane) x 500 (h, in plane); beams b = 250.
 * Nodes: 1,2,3 at y = 0 (x = 0, 5, 10); 4,5,6 at y = 3.5; 7,8,9 at y = 7.
 * Kj values per main's read of ECP 203-2025 Table 6-15 (200 dpi).
 */
class JointClassifierTest {

    private val col = ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
    private val beam = ConcreteSectionProps(250.0, 600.0, 25.0, 400.0, 50.0)

    private val nodes = listOf(
        FrameNode(1, 0.0, 0.0), FrameNode(2, 5.0, 0.0), FrameNode(3, 10.0, 0.0),
        FrameNode(4, 0.0, 3.5), FrameNode(5, 5.0, 3.5), FrameNode(6, 10.0, 3.5),
        FrameNode(7, 0.0, 7.0), FrameNode(8, 5.0, 7.0), FrameNode(9, 10.0, 7.0)
    )

    private fun m(id: Int, i: Int, j: Int, t: FrameMemberType, s: ConcreteSectionProps) =
        FrameMember(id, i, j, FrameMaterialType.Concrete, t, s)

    private val members = listOf(
        m(1, 1, 4, FrameMemberType.Column, col), m(2, 2, 5, FrameMemberType.Column, col), m(3, 3, 6, FrameMemberType.Column, col),
        m(4, 4, 7, FrameMemberType.Column, col), m(5, 5, 8, FrameMemberType.Column, col), m(6, 6, 9, FrameMemberType.Column, col),
        m(7, 4, 5, FrameMemberType.Beam, beam), m(8, 5, 6, FrameMemberType.Beam, beam),
        m(9, 7, 8, FrameMemberType.Beam, beam), m(10, 8, 9, FrameMemberType.Beam, beam)
    )

    @Test
    fun interiorFloorJoint_oneTransverseBeam_threeSides() {
        // Node 5: column continues above; two in-plane beams, b = 250 >= 0.75 x 300 = 225 (both confine).
        // One transverse beam, width 400 >= 0.75 x 500 = 375 (confines). Sides = 2 + 1 = 3 -> three sides.
        // Table 6-15, continuous column, three sides: Type I 1.6, Type II 1.2.
        val t = listOf(JointTransverseBeams(5, 1, 400.0))
        val i = JointClassifier.classify(5, nodes, members, JointLoadingType.TypeI, t[0])!!
        assertTrue(i.columnContinuesAbove)
        assertEquals(2, i.inPlaneConfiningBeams)
        assertEquals(1, i.transverseConfiningBeams)
        assertEquals(JointConfinement.ThreeSides, i.confinement)
        assertEquals(1.6, i.kj, 1e-9)
        assertEquals(1.2, JointClassifier.classify(5, nodes, members, JointLoadingType.TypeII, t[0])!!.kj, 1e-9)
    }

    @Test
    fun interiorFloorJoint_bothTransverseBeams_fourSides() {
        // Two in-plane + two transverse (400 >= 375): four sides. Continuous, Type I 2.0, Type II 1.6.
        val t = JointTransverseBeams(5, 2, 400.0)
        val r = JointClassifier.classify(5, nodes, members, JointLoadingType.TypeI, t)!!
        assertEquals(4, r.confinedSides)
        assertEquals(2.0, r.kj, 1e-9)
    }

    @Test
    fun transverseBeamTooNarrow_doesNotConfine() {
        // Transverse width 300 < 0.75 x 500 = 375: it does not confine. Sides = 2 -> all other cases.
        // Continuous, other, Type I 1.2.
        val r = JointClassifier.classify(5, nodes, members, JointLoadingType.TypeI, JointTransverseBeams(5, 2, 300.0))!!
        assertEquals(0, r.transverseConfiningBeams)
        assertEquals(JointConfinement.Other, r.confinement)
        assertEquals(1.2, r.kj, 1e-9)
    }

    @Test
    fun inPlaneBeamTooNarrow_doesNotConfine() {
        // Item 7 is an area rule here. Column 300 x 500 -> face area 150,000; 0.75 x 150,000 = 112,500.
        // Beam 200 x 400 = 80,000 < 112,500 and width 200 < 0.75 x 300 = 225, so it fails both readings.
        // (This test used to use a 200 x 600 beam. That beam is 120,000, which passes the area rule: the test
        // pinned the width reading. The area reading is the one the page takes, so the beam was re-cut, not the
        // rule. The 200 x 600 case now lives in narrowDeepBeam_confinesOnArea_notOnWidth.)
        val thin = ConcreteSectionProps(200.0, 400.0, 25.0, 400.0, 50.0)
        val ms = members.map { if (it.memberType == FrameMemberType.Beam) it.copy(concreteSection = thin) else it }
        val r = JointClassifier.classify(5, nodes, ms, JointLoadingType.TypeI, null)!!
        assertEquals(0, r.inPlaneConfiningBeams)
        assertEquals(JointConfinement.Other, r.confinement)
    }

    @Test
    fun roofJoint_isDiscontinuous() {
        // Node 7: column ends here (nothing above). One in-plane beam confines (250 >= 225), one transverse beam
        // (400 >= 375) confines: 2 sides -> all other cases. Discontinuous, other: Type I 0.9, Type II 0.6.
        val t = JointTransverseBeams(7, 1, 400.0)
        val r = JointClassifier.classify(7, nodes, members, JointLoadingType.TypeI, t)!!
        assertFalse(r.columnContinuesAbove)
        assertEquals(2, r.confinedSides)
        assertEquals(0.9, r.kj, 1e-9)
        assertEquals(0.6, JointClassifier.classify(7, nodes, members, JointLoadingType.TypeII, t)!!.kj, 1e-9)
    }

    @Test
    fun narrowDeepBeam_confinesOnArea_notOnWidth() {
        // Column 300 x 500: face area 150,000, bar 112,500. Beams 200 x 600 = 120,000 pass on area, fail on
        // width (200 < 225). Two in-plane sides -> two confined sides, which the width rule would not have given.
        val deep = ConcreteSectionProps(200.0, 600.0, 25.0, 400.0, 50.0)
        val ms = members.map { if (it.memberType == FrameMemberType.Beam) it.copy(concreteSection = deep) else it }
        val r = JointClassifier.classify(5, nodes, ms, JointLoadingType.TypeI, null)!!
        assertEquals(150000.0, r.columnFaceAreaMm2, 1e-6)
        assertEquals(112500.0, r.minConfiningBeamAreaMm2, 1e-6)
        assertEquals(2, r.inPlaneConfiningBeams)
        assertEquals(2, r.areaConfinedSides)
        assertEquals(0, r.widthConfinedSides)
        assertEquals(2, r.confinedSides)
        assertFalse(r.transverseJudgedOnWidth)
    }

    @Test
    fun wideShallowBeam_countedOnWidth_notConfinedOnArea() {
        // Beam 250 x 300 = 75,000 < 112,500 fails the area rule; width 250 >= 225 passes the width rule.
        // The page takes the area rule, so these sides do not confine, and the row says kj is the lower value.
        val shallow = ConcreteSectionProps(250.0, 300.0, 25.0, 400.0, 50.0)
        val ms = members.map { if (it.memberType == FrameMemberType.Beam) it.copy(concreteSection = shallow) else it }
        val r = JointClassifier.classify(5, nodes, ms, JointLoadingType.TypeI, null)!!
        assertEquals(0, r.areaConfinedSides)
        assertEquals(2, r.widthConfinedSides)
        assertEquals(JointConfinement.Other, r.confinement)
        assertEquals(1.2, r.kj, 1e-9)
        assertFalse(r.transverseJudgedOnWidth)
    }

    @Test
    fun fourHundredColumn_areaReadingRaisesKjFromTwelveToTwenty() {
        // The case that separates the two readings, on its own small frame: column 400 x 400 (face area
        // 160,000, bar 120,000), beams 250 x 600 = 150,000. On width, 250 < 300, so nothing confines and kj is
        // 1.2. On area every side confines, four sides, and kj is 2.0: the joint shear capacity Qujmax is 67%
        // higher for the same section, which is why the row has to say which reading produced it.
        val c400 = ConcreteSectionProps(400.0, 400.0, 25.0, 400.0, 50.0)
        val b = ConcreteSectionProps(250.0, 600.0, 25.0, 400.0, 50.0)
        val n = listOf(
            FrameNode(1, 0.0, 0.0), FrameNode(2, 5.0, 0.0), FrameNode(3, 10.0, 0.0),
            FrameNode(4, 0.0, 3.5), FrameNode(5, 5.0, 3.5), FrameNode(6, 10.0, 3.5),
            FrameNode(7, 0.0, 7.0), FrameNode(8, 5.0, 7.0), FrameNode(9, 10.0, 7.0)
        )
        // Node 5: a beam on each side, a column above and below.
        val ms = listOf(
            m(1, 2, 5, FrameMemberType.Column, c400), m(2, 5, 8, FrameMemberType.Column, c400),
            m(3, 4, 5, FrameMemberType.Beam, b), m(4, 5, 6, FrameMemberType.Beam, b)
        )
        // Width reading only: transverse beams carry no depth, so they are judged on width and fail (250 < 300).
        val widthOnly = JointClassifier.classify(5, n, ms, JointLoadingType.TypeI, JointTransverseBeams(5, 2, 250.0))!!
        assertEquals(0, widthOnly.transverseConfiningBeams)
        assertEquals(2, widthOnly.areaConfinedSides)
        assertEquals(0, widthOnly.widthConfinedSides)
        assertEquals(JointConfinement.Other, widthOnly.confinement)
        assertEquals(1.2, widthOnly.kj, 1e-9)
        assertTrue(widthOnly.transverseJudgedOnWidth)
        // Same beams with their depth supplied: four sides, kj 2.0.
        val withDepth = JointClassifier.classify(5, n, ms, JointLoadingType.TypeI, JointTransverseBeams(5, 2, 250.0, 600.0))!!
        assertEquals(2, withDepth.transverseConfiningBeams)
        assertEquals(4, withDepth.confinedSides)
        assertEquals(JointConfinement.FourSides, withDepth.confinement)
        assertEquals(2.0, withDepth.kj, 1e-9)
        assertEquals(120000.0, withDepth.minConfiningBeamAreaMm2, 1e-6)
    }

    @Test
    fun controlCase_unconfinedUnderBothReadings() {
        // 250 x 400 beams into a 600 x 600 column: 100,000 against 0.75 x 360,000 = 270,000. Unconfined on area,
        // and on width too (250 < 450). A change that confines this joint would be wrong whichever reading ran.
        val c600 = ConcreteSectionProps(600.0, 600.0, 25.0, 400.0, 50.0)
        val b = ConcreteSectionProps(250.0, 400.0, 25.0, 400.0, 50.0)
        val n = listOf(
            FrameNode(1, 0.0, 0.0), FrameNode(2, 5.0, 0.0), FrameNode(3, 10.0, 0.0),
            FrameNode(4, 0.0, 3.5), FrameNode(5, 5.0, 3.5), FrameNode(6, 10.0, 3.5),
            FrameNode(7, 0.0, 7.0), FrameNode(8, 5.0, 7.0), FrameNode(9, 10.0, 7.0)
        )
        val ms = listOf(
            m(1, 2, 5, FrameMemberType.Column, c600), m(2, 5, 8, FrameMemberType.Column, c600),
            m(3, 4, 5, FrameMemberType.Beam, b), m(4, 5, 6, FrameMemberType.Beam, b)
        )
        val r = JointClassifier.classify(5, n, ms, JointLoadingType.TypeI, JointTransverseBeams(5, 2, 250.0, 400.0))!!
        assertEquals(0, r.areaConfinedSides)
        assertEquals(0, r.widthConfinedSides)
        assertEquals(JointConfinement.Other, r.confinement)
        assertEquals(1.2, r.kj, 1e-9)
        assertFalse(r.transverseJudgedOnWidth)
    }

    @Test
    fun baseNode_isNotABeamColumnJoint() {
        assertNull(JointClassifier.classify(1, nodes, members, JointLoadingType.TypeI, null))
    }

    @Test
    fun kjTable_allTwelveValues() {
        val c = JointConfinement.values()
        val cont = listOf(2.0 to 1.6, 1.6 to 1.2, 1.2 to 0.9)
        val disc = listOf(1.6 to 1.2, 1.2 to 0.9, 0.9 to 0.6)
        for (k in c.indices) {
            assertEquals(cont[k].first, JointClassifier.kj(true, c[k], JointLoadingType.TypeI), 1e-9)
            assertEquals(cont[k].second, JointClassifier.kj(true, c[k], JointLoadingType.TypeII), 1e-9)
            assertEquals(disc[k].first, JointClassifier.kj(false, c[k], JointLoadingType.TypeI), 1e-9)
            assertEquals(disc[k].second, JointClassifier.kj(false, c[k], JointLoadingType.TypeII), 1e-9)
        }
    }
}
