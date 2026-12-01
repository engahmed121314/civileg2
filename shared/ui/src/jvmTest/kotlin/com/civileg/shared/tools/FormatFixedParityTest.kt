package com.civileg.shared.tools

import java.util.Locale
import kotlin.random.Random
import kotlin.test.*

class FormatFixedParityTest {
    private fun javaFmt(v: Double, d: Int, g: Boolean) = String.format(Locale.US, if (g) "%,.${d}f" else "%.${d}f", v)

    @Test fun edgeCases() {
        val vs = listOf(0.0, -0.0, 0.5, 1.5, 2.5, 0.05, 0.15, 0.25, 0.35, 1.005, 2.675, 999.95, 999999.5, 0.04, -0.04, -0.05, 1e-7, 123456789.987654321,
            1e15, 1e21, 12345.0, 0.1 + 0.2, Double.MAX_VALUE, 9.999, 99.995, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
        for (v in vs) for (d in 0..4) for (g in listOf(false, true)) {
            if (v.isNaN() || v.isInfinite()) { assertEquals(javaFmt(v, d, g), formatFixed(v, d, g)); continue }
            assertEquals(javaFmt(v, d, g), formatFixed(v, d, g), "v=$v d=$d g=$g")
        }
    }

    @Test fun randomMatchesJvm() {
        val r = Random(7); var bad = 0; val ex = mutableListOf<String>()
        repeat(300_000) {
            val v = (r.nextDouble() - 0.5) * Math.pow(10.0, r.nextInt(-6, 12).toDouble())
            val d = r.nextInt(0, 4); val g = r.nextBoolean()
            if (javaFmt(v, d, g) != formatFixed(v, d, g)) { bad++; if (ex.size < 5) ex += "$v d=$d g=$g java=${javaFmt(v, d, g)} mine=${formatFixed(v, d, g)}" }
        }
        println("FIXEDPARITY mismatches=$bad / 300000 $ex")
        assertEquals(0, bad, ex.toString())
    }
}
