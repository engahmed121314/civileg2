package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 Eq 4-12-a, item ج: when the applied moment is not above
 * Pu(applied) x e_min the section may be designed by the approximate expression
 * Pu = 0.35 fcu (Ac - Asc) + 0.67 fy Asc, and the larger of that demand and the diagram's governs.
 *
 * 300 x 300, fcu 30, fy 400, Pu 2000 kN, no entered moment. Eq 4-12-a needs
 * (2 000 000 - 0.35 x 30 x 90 000) / (0.67 x 400 - 0.35 x 30) = 1 055 000 / 257.5 = 4097 mm2, and the interior
 * maximum is 3600 mm2. The page must say both numbers and name the clause, not "increase the section".
 */
class EcpColumnAxialDemandMessageTest {

    @Test
    fun theSentenceNamesTheClauseTheDemandAndTheMaximum() {
        val r = ECPColumn(ColumnPosition.INTERIOR)
            .calculateReinforcement(30.0, 400.0, 300.0, 300.0, 2000.0, 0.0, 0.0, LoadCombination.DEAD_LIVE)

        val sentence = r.warningsEn.firstOrNull { it.contains("Eq 4-12-a") }
        assertTrue("a warning names Eq 4-12-a, not only the steel limit: ${r.warningsEn}", sentence != null)
        assertTrue("the sentence carries the demand: $sentence", sentence!!.contains("4097"))
        assertTrue("and the maximum that forbids it: $sentence", sentence.contains("3600"))

        // The area carried through is the larger of the two demands, which is what the code says.
        assertEquals("the required area is the Eq 4-12-a demand, not the cap", 4097.0, r.astRequired, 1.0)
    }
}
