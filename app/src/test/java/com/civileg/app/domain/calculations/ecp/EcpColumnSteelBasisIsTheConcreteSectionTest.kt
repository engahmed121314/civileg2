package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * ECP 203-2025 6-4-7's percentages are of the concrete section, and a circle's concrete section is the circle.
 *
 * The clause, as printed: "الحد الأدنى للتسليح الطولي 0.80% من مساحة المقطع المطلوب... على ألا يقل عن 0.60% من مساحة
 * المقطع الفعلي" - not less than 0.80 per cent of the required section and not less than 0.60 per cent of the actual
 * one - and for the ceiling, "لا تتجاوز القيم التالية من مساحة مقطع العمود الخرساني" - not more than these values of the
 * area of the column's concrete section. The section it names is the concrete section of the column, which for a
 * circular column is pi D^2 / 4. It says nothing about the rectangular envelope, and it prints no separate rule for a
 * circle's minimum or maximum: the spiral rule in (أ-٢), 1 per cent of the gross section, is the one that is written
 * for a circle, and it says "مساحة القطاع الكلي" - the gross section - the same area.
 *
 * The engine was handing this method (D, D) and taking width x depth, which is the square the circle is not: on a
 * 250 mm circle it asked for 2 500 mm2 at 4 per cent against the 1 963 the circle holds, so the ceiling accepted steel
 * the clause does not allow. The square case must return exactly what it returned before, and it does: for a
 * rectangular section the concrete area is width x depth, unchanged.
 */
class EcpColumnSteelBasisIsTheConcreteSectionTest {

    private val engine = ECPColumn(40.0)
    private val fcu = 30.0
    private val fy = 420.0

    private fun design(width: Double, depth: Double, loadKn: Double, circular: Boolean) =
        engine.calculateReinforcement(
            fcu = fcu, fy = fy, width = width, depth = depth,
            axialLoad = loadKn, momentX = 0.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = circular
        )

    @Test
    fun `a circular column's minimum is a percentage of the circle, not of the square around it`() {
        val d = 250.0
        // A light load, so the minimum governs and the number asserted is the minimum itself.
        val r = design(d, d, loadKn = 200.0, circular = true)
        val circle = PI * d * d / 4.0
        assertEquals("6-4-7 (أ) at 0.80 per cent of the concrete section",
            0.008 * circle, r.astRequired, 1.0)
        assertTrue("and it is not the 500 mm2 the square around the circle would ask",
            kotlin.math.abs(r.astRequired - 0.008 * d * d) > 1.0)
    }

    @Test
    fun `a square column's minimum is unchanged, at zero point eight per cent of width times depth`() {
        val side = 250.0
        val r = design(side, side, loadKn = 200.0, circular = false)
        assertEquals("the square's concrete area is width x depth, as before",
            0.008 * side * side, r.astRequired, 1.0)
    }
}
