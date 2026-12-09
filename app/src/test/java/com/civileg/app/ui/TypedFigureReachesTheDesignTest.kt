package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The parser accepts Arabic-Indic digits, a comma that groups thousands, and exponent notation. The consequence that
 * matters is not the parse: it is that a figure typed that way now reaches the design.
 *
 * These tests go through the page's own field function, [num], and then design with what it returns, which is the
 * same path a typed field takes. They assert the designs, not the numbers the parser produced. If a typed figure
 * ever read as zero again, the Arabic and the ASCII designs would part company here.
 */
class TypedFigureReachesTheDesignTest {
    private val engine = testCalculatorEngine()

    private fun beam(typedDeadLoad: String) = engine.designBeam(
        width = 250.0, height = 600.0, span = 5.0, fcu = 25.0, fy = 360.0,
        deadLoad = typedDeadLoad.num("dead load"), liveLoad = 10.0, preferredDiameter = 16,
        code = DesignCode.ECP
    )

    private fun column(typedAxialLoad: String) = engine.designColumn(
        width = 400.0, depth = 400.0, pu = typedAxialLoad.num("axial load"),
        fcu = 30.0, fy = 360.0, code = DesignCode.ECP
    )

    @Test fun aFigureTypedInArabicIndicDigitsDesignsTheSameBeamAsTheSameFigureInAscii() {
        val ascii = beam("25")
        val arabic = beam("\u0662\u0665")
        assertEquals("25 typed in Arabic-Indic digits must design what 25 typed in ASCII designs", ascii, arabic)
        assertNotEquals("and it must not design the beam a zero designs", beam("0"), arabic)
    }

    @Test fun aFigureTypedInExponentNotationDesignsTheSameBeamAsTheFigureItStandsFor() {
        assertEquals("2.5e1 is 25, so it must design what 25 designs", beam("25"), beam("2.5e1"))
    }

    @Test fun aCommaGroupedFigureDesignsTheSameColumnAsTheSameFigureUngrouped() {
        assertEquals("1,500 is fifteen hundred kilonewtons, so it must design what 1500 designs",
            column("1500"), column("1,500"))
    }
}
