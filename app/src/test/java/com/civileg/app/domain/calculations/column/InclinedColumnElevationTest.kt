package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.drawing.Point2D
import com.civileg.app.domain.drawing.Primitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.tan

/**
 * The elevation is drawn from the design's own numbers. These tests check the three things a reader of the sheet relies
 * on: the member is drawn at its angle, the L0 dimension is the design's L0 and the note says which term governed it,
 * and the view does not draw a lap splice zone the design does not have.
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
    fun anElevationWithoutBeamDepthsSaysWhereTheZonesAreMeasuredFrom() {
        // The name is kept because the subject is kept: the sheet still has to say where the zones are measured from, and
        // after this change it says it in geometry instead of in a sentence. The height the page enters is the clear height
        // between the beam faces - the elevation's own contract for that number, the engine's Ho, and what the page's
        // assumption notes tell the user - so the faces ARE the member ends and there is no depth left to enter. ECP
        // 6-8-1-3 (و) measures the critical length from that face, which is the end, so the zones already start where the
        // clause says they start.
        val scene = InclinedColumnElevation.buildScene(input())
        val texts = scene.primitives.filterIsInstance<Primitive.Text>().map { it.text }
        assertFalse(
            "the sheet must not ask for a depth the page's height already supplies",
            texts.any { it.contains("BEAM DEPTHS NOT ENTERED") || it.contains("MEASURED FROM THE MEMBER ENDS") }
        )
        val outline = scene.primitives.filterIsInstance<Primitive.Polyline>().first { it.layer.name == "0_OUTLINE" }
        val bottomMid = Point2D(
            (outline.points[0].x + outline.points[3].x) / 2.0, (outline.points[0].y + outline.points[3].y) / 2.0
        )
        val topMid = Point2D(
            (outline.points[1].x + outline.points[2].x) / 2.0, (outline.points[1].y + outline.points[2].y) / 2.0
        )
        val faces = scene.primitives.filterIsInstance<Primitive.Line>().filter { it.layer.name == "0_HATCH" }
        assertEquals("one beam face at each end, none inset", 2, faces.size)
        val mids = faces.map { Point2D((it.p1.x + it.p2.x) / 2.0, (it.p1.y + it.p2.y) / 2.0) }
        assertTrue(
            "the bottom face sits on the member's bottom end",
            mids.any { Math.hypot(it.x - bottomMid.x, it.y - bottomMid.y) < 1e-6 }
        )
        assertTrue(
            "the top face sits on the member's top end",
            mids.any { Math.hypot(it.x - topMid.x, it.y - topMid.y) < 1e-6 }
        )
    }

    @Test
    fun anElevationWithoutDetailingStillDrawsTheMember() {
        val scene = InclinedColumnElevation.buildScene(input(detailing = null))
        val texts = scene.primitives.filterIsInstance<Primitive.Text>().map { it.text }
        assertFalse("nothing may claim a critical zone without one", texts.any { it.contains("CRITICAL ZONE L0") })
        assertTrue(scene.primitives.any { it.layer.name == "0_OUTLINE" })
    }
}
