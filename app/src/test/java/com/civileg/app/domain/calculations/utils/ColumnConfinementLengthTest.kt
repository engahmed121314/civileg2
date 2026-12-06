package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.7.5.1: the confinement length l_o is the greatest of the member depth at the joint
 * face, one-sixth of the clear span, and 450 mm. There is no 6db term in that clause.
 */
class ColumnConfinementLengthTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun confinementLengthIsTheColumnDepthWhereItGoverns() {
        // 300 x 600, clear height 3000: depth 600, clear span / 6 = 500, 450. Greatest is 600.
        // The old max(6db, 450) returned 450 here, 150 mm short of the clause.
        val r = engine.designColumn(
            width = 300.0, depth = 600.0, pu = 1500.0, mx = 60.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.SBC, clearHeight = 3000.0, isSeismic = true
        )
        assertTrue("l_o should be 600, was ${r.confinementLength}",
            kotlin.math.abs(r.confinementLength - 600.0) < 1e-6)
    }

    @Test
    fun confinementLengthTakesTheClearSpanSixthWhereItGoverns() {
        // clear height 4800: clear span / 6 = 800, against depth 600 and 450. Greatest is 800.
        val r = engine.designColumn(
            width = 300.0, depth = 600.0, pu = 1500.0, mx = 60.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.SBC, clearHeight = 4800.0, isSeismic = true
        )
        assertTrue("l_o should be 800, was ${r.confinementLength}",
            kotlin.math.abs(r.confinementLength - 800.0) < 1e-6)
    }

    @Test
    fun confinementLengthKeepsThe450FloorForAShallowShortColumn() {
        // 300 x 300, clear height 2000: depth 300, clear span / 6 = 333.3, 450. Greatest is 450.
        val r = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 900.0, mx = 40.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.SBC, clearHeight = 2000.0, isSeismic = true
        )
        assertTrue("l_o should be 450, was ${r.confinementLength}",
            kotlin.math.abs(r.confinementLength - 450.0) < 1e-6)
    }
}
