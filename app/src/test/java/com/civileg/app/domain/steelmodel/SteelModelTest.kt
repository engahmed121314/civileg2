package com.civileg.app.domain.steelmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the steel building model. Every expectation here comes from the reference set Ahmed
 * sent on 7 Dec: five bays at 6600 in the long direction, 6600/6000/6000/6000/6350 in the short
 * direction, seven levels from +0.00 to +24900 with the base at -5150, five plans, four
 * elevations named by axis, and an anchor bolt plan at the lowest level.
 */
class SteelModelTest {

    private fun longDirection() = GridAxes(
        labels = listOf("A", "B", "C", "D", "E", "F"),
        spansMm = listOf(6600.0, 6600.0, 6600.0, 6600.0, 6600.0)
    )

    private fun shortDirection() = GridAxes(
        labels = listOf("1", "2", "3", "4", "5", "6"),
        spansMm = listOf(6600.0, 6000.0, 6000.0, 6000.0, 6350.0)
    )

    private fun levels() = listOf(
        Level("BASE", -5150.0),
        Level("+0.00", 0.0),
        Level("+4150", 4150.0),
        Level("+8300", 8300.0),
        Level("+12450", 12450.0),
        Level("+16600", 16600.0),
        Level("+20750", 20750.0),
        Level("+24900", 24900.0)
    )

    private fun entered(designation: String) = MemberSection(designation, SectionSource.ENTERED)

    private fun designed(designation: String) = MemberSection(designation, SectionSource.DESIGNED)

    private fun model(
        columnSegments: List<ColumnSegment> = emptyList(),
        beams: List<Beam> = emptyList(),
        openings: List<Opening> = emptyList(),
        planLevelNames: List<String> = emptyList()
    ) = SteelModel(
        xAxes = longDirection(),
        yAxes = shortDirection(),
        levels = levels(),
        columnSegments = columnSegments,
        beams = beams,
        openings = openings,
        planLevelNames = planLevelNames
    )

    @Test
    fun gridMatchesTheReferenceSheets() {
        assertEquals(33000.0, longDirection().overallMm, 1e-9)
        assertEquals(30950.0, shortDirection().overallMm, 1e-9)
        assertEquals(6, longDirection().labels.size)
        assertEquals(6, shortDirection().labels.size)
        assertEquals(36, model().nodeCount())
        assertEquals(36, model().nodes().size)
    }

    @Test
    fun axisOffsetsAreTheRunningSumOfSpans() {
        val y = shortDirection()
        assertEquals(0.0, y.offsetOf("1"), 1e-9)
        assertEquals(6600.0, y.offsetOf("2"), 1e-9)
        assertEquals(12600.0, y.offsetOf("3"), 1e-9)
        assertEquals(24600.0, y.offsetOf("6") - 6350.0, 1e-9)
        assertEquals(30950.0, y.offsetOf("6"), 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aLabelCountThatDoesNotMatchTheSpansIsRefused() {
        GridAxes(labels = listOf("A", "B", "C"), spansMm = listOf(6600.0, 6600.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aNegativeSpanIsRefused() {
        GridAxes(labels = listOf("A", "B"), spansMm = listOf(-6600.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun aRepeatedAxisLabelIsRefused() {
        GridAxes(labels = listOf("A", "A"), spansMm = listOf(6600.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun levelsOutOfOrderAreRefused() {
        SteelModel(
            xAxes = longDirection(),
            yAxes = shortDirection(),
            levels = listOf(Level("+4150", 4150.0), Level("+0.00", 0.0))
        )
    }

    @Test
    fun aColumnSegmentIsAsLongAsTheLevelsItSpans() {
        val segment = ColumnSegment(
            line = GridNode("A", "1"),
            fromLevelName = "BASE",
            toLevelName = "+0.00",
            section = entered("SHS 400x20")
        )
        assertEquals(5150.0, model(columnSegments = listOf(segment)).columnLengthMm(segment), 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aColumnSegmentOnAnUnknownAxisIsRefused() {
        model(columnSegments = listOf(
            ColumnSegment(GridNode("Z", "1"), "BASE", "+0.00", entered("SHS 400x20"))
        ))
    }

    @Test
    fun aGridBeamCarriesTheBayLength() {
        val m = model()
        val beam = m.beamOnGrid("B1", "+0.00", GridNode("A", "1"), GridNode("B", "1"), entered("IPE 300"))
        assertEquals(6600.0, beam.lengthMm, 1e-6)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aZeroLengthBeamIsRefused() {
        val p = SteelPoint(0.0, 0.0)
        Beam("X1", "+0.00", p, p, BeamRole.SECONDARY, entered("IPE 200"))
    }

    @Test
    fun anOffGridMemberIsDefinedByItsOwnPoints() {
        val cantilever = Beam(
            id = "CB1",
            levelName = "+24900",
            start = SteelPoint(33000.0, 0.0),
            end = SteelPoint(33000.0 + 3091.0, 0.0),
            role = BeamRole.EDGE,
            section = entered("IPE 200")
        )
        assertEquals(3091.0, cantilever.lengthMm, 1e-6)
    }

    @Test(expected = IllegalArgumentException::class)
    fun anOpeningOutsideTheGridIsRefused() {
        model(openings = listOf(
            Opening("+8300", 30000.0, 0.0, 34000.0, 4000.0, entered("IPE 300"))
        ))
    }

    @Test
    fun anOpeningCarriesItsOwnFramingSection() {
        val opening = Opening("+8300", 13200.0, 12600.0, 19200.0, 18600.0, entered("IPE 300"))
        assertEquals(6000.0, opening.widthMm, 1e-9)
        assertEquals(6000.0, opening.depthMm, 1e-9)
    }

    @Test
    fun plansArePerEnteredLevelNotPerLevel() {
        // His set has five plans for eight levels, so a plan is data, not a derived sheet per level.
        val five = model(planLevelNames = listOf("+0.00", "+4150", "+8300", "+12450", "+24900"))
        val planSheets = five.sheets().filter { it.kind == SheetKind.PLAN }
        assertEquals(5, planSheets.size)
        assertEquals("Plan +0.00", planSheets.first().title)
    }

    @Test
    fun withNoPlanListEveryLevelAboveTheBaseGetsAPlan() {
        assertEquals(levels().size - 1, model().planLevels().size)
    }

    @Test
    fun theAnchorPlanIsDrawnAtTheLowestLevel() {
        assertEquals("BASE", model().anchorLevel().name)
        assertTrue(model().sheets().any { it.kind == SheetKind.ANCHOR_PLAN })
    }

    @Test
    fun elevationsDefaultToTheOutermostAxisOfEachDirection() {
        assertEquals(listOf("A", "F", "1", "6"), model().elevationAxes())
        val elevationSheets = model().sheets().filter { it.kind == SheetKind.ELEVATION }
        assertEquals(listOf("Grid A", "Grid F", "Grid 1", "Grid 6"), elevationSheets.map { it.title })
    }

    @Test(expected = IllegalArgumentException::class)
    fun anElevationOnAnUnknownAxisIsRefused() {
        SteelModel(
            xAxes = longDirection(),
            yAxes = shortDirection(),
            levels = levels(),
            elevationAxisLabels = listOf("Q")
        )
    }

    @Test
    fun aSheetIsNeverPrintedAsDesignedWhenEverySectionIsEntered() {
        val m = model(beams = listOf(
            Beam("B1", "+0.00", SteelPoint(0.0, 0.0), SteelPoint(6600.0, 0.0), BeamRole.PRIMARY, entered("IPE 300"))
        ))
        assertEquals(SectionBasis.ENTERED, m.sectionBasis())
        assertEquals("SECTIONS AS ENTERED - NOT DESIGNED", m.sectionStatusLine())
        assertFalse(m.markerRequired())
        assertEquals("IPE 300", m.beamLabel(m.beams.first()))
    }

    @Test
    fun aMixedSheetMarksTheEnteredSections() {
        val typed = Beam("B1", "+0.00", SteelPoint(0.0, 0.0), SteelPoint(6600.0, 0.0), BeamRole.PRIMARY, entered("IPE 300"))
        val computed = Beam("B2", "+0.00", SteelPoint(0.0, 0.0), SteelPoint(0.0, 6600.0), BeamRole.PRIMARY, designed("IPE 330"))
        val m = model(beams = listOf(typed, computed))
        assertEquals(SectionBasis.MIXED, m.sectionBasis())
        assertTrue(m.markerRequired())
        assertEquals("IPE 300*", m.beamLabel(typed))
        assertEquals("IPE 330", m.beamLabel(computed))
        assertEquals("SECTIONS: * ENTERED, NOT DESIGNED; OTHERS DESIGNED", m.sectionStatusLine())
    }

    @Test
    fun aFullyDesignedSheetCarriesNoMarker() {
        val m = model(beams = listOf(
            Beam("B1", "+0.00", SteelPoint(0.0, 0.0), SteelPoint(6600.0, 0.0), BeamRole.PRIMARY, designed("IPE 300"))
        ))
        assertEquals(SectionBasis.DESIGNED, m.sectionBasis())
        assertEquals("SECTIONS: DESIGNED", m.sectionStatusLine())
        assertFalse(m.markerRequired())
    }

    @Test
    fun anEmptyModelSaysItHasNoSections() {
        assertEquals(SectionBasis.NONE, model().sectionBasis())
        assertEquals("SECTIONS: NONE ENTERED", model().sectionStatusLine())
    }

    @Test
    fun theSheetListIsPlansThenAnchorThenElevationsThenTheView() {
        val kinds = model(planLevelNames = listOf("+0.00")).sheets().map { it.kind }
        assertEquals(
            listOf(
                SheetKind.PLAN, SheetKind.ANCHOR_PLAN,
                SheetKind.ELEVATION, SheetKind.ELEVATION, SheetKind.ELEVATION, SheetKind.ELEVATION,
                SheetKind.VIEW_3D
            ),
            kinds
        )
    }
}
