package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The combined footing drawing takes its bar numbers from the record, not from the label the record prints.
 *
 * The page read the label back with a regular expression. Where the label and the fields agree - which is every record
 * the current engine writes - the two agree, so nothing on the page moves. Where they disagree the drawing used to
 * follow the label; it now follows the design. The second case reproduces what the old parse returns for the same
 * record, so the difference is in the case and not only in a commit message.
 */
class CombinedFootingDrawnBarsTest {

    private fun record(
        longLabel: String = "8Ø16", longCount: Int = 0, longDia: Int = 0,
        transLabel: String = "6Ø12", transCount: Int = 0, transDia: Int = 0,
        topLabel: String = "0", topCount: Int = 0, topDia: Int = 0,
        longTopAs: Double = 0.0,
        longSpacing: Double = 0.0, transSpacing: Double = 0.0
    ) = CombinedFootingResult(
        footingLength = 6.0, footingWidth = 2.0, footingThickness = 500.0, effectiveDepth = 425.0,
        qMax = 180.0, qMin = 120.0, centroidFromCol1 = 3.0,
        longBottomAs = 12.0, longTopAs = longTopAs,
        longBottomBars = longLabel, longTopBars = topLabel, transBottomBars = transLabel,
        transBottomAs = 6.0, concreteVolume = 6.0, steelWeight = 400.0,
        // Named because the constructor requires them with no default (ECPCombinedFooting.kt:56-57). The fixture was
        // written without them and the patch went red on Compile - the one file I had not compiled was the one that
        // was wrong, so the whole domain is compiled against this fixture now.
        oneWayShearVu = 320.0, oneWayShearVc = 480.0,
        oneWayShearSafe = true, punchingCol1Safe = true, punchingCol2Safe = true, isSafe = true,
        warnings = emptyList(),
        longBottomBarCount = longCount, longBottomBarDia = longDia,
        transBottomBarCount = transCount, transBottomBarDia = transDia,
        longTopBarCount = topCount, longTopBarDia = topDia,
        longBottomBarSpacing = longSpacing, transBottomBarSpacing = transSpacing
    )

    /** What the page did before this change: the numbers out of the label. */
    private fun oldParse(label: String): List<Int> =
        Regex("\\d+").findAll(label).map { it.value.toInt() }.toList()

    @Test
    fun `the drawing takes the count and diameter the engine placed`() {
        val bars = combinedFootingDrawnBars(record(longCount = 10, longDia = 20, transCount = 7, transDia = 16))
        assertEquals("long count comes from the record", 10, bars.longCount)
        assertEquals("long diameter comes from the record", 20.0, bars.longDia, 1e-9)
        assertEquals("transverse count comes from the record", 7, bars.transCount)
        assertEquals("transverse diameter comes from the record", 16.0, bars.transDia, 1e-9)
    }

    @Test
    fun `a label that disagrees with the record no longer decides the drawing`() {
        // The label says 8 of 16; the design placed 10 of 20. The old parse returned 8 and 16 - the label's numbers.
        val r = record(longLabel = "8Ø16", longCount = 10, longDia = 20)
        val old = oldParse(r.longBottomBars)
        assertEquals("what the old parse read", listOf(8, 16), old)
        val bars = combinedFootingDrawnBars(r)
        assertEquals("the drawing follows the record, not the label", 10, bars.longCount)
        assertEquals("and the record's diameter", 20.0, bars.longDia, 1e-9)
    }

    @Test
    fun `a record written before the fields existed keeps the numbers the page used`() {
        val bars = combinedFootingDrawnBars(record(longCount = 0, longDia = 0, transCount = 0, transDia = 0))
        assertEquals("the long row falls back to 8 of 16", 8, bars.longCount)
        assertEquals(16.0, bars.longDia, 1e-9)
        assertEquals("the transverse row falls back to 6 of 12", 6, bars.transCount)
        assertEquals(12.0, bars.transDia, 1e-9)
    }

    @Test
    fun `the pitches are the ones the engine placed, not the page's derivation`() {
        // The long row is spread across the footing WIDTH (ECPCombinedFooting.kt:449) and the transverse row along its
        // LENGTH (:461). The page divided the length by the long count and the width by the transverse count, clamped
        // to 100..250 - so the two rows' pitches were swapped as well as clamped.
        val bars = combinedFootingDrawnBars(record(longCount = 10, longSpacing = 205.6, transCount = 31, transSpacing = 195.0))
        assertEquals("the long pitch is the engine's", 205.6, bars.longSpacingMm!!, 1e-9)
        assertEquals("the transverse pitch is the engine's", 195.0, bars.transSpacingMm!!, 1e-9)
        // For the same record the page derived (6000-150)/9 = 650 -> clamped to 250 for the long row, and
        // (2000-150)/30 = 61.7 -> clamped to 100 for the transverse row.
        val derivedLong = ((6000.0 - 150.0) / 9.0).coerceIn(100.0, 250.0)
        val derivedTrans = ((2000.0 - 150.0) / 30.0).coerceIn(100.0, 250.0)
        assertEquals("what the page drew for the long row", 250.0, derivedLong, 1e-9)
        assertEquals("what the page drew for the transverse row", 100.0, derivedTrans, 1e-9)
    }

    @Test
    fun `a record with no spacing recorded reports none, so the caller states its fallback`() {
        val bars = combinedFootingDrawnBars(record(longSpacing = 0.0, transSpacing = 0.0))
        assertEquals("no recorded long pitch", null, bars.longSpacingMm)
        assertEquals("no recorded transverse pitch", null, bars.transSpacingMm)
    }

    @Test
    fun `the top row is drawn only when the design has top steel`() {
        val withoutTop = combinedFootingDrawnBars(record(longTopAs = 0.0, topCount = 4, topDia = 16))
        assertEquals("no top steel in the design means no top row drawn", 0, withoutTop.topCount)
        val withTop = combinedFootingDrawnBars(record(longTopAs = 5.0, topCount = 4, topDia = 16))
        assertEquals(4, withTop.topCount)
        assertEquals(16.0, withTop.topDia, 1e-9)
    }
}
