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
        repeat(100_000) {   // scientific range (outside 1e-4..1e9), where the original uses Formatter's shortest digits
            val v = (r.nextDouble() - 0.5) * Math.pow(10.0, r.nextInt(-40, 40).toDouble())
            if (original(v) != UnitConversionFormat.format(v)) { mismatches++; if (bad.size < 5) bad += "$v: ${original(v)} vs ${UnitConversionFormat.format(v)}" }
        }
        println("PARITY mismatches=$mismatches / 200000 $bad")
        assertTrue(mismatches == 0, "too many format mismatches: $mismatches $bad")
    }
}

private fun originalSci(value: Double, digits: Int): String {
    val bd = BigDecimal(value).round(MathContext(digits, java.math.RoundingMode.HALF_UP))
    val a = Math.abs(bd.toDouble())
    if (a >= 1e-4 && a < 1e10) return bd.stripTrailingZeros().toPlainString()
    val unscaled = bd.unscaledValue().abs().toString().trimEnd('0').ifEmpty { "0" }
    val exp = bd.precision() - bd.scale() - 1
    val mant = if (unscaled.length > 1) unscaled[0] + "." + unscaled.substring(1) else unscaled
    return String.format(Locale.ROOT, "%s%se%s%02d", if (bd.signum() < 0) "-" else "", mant, if (exp < 0) "-" else "+", Math.abs(exp))
}

class ScientificFormatParityTest {
    @Test fun exactDigitsMatchBigDecimal() {
        val r = Random(3)
        repeat(50_000) {
            val v = Math.abs(r.nextDouble()) * Math.pow(10.0, r.nextInt(-30, 30).toDouble())
            val bd = BigDecimal(v).stripTrailingZeros()
            val (d, e) = exactDigits(v)
            assertEquals(bd.unscaledValue().toString(), d, "digits v=$v")
            assertEquals(bd.precision() - bd.scale() - 1, e, "exp v=$v")
        }
        for (v in listOf(Double.MIN_VALUE, Double.MAX_VALUE, 0.5, 1e-300, 4.9e-324, 1.7976931348623157e308)) {
            val bd = BigDecimal(v).stripTrailingZeros(); val (d, e) = exactDigits(v)
            assertEquals(bd.unscaledValue().toString(), d); assertEquals(bd.precision() - bd.scale() - 1, e)
        }
    }

    @Test fun formatMatchesOriginalForAllDigitCounts() {
        val r = Random(11); var bad = 0; val ex = mutableListOf<String>()
        val ties = listOf(0.5, 1.5, 2.5, 0.125, 0.375, 1234567.5, 99999.5, 9.5, 0.99999999995, 9999999999.5, 1e10, 0.0001, 0.00009999999999, 123456789012.0)
        val values = ties + List(40_000) { (r.nextDouble() - 0.5) * Math.pow(10.0, r.nextInt(-12, 16).toDouble()) }
        for (v in values) if (v != 0.0) for (digits in listOf(1, 3, 8, 10, 12, 15)) {
            val mine = ScientificEvaluator.format(v, digits)
            if (mine != originalSci(v, digits)) { bad++; if (ex.size < 5) ex += "v=$v digits=$digits mine=$mine orig=${originalSci(v, digits)}" }
        }
        println("SCIPARITY mismatches=$bad $ex")
        assertEquals(0, bad, ex.toString())
    }
}
