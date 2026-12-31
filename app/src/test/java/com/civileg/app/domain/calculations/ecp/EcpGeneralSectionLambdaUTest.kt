package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 6-8's third numeric column, lambda_u = He/i: 100 braced, 70 unbraced, printed beside lambda_t / lambda_b 30
 * and lambda_D 25. It is the ceiling for a section that is neither rectangular nor circular - the
 * L, T, composite and tubular sections of the advanced column page.
 *
 * The app held the first two columns and not the third, so that page read a general section against the rectangular 30:
 * an L section at lambda_u = 67 was printed as above the limit of a ceiling the print sets at 100, and the same
 * sentence named its shape rectangular. These tests pin the number, the shape it is selected for, and the two
 * sentences the page prints.
 */
class EcpGeneralSectionLambdaUTest {

    private val fixedEnds = ColumnEndConditions(
        topCondition = EndCondition.FIXED,
        bottomCondition = EndCondition.FIXED
    )

    @Test
    fun table68_generalSectionCeiling() {
        assertEquals(100.0, EcpColumnRules.maxLambdaI(true), 0.0)
        assertEquals(70.0, EcpColumnRules.maxLambdaI(false), 0.0)
    }

    @Test
    fun slendernessLimits_generalSectionTakesBothThirdColumns() {
        val braced = EcpColumnRules.slendernessLimits(braced = true, shape = EcpColumnRules.SlendernessShape.GENERAL)
        assertEquals(50.0, braced.shortLimit, 0.0)     // Table 6-7, third column
        assertEquals(100.0, braced.maxLimit, 0.0)      // Table 6-8, third column
        val unbraced = EcpColumnRules.slendernessLimits(braced = false, shape = EcpColumnRules.SlendernessShape.GENERAL)
        assertEquals(35.0, unbraced.shortLimit, 0.0)
        assertEquals(70.0, unbraced.maxLimit, 0.0)
    }

    @Test
    fun slendernessLimits_rectangularAndCircularAreUnchanged() {
        assertEquals(15.0, EcpColumnRules.slendernessLimits(braced = true, circular = false).shortLimit, 0.0)
        assertEquals(30.0, EcpColumnRules.slendernessLimits(braced = true, circular = false).maxLimit, 0.0)
        assertEquals(12.0, EcpColumnRules.slendernessLimits(braced = true, circular = true).shortLimit, 0.0)
        assertEquals(25.0, EcpColumnRules.slendernessLimits(braced = true, circular = true).maxLimit, 0.0)
    }

    @Test
    fun slendernessShape_theFourSpecialSectionsAreGeneral() {
        assertEquals(
            EcpColumnRules.SlendernessShape.RECTANGULAR,
            EcpColumnRules.slendernessShape(ColumnType.Rectangular(300.0, 600.0))
        )
        assertEquals(
            EcpColumnRules.SlendernessShape.CIRCULAR,
            EcpColumnRules.slendernessShape(ColumnType.Circular(500.0))
        )
        assertEquals(
            EcpColumnRules.SlendernessShape.GENERAL,
            EcpColumnRules.slendernessShape(ColumnType.LShaped(500.0, 500.0, 300.0))
        )
        assertEquals(
            EcpColumnRules.SlendernessShape.GENERAL,
            EcpColumnRules.slendernessShape(ColumnType.TShaped(600.0, 150.0, 300.0, 500.0))
        )
        assertEquals(
            EcpColumnRules.SlendernessShape.GENERAL,
            EcpColumnRules.slendernessShape(ColumnType.Composite(4000.0, 400.0, 400.0))
        )
        assertEquals(
            EcpColumnRules.SlendernessShape.GENERAL,
            EcpColumnRules.slendernessShape(ColumnType.Tubular(300.0, 260.0))
        )
    }

    /**
     * He = 0.65 x 9000 = 5850 mm, i = 300 / sqrt(12) = 86.60 mm, lambda_u = 5850/86.60 = 67.55. Above Table 6-7's 50
     * for a general section and below Table 6-8's 100, so the page must read it against the 100, say so, and name the
     * shape general. With the rectangular 30 it printed "above the limit on at least one axis" and a 6-4-5-a warning.
     */
    @Test
    fun generalSectionAtLambda67_isInsideTheCeiling() {
        val result = ECPAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.LShaped(legWidth = 500.0, legDepth = 500.0, thickness = 300.0),
            fcu = 30.0,
            fy = 400.0,
            axialLoad = 1500.0,
            momentX = 100.0,
            momentY = 0.0,
            unsupportedLength = 9.0,
            endConditions = fixedEnds,
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            braced = true
        )

        // He = 0.80 x 9000 = 7200 mm (Eq 6-33a at alpha 1, 1 - 6-4-5-1 makes a fully fixed end alpha = 1), i = t / sqrt(12)
        // = 300 / 3.4641 = 86.60 mm, lambda_u = 7200 / 86.60 = 83.14. This read 67.55 while the length was formed as
        // 0.65 x 9000 = 5850, and 0.65 is the ACI alignment-chart factor, in neither Eq 6-33 nor Table 6-10a.
        assertEquals(83.14, result.slendernessRatio, 0.01)
        assertTrue("lambda_u = 83.14 is above Table 6-7's 50 for a general section", result.isSlender)
        val ceiling = result.codeNotes.firstOrNull { it.contains("6-4-5-a") }
        assertNotNull("the page prints the Table 6-8 ceiling", ceiling)
        assertTrue(ceiling!!, ceiling.contains("the slenderness limit is 100 for a general section"))
        assertTrue(ceiling, ceiling.contains("lambda_u = H0/i = 7200/87 = 83.14"))
        assertTrue(ceiling, ceiling.contains("inside the limit"))
        assertTrue(
            "a column inside the ceiling must not be warned against 6-4-5-a",
            result.warnings.none { it.contains("6-4-5-a") }
        )
    }

    /**
     * He = 0.80 x 15000 = 12000 mm, i = 86.60 mm, lambda_u = 138.56, above the 100 of Table 6-8. Table 6-9 prints a
     * rectangular set and a circular one and no row for lambda_u, so the page must say the relaxation has nothing to
     * offer this shape rather than name the rectangular 35 of 6-9-a.
     */
    @Test
    fun generalSectionAboveTheCeiling_namesNoTable69Row() {
        val result = ECPAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.LShaped(legWidth = 500.0, legDepth = 500.0, thickness = 300.0),
            fcu = 30.0,
            fy = 400.0,
            axialLoad = 50.0,
            momentX = 0.0,
            momentY = 0.0,
            unsupportedLength = 15.0,
            endConditions = fixedEnds,
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            braced = true
        )

        // 12000 / 86.6025 = 138.56. This read 112.58 while He was 0.65 x 15000 = 9750; the factor moved with the
        // equation, not with anything about this section.
        assertEquals(138.56, result.slendernessRatio, 0.01)
        assertTrue(result.codeNotes.any { it.contains("no relaxation is printed for a general section") })
        assertTrue(result.warnings.any { it.contains("no general-section row") })
        assertTrue(
            "the rectangular 6-9-a row must not be named for a general section",
            result.codeNotes.none { it.contains("6-4-5-b / Table 6-9-a") }
        )
    }
}
