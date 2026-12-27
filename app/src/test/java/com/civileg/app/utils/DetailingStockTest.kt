// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The 12 m stock rule: bars longer than the stock are cut into segments with code lap splices.
 * ECP 203-2025 4-2-5-4-1 (cube fcu, lap 1.3 x lb); SBC 304-CR-2018 Table 25.5.2.1 for f'c.
 */
class DetailingStockTest {

    @Test
    fun ecpDevelopmentLengthMatchesEq466() {
        // ECP 203-2025 clause 4-2-5-4-1, Eq. 4-66/4-67: fbu = 0.3 x sqrt(30/1.5) = 1.3416; Ld = 0.75 x (400/1.15) / (4 x 1.3416) x 16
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
        assertTrue(warn!!.contains("4-2-5-4-1"))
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

    @Test
    fun stockWire_sbc_thirteenMetres_splitsWithClassB() {
        val det = ElementDxfDrawings.Detailing
        val (split, line) = det.stockWire("SBC", "1", 13_000.0, 16.0, 400.0, 30.0, 0.0, false)
        val sp = split ?: error("expected an SBC split")
        // Class B, SBC 304-CR-2018 25.5.2.1 with Table 25.5.2.1: the greater of 1.3 ld and 300 mm.
        assertEquals(maxOf(1.3 * det.ld(16.0, 400.0, 24.0, false), 300.0), sp.lapMm, 1e-9)
        assertTrue(sp.segments.size >= 2)
        assertTrue(sp.totalCutMm > 13_000.0)
        assertNotNull(line)
        assertTrue(line!!.contains("25.5.2.1"))
        assertTrue(line.contains("Class B"))
        // The row says which number was entered and which was derived, so a reader knows f'c is not typed.
        assertTrue(line.contains("0.8 x 30"))
    }

    @Test
    fun stockWire_sbc_overDia36_refusesTheLap() {
        val (split, line) = ElementDxfDrawings.Detailing.stockWire("SBC", "2", 13_000.0, 40.0, 400.0, 30.0, 0.0, false)
        assertNull(split)
        assertNotNull(line)
        assertTrue(line!!.contains("25.5.1.1"))
        assertTrue(line.contains("WELDED OR MECHANICAL"))
    }

    @Test
    fun stockWire_aci_statesTheBarAndComputesNothing() {
        val (split, line) = ElementDxfDrawings.Detailing.stockWire("ACI", "1", 13_000.0, 16.0, 420.0, 30.0, 0.0, false)
        assertNull(split)
        assertNotNull(line)
        assertTrue(line!!.contains("NO SPLICE IS COMPUTED"))
        assertTrue(line.contains("LONGER THAN THE 12 m STOCK"))
    }

    @Test
    fun stockWire_barThatFitsTheStock_saysNothing() {
        val (split, line) = ElementDxfDrawings.Detailing.stockWire("SBC", "1", 11_000.0, 16.0, 400.0, 30.0, 0.0, false)
        assertNull(split)
        assertNull(line)
    }

    @Test
    fun stockWire_ecpUnchanged() {
        val det = ElementDxfDrawings.Detailing
        val (split, line) = det.stockWire("ECP", "1", 13_000.0, 16.0, 400.0, 30.0, 0.0, false)
        val (oldSplit, oldLine) = det.ecpStockWire("ECP", "1", 13_000.0, 16.0, 400.0, 30.0, false)
        val now = split ?: error("expected an ECP split")
        val was = oldSplit ?: error("expected the ECP split to stay")
        assertEquals(was.totalCutMm, now.totalCutMm, 1e-9)
        assertEquals(was.lapMm, now.lapMm, 1e-9)
        assertNull(line)
        assertNull(oldLine)
    }
}
