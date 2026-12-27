// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.drawing.Primitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.tan

/**
 * The elevation is drawn from the design's own numbers. These tests check what a reader of the sheet relies on: the
 * member is drawn at its angle, the L0 dimension is the design's L0 and the note says which term governed it, the
 * critical zones are measured from the member's ends rather than from a depth nobody enters, and the view does not draw
 * a lap splice zone the design does not have.
 */
class InclinedColumnElevationTest {

    private val theta = Math.toRadians(10.0)

    private fun detailing(): InclinedColumnDetailing.Result = InclinedColumnDetailing.design(
        clearHeightAlongAxisMm = 3000.0 / cos(theta),
        largerSectionMm = 600.0, smallerSectionMm = 300.0,
        smallestBarMm = 16.0, tieDiameterMm = 10.0, fyMpa = 420.0, inclined = true
    )

    private fun input(detailing: InclinedColumnDetailing.Result? = detailing()) = InclinedColumnElevationInput(
        widthMm = 300.0, depthMm = 600.0, coverMm = 40.0,
        heightM = 3.0, offsetM = 3.0 * tan(theta), thetaDeg = 10.0, s = 1.0,
        axisLengthMm = 3000.0 / cos(theta),
        barDiaMm = 16.0,
        barsNote = "As = 4 D16 (804 mm2), TIES 10 mm",
        detailing = detailing, designAxialKn = 1500.0, designMomentKnM = 120.0, shearDemandKn = 260.0
    )

    @Test
    fun tieStationsStartAtTheFirstTieAndTightenInsideTheCriticalZone() {
        // clear 2600, L0 600, so 128, first tie 64, 200 between: 64 192 320 448 576 | 704 ... 1904 | 2104 ... 2488
        val stations = InclinedColumnElevation.tieStations(
            clearMm = 2600.0, l0 = 600.0, s0 = 128.0, firstTie = 64.0, sElsewhere = 200.0
        )
        assertEquals(64.0, stations.first(), 1e-9)
        assertEquals(16, stations.size)
        assertEquals(192.0, stations[1], 1e-9)
        assertEquals(704.0, stations[5], 1e-9)
        assertEquals(2104.0, stations[12], 1e-9)
        assertTrue("no tie beyond the clear length", stations.last() <= 2600.0 + 1e-9)
    }

    @Test
    fun theMemberIsDrawnAtItsAngle() {
        val scene = InclinedColumnElevation.buildScene(input())
        val outline = scene.primitives.filterIsInstance<Primitive.Polyline>()
            .first { it.layer.name == "0_OUTLINE" }
        val xs = outline.points.map { it.x }
        assertTrue("a slanted member cannot have every point on one vertical", xs.max() - xs.min() > 1.0)
        // The outline is baseNear, topNear, topFar, baseFar. Comparing the MIDPOINT of each end compares the axis at the
        // two ends, which is the direction the member leans; comparing single corners compares opposite faces instead.
        val midBottom = (outline.points[0].x + outline.points[3].x) / 2.0
        val midTop = (outline.points[1].x + outline.points[2].x) / 2.0
        assertTrue("the top end sits to the right of the bottom end", midTop > midBottom)
        // And the lean is the offset e over the vertical height h, in sheet millimetres.
        val lean = (midTop - midBottom) / ((outline.points[1].y + outline.points[2].y) / 2.0 - (outline.points[0].y + outline.points[3].y) / 2.0)
        assertEquals(tan(theta), lean, 1e-6)
    }

    @Test
    fun theDrawingCarriesTheDesignsL0AndNamesWhatGovernedIt() {
        val scene = InclinedColumnElevation.buildScene(input())
        val texts = scene.primitives.filterIsInstance<Primitive.Text>().map { it.text }
        val leaders = scene.primitives.filterIsInstance<Primitive.Leader>().map { it.text }
        val dimensions = scene.primitives.filterIsInstance<Primitive.Dimension>().map { it.text }
        assertEquals(2, dimensions.count { it == "L0 = 600" })  // one at each end
        assertTrue(
            "the note must name the term that governed L0",
            texts.any { it.contains("GOVERNED BY THE LARGER SECTION SIDE") }
        )
        assertTrue("the Ho assumption is stated on the sheet", texts.any { it.contains("ALONG THE AXIS (ASSUMPTION") })
        assertTrue("the bars line is drawn", texts.any { it.startsWith("As = 4 D16") })
        assertTrue(
            "the no-lap rule is stated on the sheet",
            leaders.any { it.contains("NO LAP SPLICE IN AN INCLINED COLUMN") }
        )
    }

    @Test
    fun anInclinedElevationDrawsNoLapSpliceZone() {
        val scene = InclinedColumnElevation.buildScene(input())
        val all = scene.primitives.filterIsInstance<Primitive.Text>().map { it.text } +
            scene.primitives.filterIsInstance<Primitive.Leader>().map { it.text }
        // any {} is false of an empty list, so the sheet has to carry its texts and leaders before the absence of a
        // splice zone label says anything about the drawing.
        assertTrue("the elevation must carry its texts and leaders: $all", all.isNotEmpty())
        assertFalse("no splice zone may be drawn for an inclined column", all.any { it.contains("LAP SPLICE ZONE") })
    }

    @Test
    fun aPartViewIsTheSameElevationWithoutTheFrameOrTheTitleBlock() {
        val sheet = InclinedColumnElevation.buildScene(input())
        val part = InclinedColumnElevation.buildScene(input(), withFrame = false)
        assertTrue("the composed sheet has a border", sheet.primitives.any { it.layer.name == "SHEET" })
        assertTrue("the composed sheet has a title block", sheet.primitives.any { it.layer.name == "TITLE" })
        assertFalse("a part carries no border", part.primitives.any { it.layer.name == "SHEET" })
        assertFalse("a part carries no title block", part.primitives.any { it.layer.name == "TITLE" })
        // Everything else is the same drawing: the part is the sheet minus its frame, not a different view.
        assertEquals(
            sheet.primitives.count { it.layer.name != "SHEET" && it.layer.name != "TITLE" },
            part.primitives.size
        )
        assertTrue(part.primitives.any { it.layer.name == "0_OUTLINE" })
    }

    @Test
    fun theCriticalZonesAreMeasuredFromTheMemberEnds() {
        // The member's ends ARE the faces ECP 6-8-1-3 (و) measures L0 from, so the tie run and both L0 zones are laid out
        // over the whole axis length L with nothing inset at either end. The input no longer carries a beam depth at all,
        // so an inset has nothing to come from - and the proof below is on the ordinary fixture, not on a special case:
        // it reads the face lines the sheet actually draws and puts them on the axis ends.
        val r = input()
        val det = r.detailing!!
        val scene = InclinedColumnElevation.buildScene(r)

        // 1. Every station over the full L is drawn: 19 ties on this case, where insetting one 600 mm beam depth at each
        //    end drew 13. The count is of the lines on the sheet, so a station that is computed but not drawn cannot pass.
        val expected = InclinedColumnElevation.tieStations(
            clearMm = r.axisLengthMm, l0 = det.criticalLengthMm, s0 = det.tieSpacingCriticalMm,
            firstTie = det.firstTieFromFaceMm, sElsewhere = det.tieSpacingElsewhereMm
        )
        assertEquals("stations over the full axis length", 19, expected.size)
        assertEquals("the first tie is one half spacing from the bottom face", det.firstTieFromFaceMm, expected.first(), 1e-9)
        assertTrue("and the last is inside L", expected.last() <= r.axisLengthMm + 1e-9)
        val ties = scene.primitives.filterIsInstance<Primitive.Line>().filter { it.layer.name == "0_REBAR_STIRRUP" }
        assertEquals("every tie over the full axis length is drawn", expected.size, ties.size)

        // 2. The two beam faces sit exactly at the two ends of the axis, not inset from them. Each face line is drawn
        //    symmetric about the axis, so its midpoint is a point on the axis: its height is the height of that end.
        val faceHeights = scene.primitives.filterIsInstance<Primitive.Line>()
            .filter { it.layer.name == "0_HATCH" }
            .map { (it.p1.y + it.p2.y) / 2.0 }
            .sorted()
        val axis = scene.primitives.filterIsInstance<Primitive.Line>().first { it.layer.name == "0_CENTERLINE" }
        assertEquals("one face at each end", 2, faceHeights.size)
        assertEquals("the bottom face is the bottom end", axis.p1.y, faceHeights[0], 1e-9)
        assertEquals("the top face is the top end", axis.p2.y, faceHeights[1], 1e-9)

        // 3. Nothing on the sheet hedges about a depth the page cannot enter, and L0 is still the design's own L0 at
        //    both ends.
        val texts = scene.primitives.filterIsInstance<Primitive.Text>().map { it.text }
        assertTrue("the sheet carries its notes: $texts", texts.isNotEmpty())
        assertFalse("no hedge about beam depths", texts.any { it.contains("BEAM DEPTH") })
        assertEquals(
            "the design's L0, dimensioned at both ends",
            2, scene.primitives.filterIsInstance<Primitive.Dimension>().count { it.text == "L0 = 600" }
        )
    }

    @Test
    fun anElevationWithoutDetailingStillDrawsTheMember() {
        val scene = InclinedColumnElevation.buildScene(input(detailing = null))
        val texts = scene.primitives.filterIsInstance<Primitive.Text>().map { it.text }
        // The outline assertion below proves the scene is not empty; the text list is the subject here, so say it has
        // its labels before the absence of one of them is read.
        assertTrue("the elevation must carry its texts: $texts", texts.isNotEmpty())
        assertFalse("nothing may claim a critical zone without one", texts.any { it.contains("CRITICAL ZONE L0") })
        assertTrue(scene.primitives.any { it.layer.name == "0_OUTLINE" })
    }
}
