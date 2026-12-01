package com.civileg.shared.tools

/**
 * Display format for converted values, multiplatform version of the app's UnitConversionFormat.
 * 8 significant digits, plain notation for 1e-4 <= |v| < 1e9, otherwise "%.7e" style ("1.2345678e-05").
 *
 * Rounds the exact binary expansion (ExactDecimal.kt), the same as the JVM original. See the jvmTest parity test.
 */
object UnitConversionFormat {
    private const val SIG = 8
    private const val PLAIN_MIN = 1e-4
    private const val PLAIN_MAX = 1e9

    fun format(value: Double): String {
        if (!value.isFinite()) return "-"
        if (value == 0.0) return "0"
        val a = kotlin.math.abs(value)
        val inPlain = a >= PLAIN_MIN && a < PLAIN_MAX
        // Plain path: BigDecimal(value) in the original = exact binary digits. Sci path: String.format("%.7e") = shortest digits.
        val (digits, exp10) = roundedDigits(a, SIG, exact = inPlain)   // value = 0.d1d2... * 10^(exp10+1) i.e. d1.d2... * 10^exp10
        val sign = if (value < 0) "-" else ""
        return if (inPlain) sign + plain(digits.trimEnd('0').ifEmpty { "0" }, exp10)
        else sign + sci(digits.padEnd(SIG, '0'), exp10)
    }

    /** Significant digits (exactly [n], HALF_UP on the EXACT binary value, like BigDecimal(double).round) and the exponent of the first digit. */
    internal fun roundedDigits(a: Double, n: Int, exact: Boolean = true): Pair<String, Int> {
        val (all, exp) = if (exact) exactDigits(a) else shortestDigits(a)
        if (all.length <= n) return all.padEnd(n, '0') to exp
        val kept = all.substring(0, n).toCharArray()
        if (all[n] >= '5') {
            var i = n - 1
            while (i >= 0) {
                if (kept[i] == '9') { kept[i] = '0'; i-- } else { kept[i] = kept[i] + 1; break }
            }
            if (i < 0) return ("1" + "0".repeat(n - 1)) to exp + 1
        }
        return kept.concatToString() to exp
    }

    internal fun plain(d: String, exp: Int): String = when {
        exp >= 0 -> {
            val intLen = exp + 1
            if (d.length <= intLen) d.padEnd(intLen, '0') else d.substring(0, intLen) + "." + d.substring(intLen)
        }
        else -> "0." + "0".repeat(-exp - 1) + d
    }

    internal fun sci(d: String, exp: Int): String {
        val e = kotlin.math.abs(exp).toString().padStart(2, '0')
        return d[0] + "." + d.substring(1) + "e" + (if (exp < 0) "-" else "+") + e
    }
}
