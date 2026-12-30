package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column sheet names the code the column was designed under, and the clause the lap actually came from.
 *
 * The sheet printed one fixed sentence on every column - SBC 304's two hook tables, 25.5.5.1(a) for the lap and
 * "ECP 203 column detailing: printed (6-4-7)" - so an ACI 318 column was told its laps were Saudi and its detailing
 * Egyptian, and the American code appeared nowhere on the sheet. The beam sheet branches on the code; this is the
 * same shape, and the lap half is the engine's own clause rather than a second sentence.
 *
 * SBC 304-CR-18 is ACI 318-14 clause for clause (ColumnLap.kt:14), so the ACI line is the SBC clause with that
 * relationship named, in the register ACIShearWall:220 uses.
 */
class ColumnSheetBasisTest {

    private val sbcClause = "SBC 304 25.5.5.1 with 10.7.5.2.1"

    @Test
    fun anAciColumnNamesAciAndTheSbcTextItWasReadFrom() {
        val line = ColumnSheetBasis.line(DesignCode.ACI, sbcClause)
        assertTrue("an ACI column has to name ACI 318: $line", line.contains("ACI 318 via SBC 304 25.5.5.1"))
        assertFalse("an ACI column sheet must not cite an ECP clause: $line", line.contains("ECP 203"))
        assertFalse("the lap is not claimed as SBC's own on an ACI sheet: $line", line.contains("laps SBC 304"))
    }

    @Test
    fun anSbcColumnKeepsItsOwnClause() {
        val line = ColumnSheetBasis.line(DesignCode.SBC, sbcClause)
        assertTrue("an SBC column keeps its own clause: $line", line.contains("laps SBC 304 25.5.5.1"))
        assertFalse("an SBC sheet must not name ACI: $line", line.contains("ACI"))
        assertFalse("an SBC sheet must not cite an ECP clause: $line", line.contains("ECP 203"))
    }

    @Test
    fun anEcpColumnKeepsItsOwnDetailingClause() {
        val line = ColumnSheetBasis.line(DesignCode.ECP, "ECP 203 4-2-5-4-1")
        assertTrue("an ECP column keeps its detailing clause: $line", line.contains("ECP 203 column detailing"))
        assertTrue("and its own lap clause: $line", line.contains("ECP 203 4-2-5-4-1"))
        assertFalse("an ECP sheet must not name ACI: $line", line.contains("ACI 318"))
    }

    @Test
    fun noLapAssessedClaimsNoClauseForANumberThatIsNotThere() {
        val line = ColumnSheetBasis.line(DesignCode.ACI, null)
        assertTrue("the rule is still stated: $line", line.contains("0.071 fy db"))
        assertFalse("no clause is claimed for a lap that was not assessed: $line", line.contains("25.5.5.1 with"))
    }
}
