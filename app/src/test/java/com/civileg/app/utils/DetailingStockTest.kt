package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 12 m stock rule: bars longer than the stock are cut into segments with code lap splices.
 * ECP 203-2025 4-2-5-4-4-1 (cube fcu, lap 1.3 x lb); SBC 304-CR-2018 Table 25.5.2.1 for f'c.
 */
class DetailingStockTest {

    @Test
    fun ecpDevelopmentLengthMatchesEq466() {
        // ECP 203-2025 clause 4-2-5-1, Eq. 4-66/4-67: fbu = 0.3 x sqrt(30/1.5) = 1.3416; Ld = 0.75 x (400/1.15) / (4 x 1.3416) x 16
        val ld = ElementDxfDrawings.Detailing.ldEcp(16.0, 400.0, 30.0, false)
        assertEquals(777.8, ld, 0.5)
        // Top bar takes eta = 1.3
        assertEquals(ld * 1.3, ElementDxfDrawings.Detailing.ldEcp(16.0, 400.0, 30.0, true), 0.5)
        // Minimum: greater of 40 db and 300 mm (weak steel / strong concrete drives the formula low)
        assertEquals(40.0 * 25.0, ElementDxfDrawings.Detailing.ldEcp(25.0, 240.0, 60.0, false), 1e-9)
    }

    @Test
    fun shortBarsAndUnknownStrengthsAreNotSplit() {
        assertNull(ElementDxfDrawings.Detailing.stockSplit(11000.0, 16.0, 400.0, 30.0, 0.0, false))
        assertNull(ElementDxfDrawings.Detailing.stockSplit(13000.0, 16.0, 400.0, 0.0, 0.0, false))
        assertNull(ElementDxfDrawings.Detailing.stockSplit(12000.0, 16.0, 400.0, 30.0, 0.0, false))
    }

    @Test
    fun aThirteenMetreBarBecomesTwoSegmentsWithOneLap() {
        val sp = ElementDxfDrawings.Detailing.stockSplit(13000.0, 16.0, 400.0, 30.0, 0.0, false)!!
        assertEquals(1, sp.laps)
        assertEquals(1011.1, sp.lapMm, 1.0)
        assertEquals(2, sp.segments.size)
        assertEquals(12000.0, sp.segments[0], 1e-9)
        assertTrue(sp.segments.all { it <= ElementDxfDrawings.Detailing.STOCK_MM })
        // coverage: segments minus laps x lap = required length
        assertEquals(13000.0, sp.totalCutMm - sp.laps * sp.lapMm, 1e-6)
        assertEquals(1, sp.spliceCentres.size)
        assertEquals(12000.0 - sp.lapMm / 2.0, sp.spliceCentres[0], 1e-6)
    }

    @Test
    fun longBarsTakeAsManyLapsAsNeeded() {
        val sp = ElementDxfDrawings.Detailing.stockSplit(36000.0, 16.0, 400.0, 30.0, 0.0, false)!!
        assertEquals(3, sp.laps)
        assertEquals(4, sp.segments.size)
        assertTrue(sp.segments.all { it <= ElementDxfDrawings.Detailing.STOCK_MM })
        assertEquals(36000.0, sp.totalCutMm - sp.laps * sp.lapMm, 1e-6)
    }

    @Test
    fun panelPrintsTheStockBreakdownUnderTheShape() {
        val sp = ElementDxfDrawings.Detailing.stockSplit(14960.0, 12.0, 400.0, 30.0, 0.0, false)!!
        val shape = ElementDxfDrawings.BarShape("1", listOf(0.0 to 0.0, 14960.0 to 0.0), 12.0, 150.0, 27, cutMm = sp.totalCutMm, stock = sp)
        val dxf = DxfExporter().renderToString(com.civileg.app.utils.DxfDrawable { ex ->
            ElementDxfDrawings.barShapesPanel(ex, 0.0, 4000.0, 3000.0, 4000.0, listOf(shape), "BAR SHAPES")
        })
        assertTrue(dxf.contains("STOCK 12 m: 12000 + "))
        assertTrue(dxf.contains("LAP x"))
        // Schedule shows the real cut (segments + laps), not the bare bar length
        assertTrue(dxf.contains(fmt(sp.totalCutMm)))
    }

    private fun fmt(v: Double): String = Math.round(v).toString()

    @Test
    fun ldEcpDelegatesToTheCanonicalImplementation() {
        // Detailing.ldEcp is a one-line delegate: identical value to RcDevelopmentLength.ecpTension.
        val viaDetailing = ElementDxfDrawings.Detailing.ldEcp(16.0, 400.0, 30.0, true)
        val canonical = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTension(30.0, 400.0, 16.0, true).length
        assertEquals(canonical, viaDetailing, 1e-9)
    }

    @Test
    fun lapEcpDelegatesToTheCanonicalImplementation() {
        // Detailing.lapEcp is a one-line delegate: identical value to RcDevelopmentLength.ecpTensionLap with the
        // same inputs the calc path passes (area ratio and lapped fraction not known, so the 1.3 Ld case).
        val ld = ElementDxfDrawings.Detailing.ldEcp(16.0, 400.0, 30.0, true)
        val viaDetailing = ElementDxfDrawings.Detailing.lapEcp(16.0, 400.0, 30.0, true)
        val canonical = com.civileg.app.domain.calculations.beam.RcDevelopmentLength.ecpTensionLap(ld, null, null)
        assertEquals(canonical, viaDetailing, 1e-9)
        assertEquals(1.3 * ld, viaDetailing, 1e-9)
    }

    @Test
    fun ecpStockWireIgnoresOtherCodesMissingStrengthsAndShortBars() {
        assertEquals(null to null, ElementDxfDrawings.Detailing.ecpStockWire("SBC", "1", 13000.0, 16.0, 400.0, 30.0, false))
        assertEquals(null to null, ElementDxfDrawings.Detailing.ecpStockWire("ECP", "1", 11000.0, 16.0, 400.0, 30.0, false))
        assertEquals(null to null, ElementDxfDrawings.Detailing.ecpStockWire("ECP", "1", 13000.0, 16.0, 0.0, 30.0, false))
        assertEquals(null to null, ElementDxfDrawings.Detailing.ecpStockWire("ECP", "1", 13000.0, 16.0, 400.0, 0.0, false))
    }

    @Test
    fun ecpStockWireSplitsLongEcpBars() {
        val (sp, warn) = ElementDxfDrawings.Detailing.ecpStockWire("ECP", "1", 13000.0, 16.0, 400.0, 30.0, false)
        assertNull(warn)
        assertEquals(1, sp!!.laps)
        assertEquals(13000.0, sp.totalCutMm - sp.laps * sp.lapMm, 1e-6)
    }

    @Test
    fun ecpStockWireWarnsAndDoesNotLapBarsOver32Mm() {
        val (sp, warn) = ElementDxfDrawings.Detailing.ecpStockWire("ECP", "2", 13000.0, 40.0, 400.0, 30.0, false)
        // No lapped schedule for Ø40: the warning sends the fabricator to welded or mechanical splices.
        assertNull(sp)
        assertTrue(warn!!.contains("4-2-5-4-4-1"))
        assertTrue(warn.contains("NOT COMPUTED"))
        assertTrue(warn.contains("MARK 2"))
        // Ø32 itself still laps: the limit is OVER 32 mm.
        val (sp32, warn32) = ElementDxfDrawings.Detailing.ecpStockWire("ECP", "1", 13000.0, 32.0, 400.0, 30.0, false)
        assertNull(warn32)
        assertTrue(sp32!!.laps > 0)
    }

    @Test
    fun sbcPathIsUnchanged() {
        val sp = ElementDxfDrawings.Detailing.stockSplit(13000.0, 16.0, 400.0, 0.0, 25.0, false)!!
        val old = ElementDxfDrawings.Detailing.withLaps(13000.0, 16.0, 400.0, 25.0, false)
        assertEquals(old.first, sp.totalCutMm, 1e-9)
        assertEquals(old.second, sp.laps)
    }
}
