package com.civileg.shared.tools

/**
 * Display format for converted values, multiplatform version of the app's UnitConversionFormat.
 * 8 significant digits, plain notation for 1e-4 <= |v| < 1e9, otherwise "%.7e" style ("1.2345678e-05").
 *
 * Difference from the JVM original: rounds the shortest-repr decimal digits of the double (HALF_UP) instead of the
 * exact binary expansion. They differ only when the shortest digits are an exact tie at digit 9. See the jvmTest parity test.
 */
object UnitConversionFormat {
    private const val SIG = 8
    private const val PLAIN_MIN = 1e-4
    private const val PLAIN_MAX = 1e9

    fun format(value: Double): String {
        if (!value.isFinite()) return "-"
        if (value == 0.0) return "0"
        val a = kotlin.math.abs(value)
        val (digits, exp10) = roundedDigits(a, SIG)   // value = 0.d1d2... * 10^(exp10+1) i.e. d1.d2... * 10^exp10
        val sign = if (value < 0) "-" else ""
        return if (a >= PLAIN_MIN && a < PLAIN_MAX) sign + plain(digits.trimEnd('0').ifEmpty { "0" }, exp10)
        else sign + sci(digits.padEnd(SIG, '0'), exp10)
    }

    /** Significant digits (exactly [n], HALF_UP) and the decimal exponent of the first digit. */
    internal fun roundedDigits(a: Double, n: Int): Pair<String, Int> {
        // Parse Kotlin's shortest repr: "123.456", "1.0E-5", "1.234E10".
        val s = a.toString()
        val ePos = s.indexOfFirst { it == 'E' || it == 'e' }
        val mant = if (ePos >= 0) s.substring(0, ePos) else s
        var exp = if (ePos >= 0) s.substring(ePos + 1).toInt() else 0
        val dot = mant.indexOf('.')
        val intPart = if (dot >= 0) mant.substring(0, dot) else mant
        val frac = if (dot >= 0) mant.substring(dot + 1) else ""
        var all = intPart + frac
        exp += intPart.length - 1
        val lead = all.indexOfFirst { it != '0' }
        all = all.substring(lead)
        exp -= lead
        if (all.length <= n) return all.padEnd(n, '0') to exp
        val round = all[n] >= '5'
        var kept = all.substring(0, n).toCharArray()
        if (round) {
            var i = n - 1
            while (i >= 0) {
                if (kept[i] == '9') { kept[i] = '0'; i-- } else { kept[i] = kept[i] + 1; break }
            }
            if (i < 0) { return ("1" + "0".repeat(n - 1)) to exp + 1 }
        }
        return kept.concatToString() to exp
    }

    private fun plain(d: String, exp: Int): String = when {
        exp >= 0 -> {
            val intLen = exp + 1
            if (d.length <= intLen) d.padEnd(intLen, '0') else d.substring(0, intLen) + "." + d.substring(intLen)
        }
        else -> "0." + "0".repeat(-exp - 1) + d
    }

    private fun sci(d: String, exp: Int): String {
        val e = kotlin.math.abs(exp).toString().padStart(2, '0')
        return d[0] + "." + d.substring(1) + "e" + (if (exp < 0) "-" else "+") + e
    }
}
