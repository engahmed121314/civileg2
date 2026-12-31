package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test

class BbsEngineTest {

    @Test
    fun `test RebarCatalog commercial diameters and unit weights`() {
        val catalog = RebarCatalog.COMMERCIAL_DIAMETERS_MM
        assertEquals(11, catalog.size)
        assertTrue(RebarCatalog.isValidDiameter(16))
        assertFalse(RebarCatalog.isValidDiameter(13))

        // Unit weight for phi 12: 0.0061654 * 144 = ~0.888 kg/m
        val w12 = RebarCatalog.unitWeightKgPerM(12)
        assertEquals(0.888, w12, 0.005)

        // Unit weight for phi 16: 0.0061654 * 256 = ~1.578 kg/m
        val w16 = RebarCatalog.unitWeightKgPerM(16)
        assertEquals(1.578, w16, 0.005)

        // The nearest-catalog-diameter assertions that stood here went with RebarCatalog.closestCatalogDiameter,
        // which was deleted: its only caller was this test, and it answered with the market's range rather than a
        // set a design adopts. Nothing else in the tree called it.
    }

    @Test
    fun `test BbsShapeParams cut length calculations`() {
        // Straight bar: a = 5000 mm. No bend, no hook: the leg is the cut length.
        val straightParams = BbsShapeParams(a = 5000.0)
        assertEquals(5000.0, straightParams.calculateCutLength(BbsShapeCode.STRAIGHT, 16), 0.01)

        // L-Bend: a = 4000, b = 300, phi 16, one right angle bend. Hand working:
        //   bend diameter, BarShapeGeometry.mainBendDiaMm(16) = 6 x 16 = 96 mm (ECP 203 Table 4-7, ribbed row)
        //   centreline radius R = 96/2 + 16/2 = 56 mm
        //   corner deduction = 2R - (pi/2)R = 112 - 87.9646 = 24.0354 mm
        //   cut = 4000 + 300 - 24.0354 = 4275.9646 mm
        val lParams = BbsShapeParams(a = 4000.0, b = 300.0)
        assertEquals(4275.9646, lParams.calculateCutLength(BbsShapeCode.L_BEND, 16), 0.01)

        // Rectangular link: outside a = 220, b = 520, phi 8, two 135 degree hooks. Hand working:
        //   bend diameter = 4 x 8 = 32 mm (SBC 304 / ACI 318 Table 25.3.2, Dia 10 to Dia 16 row)
        //   centreline radius R = 32/2 + 8/2 = 20 mm
        //   centreline perimeter = 2(220 - 8) + 2(520 - 8) = 424 + 1024 = 1448 mm
        //   four 90 degree corners = 4 (2R - (pi/2)R) = 4 (40 - 31.4159) = 34.3363 mm off
        //   two 135 degree hooks = 2 ((3 pi / 4) R + max(6 x 8, 75)) = 2 (47.1239 + 75) = 244.2478 mm on
        //   cut = 1448 - 34.3363 + 244.2478 = 1657.9115 mm
        val stirrupParams = BbsShapeParams(a = 220.0, b = 520.0)
        assertEquals(1657.9115, stirrupParams.calculateCutLength(BbsShapeCode.STIRRUP_RECT, 8), 0.01)

        // Negative control: the flat tail this replaced was max(10 db, 100 mm) on a 51 link, with no bend allowance,
        // which gives 2(220 + 520) + 2 x 100 = 1680 mm. If the pin above ever reads 1680 again, the link is back on
        // a tail no printed table carries.
        assertTrue(stirrupParams.calculateCutLength(BbsShapeCode.STIRRUP_RECT, 8) < 1670.0)
        // The same link at code 67 took max(12 db, 100 mm) and is now the same shape as the 51: one printed row for
        // both, so the two codes must agree to the last digit.
        assertEquals(
            stirrupParams.calculateCutLength(BbsShapeCode.STIRRUP_RECT, 8),
            stirrupParams.calculateCutLength(BbsShapeCode.STIRRUP_135, 8),
            0.0
        )
    }

    @Test
    fun `test bend diameter rows at the boundaries the print puts them`() {
        // ECP 203 Table 4-7 footnote: 4 phi for steel 240, 6 phi below 25 mm, 8 phi at 25 mm and above. The 25 mm row
        // is printed in both the 6 phi and the 8 phi line and both are minimums, so 8 phi governs at exactly 25.
        assertEquals(100.0, BarShapeGeometry.mainBendDiaMm(25.0, fyMpa = 240.0), 1e-9)
        assertEquals(200.0, BarShapeGeometry.mainBendDiaMm(25.0, fyMpa = 400.0), 1e-9)
        // No grade passed: the ribbed row, so 25 mm takes 8 phi and 24 mm takes 6 phi.
        assertEquals(200.0, BarShapeGeometry.mainBendDiaMm(25.0), 1e-9)
        assertEquals(144.0, BarShapeGeometry.mainBendDiaMm(24.0), 1e-9)
        assertEquals(400.0, BarShapeGeometry.mainBendDiaMm(40.0), 1e-9) // above Dia 36 the app keeps the stricter 10 db
        // Negative control: 241 MPa is not the 240 grade row, so it takes the ribbed 6 phi where 240 takes 4 phi.
        // At 24.9 mm that is 149.4 mm against 99.6 mm, which is the whole of the difference the row boundary buys.
        assertEquals(149.4, BarShapeGeometry.mainBendDiaMm(24.9, fyMpa = 241.0), 1e-9)
        assertEquals(99.6, BarShapeGeometry.mainBendDiaMm(24.9, fyMpa = 240.0), 1e-9)
        // Table 25.3.2: 4 db to Dia 16, 6 db from Dia 18.
        assertEquals(64.0, BarShapeGeometry.stirrupBendDiaMm(16.0), 1e-9)
        assertEquals(108.0, BarShapeGeometry.stirrupBendDiaMm(18.0), 1e-9)
        // Table 25.3.2 tail: greater of 6 db and 75 mm, so a phi 8 tie takes 75 and a phi 16 takes 96.
        assertEquals(75.0, BarShapeGeometry.stirrupTailMm(8.0), 1e-9)
        assertEquals(96.0, BarShapeGeometry.stirrupTailMm(16.0), 1e-9)
    }

    @Test
    fun `test BbsEngine row generation and total computations`() {
        val groupBottom = BarGroup(
            mark = "01",
            role = BarRole.MAIN_BOTTOM,
            diameterMm = 16,
            count = 4,
            shapeCode = BbsShapeCode.STRAIGHT,
            shapeParams = BbsShapeParams(a = 5000.0)
        )
        val groupStirrups = BarGroup(
            mark = "02",
            role = BarRole.STIRRUP,
            diameterMm = 8,
            count = 25,
            shapeCode = BbsShapeCode.STIRRUP_RECT,
            shapeParams = BbsShapeParams(a = 220.0, b = 520.0)
        )

        val row1 = BbsEngine.generateRow("B1", groupBottom, membersCount = 2)
        assertEquals("B1", row1.memberMark)
        assertEquals("01", row1.barMark)
        assertEquals(8, row1.totalBarCount) // 2 members * 4 bars
        assertEquals(5000.0, row1.cutLengthMm, 0.01)
        assertEquals(40.0, row1.totalLengthM, 0.01) // 8 * 5.0m

        val row2 = BbsEngine.generateRow("B1", groupStirrups, membersCount = 2)
        assertEquals(50, row2.totalBarCount) // 2 * 25
        // The link is 1657.9115 mm, not the 1680 mm the flat max(10db, 100 mm) tail gave: hand working is in
        // `test BbsShapeParams cut length calculations` above, and this pin is here so the row carries it too.
        assertEquals(1657.9115, row2.cutLengthMm, 0.01)
        assertEquals(82.896, row2.totalLengthM, 0.01) // 50 * 1.6579115 m

        val totals = BbsEngine.computeTotals(listOf(row1, row2), concreteVolumeM3 = 1.5)
        assertTrue(totals.totalWeightKg > 0)
        assertEquals(2, totals.diameterSummaries.size)
        assertEquals(8, totals.diameterSummaries[0].diameterMm) // phi 8
        assertEquals(16, totals.diameterSummaries[1].diameterMm) // phi 16
        assertTrue(totals.steelRatioKgPerM3 > 0)
    }

    @Test
    fun `test ElementReinforcementLayout invariants G1 G2 G3 G4`() {
        val groupMain = BarGroup("01", BarRole.MAIN_BOTTOM, 16, 4, shapeParams = BbsShapeParams(a = 5000.0))
        val groupTop = BarGroup("02", BarRole.MAIN_TOP, 12, 2, shapeParams = BbsShapeParams(a = 5000.0))
        val groupStirrup = BarGroup("03", BarRole.STIRRUP, 8, 25, shapeCode = BbsShapeCode.STIRRUP_RECT, shapeParams = BbsShapeParams(a = 220.0, b = 520.0))

        val cuts = listOf(
            SectionCut("1-1", 0.0, "Left Support", 300.0, 600.0, listOf("02", "03"), providedAsMm2 = 600.0, requiredAsMm2 = 500.0),
            SectionCut("2-2", 2500.0, "Mid Span", 300.0, 600.0, listOf("01", "03"), providedAsMm2 = 804.0, requiredAsMm2 = 700.0),
            SectionCut("3-3", 5000.0, "Right Support", 300.0, 600.0, listOf("02", "03"), providedAsMm2 = 600.0, requiredAsMm2 = 500.0)
        )

        val details = listOf(
            DetailSpec("D1", "Stirrup Hook Detail", "ALWAYS", listOf("03"))
        )

        val layout = BbsEngine.buildLayout(
            elementTitle = "Simply Supported Beam",
            memberMark = "B1",
            caseKey = "BEAM_SIMPLE_RECT",
            coverMm = 40.0,
            membersCount = 1,
            concreteVolumeM3 = 0.9,
            groups = listOf(groupMain, groupTop, groupStirrup),
            cuts = cuts,
            details = details
        )

        assertTrue(layout.validateG1()) // Exactly 3 cuts: 1-1, 2-2, 3-3
        assertTrue(layout.validateG2()) // All marks present in schedule
        assertTrue(layout.validateG3()) // All 3 cuts providedAs >= requiredAs
        assertTrue(layout.validateG4()) // Total weight matches sum of row weights
        assertEquals(3, layout.cuts.size)
        assertEquals(3, layout.schedule.size)
    }
}
