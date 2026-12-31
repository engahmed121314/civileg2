package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One ACI column, both front doors, on the effective length the two of them form.
 *
 * A user reaches an ACI column design two ways: the columns page, which calls [CalculatorEngine.designColumn], and the
 * advanced column page, which calls [ACIAdvancedColumn.designAdvancedColumn]. On this code the two doors used to form
 * different lengths for the same braced column: the columns page takes He = Ho, the clear height, because ACI has no
 * end-ratio formula on that path, while the advanced page averaged its two end factors and clamped the result to
 * 0.5..1.0, so a fixed-ended column came back at k = 0.65 and 65 per cent of the length the other door used. Two
 * numbers for one member, and nothing red anywhere.
 *
 * WHAT PINNED IT: ACI 318M-14 6.6.4.4.3 - "For nonsway members, k shall be permitted to be taken as 1.0, and for sway
 * members, k shall be at least 1.0" - with the commentary to that clause recommending 1.0 for a braced member and
 * saying a lower value has to come from a frame analysis with Ec per 19.2.2 and I per 6.6.3.1.1. The advanced page
 * runs no such analysis, so 1.0 is both the value the clause permits and the only one that page can support.
 *
 * WHAT IS COMPARED, and it is one number: the effective length. Both results carry it in mm - the columns page as
 * ColumnResult.slendernessEffectiveLengthMm, the advanced page as AdvancedColumnResult.effectiveLength - so the two
 * doors are compared on the quantity the disagreement was about, and not on a ratio that would need both doors to
 * agree on r as well.
 *
 * THE SWAY CASE IS THE OTHER HALF OF THE SAME CLAUSE. 1.0 is the floor there, not the answer, so the chart stays: a
 * frame-end column must still come out longer than its clear height, and this test asserts the length the advanced
 * page reports is the chart factor's own product rather than a second 1.0. The chart factor itself is the LARGER of the
 * two end factors, which is the convention ECP and SBC already use in this app: a cantilever is free at one end, and
 * averaging that end away understates He, and with it the slenderness and the second-order moment.
 */
class AciColumnFrontDoorsAgreeTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private val heightM = 3.5
    private val heightMm = heightM * 1000.0

    /** The columns page: ACI, braced, one clear height. On this code it forms He = the clear height. */
    private fun ordinaryBraced() = engine.designColumn(
        width = 300.0,
        depth = 600.0,
        pu = 1500.0,
        mx = 90.0,
        my = 45.0,
        fcu = 30.0,
        fy = 420.0,
        code = DesignCode.ACI,
        clearHeight = heightMm,
        autoIncludeSelfWeight = false,
        bracing = ColumnBracing.Braced,
        // The end ratios are ECP inputs and are ignored on this code; they are passed so that the fixture is the same
        // call shape the columns page makes, and so that nothing here can drift into an ECP path.
        alpha1 = 10.0,
        alpha2 = 10.0,
        columnPosition = EcpColumnRules.Position.MIDDLE
    )

    /** The advanced page, on the same member and the same clear height. */
    private fun advanced(top: EndCondition, bottom: EndCondition) = ACIAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(300.0, 600.0),
        fcu = 30.0,
        fy = 420.0,
        axialLoad = 1500.0,
        momentX = 90.0,
        momentY = 45.0,
        unsupportedLength = heightM,
        endConditions = ColumnEndConditions(topCondition = top, bottomCondition = bottom),
        connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun fixedEndedBracedColumn_formsTheSameEffectiveLengthThroughBothDoors() {
        val ordinary = ordinaryBraced()
        val advanced = advanced(EndCondition.FIXED, EndCondition.FIXED)

        // The columns page's own answer first, so that a failure below says which door moved rather than only that the
        // two disagree.
        assertEquals(
            "the columns page forms He = the clear height on ACI; it reported a different length",
            heightMm,
            ordinary.slendernessEffectiveLengthMm,
            1e-6
        )
        assertEquals(
            "a fixed-ended braced ACI column must give the same He through both doors: the columns page reported " +
                "${ordinary.slendernessEffectiveLengthMm} mm and the advanced page ${advanced.effectiveLength} mm",
            ordinary.slendernessEffectiveLengthMm,
            advanced.effectiveLength,
            1e-6
        )
    }

    @Test
    fun swayFrame_stillTakesTheChartAndNotASecondOne() {
        val ends = ColumnEndConditions(topCondition = EndCondition.FREE, bottomCondition = EndCondition.FIXED)
        val (chartFactor, isSway) = ACIAdvancedColumn().calculateEffectiveLengthFactor(ends)

        assertTrue("a free end is a sway member; the door called it braced", isSway)
        assertTrue(
            "6.6.4.4.3 puts k at 1.0 or more for a sway member; the chart gave $chartFactor",
            chartFactor > 1.0
        )
        // 2.0, the free end's own factor, because the governing end is the one that sways. Averaging it with the 0.65 at
        // the fixed end would give 1.325 and an He of 4637.5 mm on this 3.5 m member - a length 34 per cent short of the
        // cantilever's, on the member whose free end is the reason it is a sway member at all.
        assertEquals("the governing end sets k, not the average of the two", 2.0, chartFactor, 1e-9)
        assertEquals("and He is that factor's own product", 7000.0, chartFactor * heightMm, 1e-6)

        val advanced = advanced(EndCondition.FREE, EndCondition.FIXED)
        assertEquals(
            "a sway member takes the chart factor, not 1.0: expected $chartFactor x $heightMm mm",
            chartFactor * heightMm,
            advanced.effectiveLength,
            1e-6
        )
        assertTrue(
            "a sway column's He must be longer than its clear height; the advanced page reported " +
                "${advanced.effectiveLength} mm against a clear height of $heightMm mm",
            advanced.effectiveLength > heightMm
        )
    }
}
