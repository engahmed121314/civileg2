package com.civileg.shared.tools

import java.math.BigDecimal
import java.math.MathContext
import java.util.Locale
import kotlin.random.Random
import kotlin.test.*

/** Original app implementation, copied verbatim, as the oracle for the multiplatform version. */
private fun original(value: Double): String {
    if (!value.isFinite()) return "-"
    if (value == 0.0) return "0"
    val a = Math.abs(value)
    return if (a >= 1e-4 && a < 1e9) BigDecimal(value).round(MathContext(8)).stripTrailingZeros().toPlainString()
    else String.format(Locale.ROOT, "%.7e", value)
}

class FormatParityTest {
    @Test fun fixedCases() {
        for (v in listOf(1.0, 0.5, 25.4, 0.3048, 1e-4, 9.99999999e-5, 1e9, 999999999.5, 1234567.891, 1.0E-10, 6.02e23,
            -3.5, -0.00012345678, 0.1 + 0.2, 99999999.5, 0.99999999999, 1e-300, Double.MAX_VALUE, Double.MIN_VALUE)) {
            assertEquals(original(v), UnitConversionFormat.format(v), "value=$v")
        }
        for (v in listOf(Double.NaN, Double.POSITIVE_INFINITY, 0.0)) assertEquals(original(v), UnitConversionFormat.format(v))
    }

    @Test fun randomValuesMatchOriginal() {
        val r = Random(42)
        var mismatches = 0
        val bad = mutableListOf<String>()
        repeat(200_000) {
            val v = (r.nextDouble() - 0.5) * Math.pow(10.0, r.nextInt(-14, 14).toDouble())
            if (original(v) != UnitConversionFormat.format(v)) { mismatches++; if (bad.size < 5) bad += "$v: ${original(v)} vs ${UnitConversionFormat.format(v)}" }
        }
        println("PARITY mismatches=$mismatches / 200000 $bad")
        assertTrue(mismatches <= 20, "too many format mismatches: $mismatches $bad")
    }
}
