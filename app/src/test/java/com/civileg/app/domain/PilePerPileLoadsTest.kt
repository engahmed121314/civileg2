package com.civileg.app.domain

import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * PILE-LOAD-1 pin: the pile page printed the average P/n as its load per pile while the axial check was made
 * on the elastic governing pile, so the screen showed a number smaller than the one the design was made for.
 * The card now names both, and the design axial is the governing pile plus its own dragload.
 *
 * Hand calc, default page inputs (ECP, 2x2, D 600 mm, S 3.0D = 1.8 m so the piles sit at (+-0.90, +-0.90) m,
 * Sum(x^2) = 4 x 0.81 = 3.24 m2, P = 2000 kN, M = 50 kN.m):
 *   average P/n = 2000 / 4 = 500.0 kN
 *   governing pile = 500 + 50 x 0.90 / 3.24 = 500 + 13.889 = 513.889 kN
 * With a 13.5 m settling layer the governing pile's dragload is 445.321 kN (the figure the sheet test pins),
 * so the design axial is 513.889 + 445.321 = 959.209 kN: the number the axial check and the verdict use.
 */
class PilePerPileLoadsTest {
    private val noDrag = ECPPileFoundation().designPile(PileInput(settlingLayerDepth = 0.0))
    private val withDrag = ECPPileFoundation().designPile(PileInput(settlingLayerDepth = 13.5))

    @Test
    fun averageAndGoverningAreBothCarried() {
        val p = PilePerPileLoads.of(noDrag)
        assertEquals(500.0, p.averageKn, 1e-9)
        assertEquals(513.889, p.governingKn, 1e-3)
        assertTrue("the governing pile is never below the average", p.governingKn >= p.averageKn)
        assertEquals(0.0, p.dragloadKn, 1e-9)
        assertEquals(513.889, p.designAxialKn, 1e-3)
    }

    @Test
    fun designAxialIsTheGoverningPilePlusItsOwnDragloadNotTheAverage() {
        val p = PilePerPileLoads.of(withDrag)
        assertEquals(445.321, p.dragloadKn, 1e-2)
        assertEquals(959.209, p.designAxialKn, 1e-2)
        // the average route would print 500 + 445.321 = 945.321 kN, 13.889 kN short of the design basis
        assertTrue(
            "governing design axial must exceed the average route by the governing increment",
            p.designAxialKn - (p.averageKn + p.dragloadKn) > 13.0
        )
    }

    @Test
    fun aResultBuiltWithoutTheDistributionFallsBackToTheAverage() {
        val p = PilePerPileLoads.of(noDrag.copy(governingPileLoadKn = 0.0))
        assertEquals(p.averageKn, p.governingKn, 1e-9)
    }

    @Test
    fun theCardNamesBothNumbersInBothLanguages() {
        fun res(rel: String): String {
            val tried = listOf(File("src/$rel"), File("app/src/$rel"))
            return tried.firstOrNull { it.exists() }?.readText()
                ?: throw AssertionError("not found: " + tried.joinToString())
        }
        val en = res("main/res/values/strings.xml")
        val ar = res("main/res/values-ar/strings.xml")
        assertTrue(en.contains("<string name=\"pile_load_per_pile\">Load per pile (average)</string>"))
        assertTrue(ar.contains("<string name=\"pile_load_per_pile\">الحمل على الخازوق (متوسط)</string>"))
        assertTrue(en.contains("<string name=\"pile_governing_pile_load\">Governing pile load</string>"))
        assertTrue(ar.contains("<string name=\"pile_governing_pile_load\">حمل الخازوق الحاكم</string>"))
    }
}
