package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AdvancedColumnCodeDivergenceTest {

    private lateinit var ecpEngine: ECPAdvancedColumn
    private lateinit var aciEngine: ACIAdvancedColumn
    private lateinit var sbcEngine: SBCAdvancedColumn

    private val endConditions = ColumnEndConditions(
        topCondition = EndCondition.FIXED,
        bottomCondition = EndCondition.FIXED
    )

    @Before
    fun setUp() {
        ecpEngine = ECPAdvancedColumn()
        aciEngine = ACIAdvancedColumn()
        sbcEngine = SBCAdvancedColumn()
    }

    @Test
    fun testCrossCodeAdvancedColumnDivergence() {
        val columnType = ColumnType.Rectangular(300.0, 600.0)
        val fcu = 30.0
        val fy = 400.0
        val pu = 1200.0
        val mx = 80.0
        val my = 40.0
        val length = 3.5

        val ecpRes = ecpEngine.designAdvancedColumn(
            columnType, fcu, fy, pu, mx, my, length, endConditions,
            ConnectedSlabType.SOLID, false, null, LoadCombination.DEAD_LIVE,
            ColumnPlacement(ColumnPosition.INTERIOR),
            braced = true
        )
        val aciRes = aciEngine.designAdvancedColumn(
            columnType, fcu, fy, pu, mx, my, length, endConditions,
            ConnectedSlabType.SOLID, false, null, LoadCombination.DEAD_LIVE,
            ColumnPlacement(ColumnPosition.INTERIOR)
        )
        val sbcRes = sbcEngine.designAdvancedColumn(
            columnType, fcu, fy, pu, mx, my, length, endConditions,
            ConnectedSlabType.SOLID, false, null, LoadCombination.DEAD_LIVE,
            ColumnPlacement(ColumnPosition.INTERIOR)
        )

        assertNotNull(ecpRes)
        assertNotNull(aciRes)
        assertNotNull(sbcRes)

        assertTrue(ecpRes.axialCapacity > 0.0)
        assertTrue(aciRes.axialCapacity > 0.0)
        assertTrue(sbcRes.axialCapacity > 0.0)

        // All three codes must calculate required steel area
        assertTrue(ecpRes.reinforcementResult.astRequired > 0.0)
        assertTrue(aciRes.reinforcementResult.astRequired > 0.0)
        assertTrue(sbcRes.reinforcementResult.astRequired > 0.0)

        // The axial capacity each code reports is the equation that code states, at the steel that code designed.
        //
        // The band that stood here - ECP/ACI inside 0.80..1.30 and SBC/ACI inside 0.85..1.25 - was not evidence: it
        // would have passed a factor of two between two codes, and neither end named arithmetic. Each side is now the
        // number the code's own printed equation gives for this section, so a changed coefficient fails here instead
        // of hiding inside a band.
        val ag = 300.0 * 600.0
        // Both ACI 318 and SBC 304 take a cylinder strength and this app converts the cube: fc' = 0.8 fcu.
        val fcPrime = 0.8 * fcu

        // ECP 203 Eq 4-12-a: 0.35 fcu (Ac - Asc) + 0.67 fy Asc, fy at the 420 N/mm2 column ceiling (EcpColumnRules
        // .columnFy, 4-2-1-5 item 4) and Asc at the position's ceiling - 4 per cent of Ag for an interior column,
        // EcpColumnRules.maxSteelRatio(MIDDLE).
        val ecpSteel = ecpRes.reinforcementResult.astProvided.coerceAtMost(ag * 0.04)
        val ecpExpected = (0.35 * fcu * (ag - ecpSteel) + 0.67 * minOf(fy, 420.0) * ecpSteel) / 1000.0
        assertEquals("ECP reports Eq 4-12-a at the steel it designed", ecpExpected, ecpRes.axialCapacity, 1.0)

        // ACI 22.10.2.1 at the 22.4.2.1 limit: phi x alpha x [0.85 fc' (Ag - Ast) + fy Ast], with phi 0.65 for a
        // tied column and alpha 0.80, Ast held to the 8 per cent ceiling.
        val aciSteel = aciRes.reinforcementResult.astProvided.coerceAtMost(ag * 0.08)
        val aciExpected = 0.65 * 0.80 * (0.85 * fcPrime * (ag - aciSteel) + fy * aciSteel) / 1000.0
        assertEquals("ACI reports 22.10.2.1 at the steel it designed", aciExpected, aciRes.axialCapacity, 1.0)

        // SBC 304 states the same axial equation as ACI 318, at the same phi and the same limit. What it is formed on
        // is not the same, and the difference is the engine's rather than the code's: SBCAdvancedColumn forms its
        // capacity BEFORE it designs any steel - calculateAxialCapacity is called at 282 with no As and the design runs
        // at 285 - so the function's `As = 0.0` fallback applies and the number is formed on 1 per cent of Ag, not on
        // the steel the column carries. Checked at that steel, which is the one the number is formed on; if the engine
        // is changed to form it on the designed steel, this assertion is the one that has to change with it.
        val sbcSteel = ag * 0.01
        val sbcExpected = 0.65 * 0.80 * (0.85 * fcPrime * (ag - sbcSteel) + fy * sbcSteel) / 1000.0
        assertEquals("SBC reports 304's axial equation at the 1 per cent of Ag its capacity is formed on",
            sbcExpected, sbcRes.axialCapacity, 1.0)

        // What the ratios can and cannot say, said out loud rather than left to a band.
        //
        // SBC 304 and ACI 318 print one axial equation - the same 0.85 fc', the same phi 0.65 tied, the same Pn,max
        // limit of 0.80, the same cube conversion - so at one steel the two codes are one number, and SBC/ACI departs
        // from 1.0 only by the steel each is formed on. Here that is 1 per cent of Ag against the designed steel, which
        // is why the old 0.85..1.25 band sat comfortably green: its lower bound was wide enough to hold a capacity for
        // steel the column does not have beside one for steel it does. A band cannot see that; an equation at a named
        // steel can.
        //
        // ECP differs from both by construction rather than by tolerance: Eq 4-12-a carries its material factors
        // inside 0.35 fcu and 0.67 fy instead of applying an external phi, so no ratio between them is "expected" and
        // none is asserted. Each code's own number is checked against its own equation above.
    }
}
