package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.*
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

class SteelWarehouseOutputsTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val col = SteelSectionType.ISection(h = 300.0, bf = 300.0, tf = 14.0, tw = 8.5, grade = SteelGrade.ST37, customName = "COL")
    private val raf = SteelSectionType.ISection(h = 330.0, bf = 160.0, tf = 11.5, tw = 7.5, grade = SteelGrade.ST37, customName = "RAF")

    private fun run(span: Double = 20.0, live: Double = 0.5) = engine.designSteelWarehouse(
        SteelWarehouseInputs(span = span, length = 60.0, eaveHeight = 6.0, ridgeHeight = 7.0, baySpacing = 6.0,
            liveLoad = live, overrideColumnSection = col, overrideRafterSection = raf)
    )

    @Test fun takeoffIsRealPerMemberWeightNotFiftyFifty() {
        val r = run()
        val c = r.materialTakeoff.entries.first { it.key.startsWith("Columns") }.value
        val f = r.materialTakeoff.entries.first { it.key.startsWith("Rafters") }.value
        // 11 frames (60 m / 6 m + 1); columns 2 x 6 m each; hand: area*7850 kg/m3
        assertEquals(2 * 6.0 * col.area * 7850.0 / 1e9 * 11, c, 1e-9)
        assertNotEquals(c, f, 1e-6)
        val sum = r.materialTakeoff.values.sum()
        assertEquals(r.totalWeight, sum, 1e-9)
        assertTrue(r.materialTakeoff.keys.any { it.contains("COL") })
    }

    @Test fun overloadedUtilizationIsNotClampedTo1_5() {
        val r = run(span = 40.0, live = 20.0)
        assertTrue(r.mainFrame.utilizationMoment > 1.5)
    }

    @Test fun noInventedConnections() {
        val r = run()
        // An empty connection list proves nothing on its own: this analysis designs no connection, so the list is
        // empty whether the run happened or not. The total and the takeoff are what it does produce.
        assertTrue("the analysis has to have run: total weight ${r.totalWeight} t", r.totalWeight > 0.0)
        assertTrue("and produced its takeoff", r.materialTakeoff.isNotEmpty())
        // Empty because the result says so, not because nothing filled it.
        assertTrue("the result has to declare connections undesigned: ${r.notDesigned}",
            r.notDesigned.any { it.contains("Connections") })
        assertTrue("no connection may be reported without a design behind it", r.connections.isEmpty())
    }
}

class SteelWarehouseFootingTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private fun inp(q: Double?) = SteelWarehouseInputs(span = 20.0, length = 60.0, eaveHeight = 6.0, ridgeHeight = 7.0,
        baySpacing = 6.0, deadLoad = 0.25, liveLoad = 0.5, allowableSoilBearingKnM2 = q)

    @Test fun noSoilBearingMeansNotIssued() {
        val f = engine.designSteelWarehouse(inp(null)).footingPreliminary!!
        assertFalse(f.issued)
    }

    @Test fun planSizeFollowsHandFormula() {
        val r = engine.designSteelWarehouse(inp(200.0))
        val f = r.footingPreliminary!!
        // hand: (D.L 0.25 + cladding 0.15 + L.L 0.5) * 6 * 10 = 54 kN gravity + steel share (tons*9.80665/11)/2
        // The cladding layer now enters the dead load the frame and the footing are designed on, so the 45 kN
        // this line used to carry was the same formula on a dead load that left the cladding out.
        val p = 54.0 + r.totalWeight * 9.80665 / 11 / 2
        assertEquals(p, f.serviceLoadPerColumnKn, 1e-9)
        val side = Math.ceil(Math.sqrt(p / 200.0) * 1000 / 50) * 50
        assertEquals(side, f.squareSideMm, 1e-9)
        // lower bearing must give a larger footing
        assertTrue(engine.designSteelWarehouse(inp(100.0)).footingPreliminary!!.squareSideMm > f.squareSideMm)
    }
}

class SteelWarehouseBracingTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private fun inp(h: Double?, bays: List<Int>? = null) = SteelWarehouseInputs(span = 20.0, length = 60.0, eaveHeight = 6.0,
        ridgeHeight = 7.0, baySpacing = 6.0, deadLoad = 0.25, liveLoad = 0.5, bracedBays = bays, bracingLateralLoadKn = h,
        overrideBraceSection = SteelSectionType.CSection(h = 160.0, bf = 65.0, tf = 7.5, tw = 5.5, grade = SteelGrade.ST37, customName = "C 160"))

    @Test fun geometryWeightAndForceFollowHandValues() {
        val b = engine.designSteelWarehouse(inp(30.0)).bracing!!
        // hand: L = sqrt(36+36) = 8.485281, angle = 45 deg, 10 bays
        assertEquals(8.485281374, b.lengthM, 1e-6)
        assertEquals(45.0, b.angleDeg, 1e-9)
        // C 160: A = 2*65*7.5 + (160-15)*5.5 = 1772.5 mm2 -> 13.914125 kg/m
        assertEquals(1772.5, b.areaMm2, 1e-9)
        assertEquals(13.9141, b.weightKgM, 1e-4)
        assertEquals(listOf(1, 10), b.bracedBays)
        assertTrue(b.usedDefaultBays)
        assertEquals(8, b.braceCount)                       // 2 bays x 2 walls x 2 diagonals
        assertEquals(13.914125 * 8.485281374 * 8, b.totalWeightKg, 1e-3)   // = 944.5 kg
        // N = 30 / cos45 = 42.4264 kN
        assertEquals(42.42640687, b.braceForceKn!!, 1e-6)
    }

    @Test fun noEnteredLoadMeansNoForceIsComputed() {
        val b = engine.designSteelWarehouse(inp(null)).bracing!!
        assertNull(b.braceForceKn)
        // audit-D sweep: the line no longer carries a not-assessed label; it says the force is not computed.
        assertTrue(b.lines.any { it.contains("Brace force: not computed") })
    }

    @Test fun userBracedBaysAndInvalidBays() {
        assertEquals(12, engine.designSteelWarehouse(inp(null, listOf(1, 5, 10))).bracing!!.braceCount)
        assertFalse(engine.designSteelWarehouse(inp(null, listOf(11))).bracing!!.issued)
    }

    private fun aci(h: Double?, fy: Double?, fu: Double?, ae: Double?, code: com.civileg.app.domain.entities.DesignCode = com.civileg.app.domain.entities.DesignCode.ACI) =
        inp(h).copy(code = code, braceFyMpa = fy, braceFuMpa = fu, braceNetAreaMm2 = ae)

    @Test fun aiscD2TensionCheckFollowsHandValues() {
        val b = engine.designSteelWarehouse(aci(30.0, 250.0, 400.0, 1500.0)).bracing!!
        // hand: yield 0.90 x 250 x 1772.5 / 1000 = 398.8125 kN; rupture 0.75 x 400 x 1500 / 1000 = 450 kN; N = 42.4264 kN
        assertEquals("PASS", b.tensionCheck)
        assertEquals(42.42640687 / 398.8125, b.tensionUtilisation!!, 1e-9)
        assertEquals("FAIL", engine.designSteelWarehouse(aci(400.0, 250.0, 400.0, 1500.0)).bracing!!.tensionCheck)
        // rupture governs when Ae is small: 0.75 x 400 x 1000 / 1000 = 300 kN
        assertEquals(42.42640687 / 300.0, engine.designSteelWarehouse(aci(30.0, 250.0, 400.0, 1000.0)).bracing!!.tensionUtilisation!!, 1e-9)
    }

    @Test fun aiscD2NotAssessedWithoutInputsOrForOtherCodes() {
        assertNull(engine.designSteelWarehouse(aci(30.0, 250.0, 400.0, null)).bracing!!.tensionCheck)
        assertNull(engine.designSteelWarehouse(aci(30.0, null, 400.0, 1500.0)).bracing!!.tensionCheck)
        assertNull(engine.designSteelWarehouse(aci(30.0, 250.0, 400.0, 1500.0, com.civileg.app.domain.entities.DesignCode.SBC)).bracing!!.tensionCheck)
        assertNull(engine.designSteelWarehouse(aci(30.0, 250.0, 400.0, 5000.0)).bracing!!.tensionCheck)   // Ae > Ag
        assertNull(engine.designSteelWarehouse(aci(null, 250.0, 400.0, 1500.0)).bracing!!.tensionCheck)
    }

    @Test fun ecp205LrfdTensionAndSlendernessFollowHandValues() {
        val ecp = com.civileg.app.domain.entities.DesignCode.ECP
        val b = engine.designSteelWarehouse(aci(30.0, 250.0, 400.0, 1500.0, ecp)).bracing!!
        // ECP 205 LRFD 2008 3.1.1: phi 0.85 yield = 0.85 x 250 x 1772.5 / 1000 = 376.65625 kN; phi 0.70 fracture = 0.70 x 400 x 1500 / 1000 = 420 kN
        assertEquals("PASS", b.tensionCheck)
        assertEquals(42.42640687 / 376.65625, b.tensionUtilisation!!, 1e-9)
        // fracture governs with a small net area: 0.70 x 400 x 1000 / 1000 = 280 kN
        assertEquals(42.42640687 / 280.0, engine.designSteelWarehouse(aci(30.0, 250.0, 400.0, 1000.0, ecp)).bracing!!.tensionUtilisation!!, 1e-9)
        // Table 2.3: tension members 300; L/r = 8485.28 / 13.96 = 607.9 -> FAIL
        assertEquals("FAIL", b.slendernessCheck)
        assertNull(engine.designSteelWarehouse(aci(30.0, 250.0, 400.0, 1500.0)).bracing!!.slendernessCheck)   // American selection: no slenderness limit compared
    }
}

class SteelWarehouseHonestStateTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private fun base() = SteelWarehouseInputs(span = 20.0, length = 60.0, eaveHeight = 6.0, ridgeHeight = 7.0, baySpacing = 6.0, deadLoad = 0.25, liveLoad = 0.5)

    @Test fun noDefaultColumnPurlinOrBraceSection() {
        val r = engine.designSteelWarehouse(base())
        assertNull(r.mainFrame.columnSection)
        assertNull(r.secondaryMembers.purlinSection)
        assertNull(r.secondaryMembers.bracingSection)
        assertFalse(r.bracing!!.issued)
        // The takeoff has to exist before its silence about Columns and Purlins means anything: an empty map has no
        // key starting with either name either.
        assertTrue("the takeoff must exist for its silence to mean anything", r.materialTakeoff.isNotEmpty())
        assertTrue(r.materialTakeoff.keys.none { it.startsWith("Columns") || it.startsWith("Purlins") })
    }

    @Test fun windIsAlwaysListedAsNotDesignedAndSpeedIsNotUsed() {
        val a = engine.designSteelWarehouse(base())
        val b = engine.designSteelWarehouse(base().copy(windSpeedKmh = 200.0))
        assertTrue(a.notDesigned.any { it.startsWith("Wind: NOT DESIGNED") })
        assertEquals(a.mainFrame.maxMoment, b.mainFrame.maxMoment, 0.0)
        assertEquals(a.totalWeight, b.totalWeight, 0.0)
    }

    @Test fun failingCheckGivesFailVerdictEvenWithNotDesignedItems() {
        val r = engine.designSteelWarehouse(base().copy(span = 40.0, liveLoad = 20.0))
        assertFalse(r.safetyStatus)
        assertTrue(r.notDesigned.isNotEmpty())
    }
}

class SteelWarehouseBraceIssueTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))
    private val c160 = SteelSectionType.CSection(h = 160.0, bf = 65.0, tf = 7.5, tw = 5.5, grade = SteelGrade.ST37, customName = "C 160")
    private fun inp(code: DesignCode, h: Double?, fy: Double?, fu: Double?, ae: Double?) = SteelWarehouseInputs(span = 20.0, length = 60.0, eaveHeight = 6.0,
        ridgeHeight = 7.0, baySpacing = 6.0, code = code, overrideBraceSection = c160, bracingLateralLoadKn = h, braceFyMpa = fy, braceFuMpa = fu, braceNetAreaMm2 = ae)

    @Test fun selectingASectionAloneDoesNotIssue() {
        val b = engine.designSteelWarehouse(inp(DesignCode.ACI, null, null, null, null)).bracing!!
        assertFalse(b.issued); assertNotNull(b.reason)
    }
    @Test fun aiscPassIssuesAndFailDoesNot() {
        assertTrue(engine.designSteelWarehouse(inp(DesignCode.ACI, 30.0, 250.0, 400.0, 1500.0)).bracing!!.issued)
        assertFalse(engine.designSteelWarehouse(inp(DesignCode.ACI, 400.0, 250.0, 400.0, 1500.0)).bracing!!.issued)
    }
    @Test fun ecpNeedsTensionAndSlendernessAndSbcNeverIssues() {
        // C 160 slenderness L/r = 607.9 > 300 -> not issued even though tension passes
        assertFalse(engine.designSteelWarehouse(inp(DesignCode.ECP, 30.0, 250.0, 400.0, 1500.0)).bracing!!.issued)
        assertFalse(engine.designSteelWarehouse(inp(DesignCode.SBC, 30.0, 250.0, 400.0, 1500.0)).bracing!!.issued)
    }
    @Test fun weightIsLabelledPartialAndCostNotIssued() {
        val r = engine.designSteelWarehouse(inp(DesignCode.ACI, null, null, null, null))
        assertEquals("rafters only", r.weightBasis)
        assertNull(r.estimatedTotalCost); assertNull(r.costPerM2)
        assertTrue(r.notDesigned.any { it.startsWith("Cost: NOT ISSUED") })
    }
    @Test fun snowNoteIsScopedToCode() {
        val sbc = engine.designSteelWarehouse(inp(DesignCode.SBC, null, null, null, null).copy(snowLoad = 1.0)).notDesigned
        val ecp = engine.designSteelWarehouse(inp(DesignCode.ECP, null, null, null, null).copy(snowLoad = 1.0)).notDesigned
        assertTrue(sbc.any { it.contains("not applicable to KSA") })
        assertTrue(ecp.none { it.contains("not applicable to KSA") } && ecp.any { it.startsWith("Snow: NOT DESIGNED") })
    }
}

class SteelWarehouseAngleBraceTest {
    @Test fun angleMinPrincipalRMatchesHandAndCatalog() {
        // hand (two-rectangle model, L100x100x10): A = 1900 mm2, Ix = Iy = 1,800,044 mm4, Ixy = -1,065,789 mm4,
        // Imin = 1,800,044 - 1,065,789 = 734,254 mm4, r = sqrt(734254 / 1900) = 19.658 mm (catalog 1.95 cm)
        assertEquals(19.6583, com.civileg.app.domain.calculations.steel.WarehouseBracing.angleMinPrincipalR(100.0, 100.0, 10.0), 1e-3)
    }

    @Test fun angleBraceSlendernessUsesPrincipalAxis() {
        val engine = CalculatorEngine(mockk(relaxed = true))
        val l = SteelSectionType.LSection(legA = 100.0, legB = 100.0, thickness = 10.0, grade = SteelGrade.ST37, customName = "L 100x100x10")
        val b = engine.designSteelWarehouse(SteelWarehouseInputs(span = 20.0, length = 60.0, eaveHeight = 6.0, ridgeHeight = 7.0, baySpacing = 6.0,
            code = DesignCode.ECP, overrideBraceSection = l)).bracing!!
        // L = 8485.281 mm, r = 19.6583 mm -> 431.65 (the x-axis r of 30.78 mm would wrongly give 275.7 and PASS)
        assertEquals(8485.281374 / 19.6583, b.slenderness!!, 1e-2)
        assertEquals("FAIL", b.slendernessCheck)
    }
}
