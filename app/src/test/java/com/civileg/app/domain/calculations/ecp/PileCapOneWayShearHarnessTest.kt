package com.civileg.app.domain.calculations.ecp

import org.junit.Test
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * Harness for the pile-cap one-way shear check at the pile perimeter.
 *
 * It prints, for each cap, the stress the engine computed, both capacities (the old 0.316 sqrt(fcu/gamma_c) punching
 * stress and the corrected 0.16 sqrt(fcu/gamma_c) one-way stress), the utilization against each, and the engine's own
 * isSafe. Run it on the base commit and again on fix/pilecap-oneway-shear: the only thing that differs between the two
 * runs is which capacity the engine applied, so the isSafe column is the before and the after.
 *
 * Nothing here asserts a verdict: the point is the printed numbers.
 */
class PileCapOneWayShearHarnessTest {

    private val engine = ECPFooting()

    private fun case(label: String, fcu: Double, fy: Double, piles: Int, dia: Double, columnLoad: Double, pileLoad: Double) {
        val r = engine.designPileCap(fcu, fy, pileLoad, piles, dia, columnLoad)
        val t = r.requiredThickness
        val d = t - 50.0 - 10.0
        val perimeter = PI * dia
        val perPile = columnLoad / piles
        val stress = perPile * 1000.0 / (perimeter * d)
        val oldCap = 0.316 * sqrt(fcu / 1.5)
        val newCap = 0.16 * sqrt(fcu / 1.5)
        val warn = r.warnings.any { it.contains("قص الركيزة") }
        println(
            "CASE $label: piles=$piles D=$dia load=$columnLoad fcu=$fcu | t=${t.toInt()} d=${d.toInt()} " +
                "perPile=${"%.0f".format(perPile)} | stress=${"%.4f".format(stress)} MPa | " +
                "oldCap=${"%.4f".format(oldCap)} util=${"%.3f".format(stress / oldCap)} " +
                "newCap=${"%.4f".format(newCap)} util=${"%.3f".format(stress / newCap)} | " +
                "engineIsSafe=${r.isSafe} pileShearWarning=$warn"
        )
    }

    @Test
    fun `print the three pile caps`() {
        case("A four piles D600 3000 kN", 30.0, 420.0, 4, 600.0, 3000.0, 800.0)
        case("B two piles D400 1200 kN", 30.0, 420.0, 2, 400.0, 1200.0, 700.0)
        case("C four piles D600 2500 kN fcu 25", 25.0, 420.0, 4, 600.0, 2500.0, 700.0)
    }
}
