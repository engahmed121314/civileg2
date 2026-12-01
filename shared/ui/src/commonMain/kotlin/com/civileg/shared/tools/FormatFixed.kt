package com.civileg.shared.tools

/**
 * Multiplatform replacement for `String.format(Locale.US, "%.Nf" / "%,.Nf", v)`, the most common JVM-only call in the app.
 * Rounds the shortest-repr decimal digits HALF_UP, as java.util.Formatter does. Proven against the JVM by a parity test
 * (jvmTest FormatFixedParityTest); keep that test when changing this file.
 */
fun formatFixed(v: Double, decimals: Int, grouping: Boolean = false): String {
    require(decimals >= 0) { "decimals" }
    if (v.isNaN()) return "NaN"
    if (v.isInfinite()) return if (v > 0) "Infinity" else "-Infinity"
    val negative = v < 0 || (v == 0.0 && 1.0 / v < 0)
    val (digits, exp) = shortestDigits(kotlin.math.abs(v))
    val intDigits: String
    val frac: String
    if (digits == "0") { intDigits = "0"; frac = "" }
    else if (exp >= 0) { intDigits = digits.take(exp + 1).padEnd(exp + 1, '0'); frac = digits.drop(exp + 1) }
    else { intDigits = "0"; frac = "0".repeat(-exp - 1) + digits }
    val f = frac.padEnd(decimals + 1, '0')
    var num = (intDigits + f.take(decimals)).toCharArray()
    if (f[decimals] >= '5') {
        var i = num.size - 1
        while (i >= 0) { if (num[i] == '9') { num[i] = '0'; i-- } else { num[i] = num[i] + 1; break } }
        if (i < 0) num = charArrayOf('1') + num
    }
    val s = num.concatToString()
    var ip = s.dropLast(decimals)
    val fp = s.takeLast(decimals)
    if (grouping) ip = ip.reversed().chunked(3).joinToString(",").reversed()
    return (if (negative) "-" else "") + ip + (if (decimals > 0) ".$fp" else "")
}

/** Shortest decimal digits of a non-negative double (no padding) and the decimal exponent of the first digit. "0" for zero. */
internal fun shortestDigits(a: Double): Pair<String, Int> {
    if (a == 0.0) return "0" to 0
    val s = a.toString()
    val ePos = s.indexOfFirst { it == 'E' || it == 'e' }
    val mant = if (ePos >= 0) s.substring(0, ePos) else s
    var exp = if (ePos >= 0) s.substring(ePos + 1).toInt() else 0
    val dot = mant.indexOf('.')
    val ip = if (dot >= 0) mant.substring(0, dot) else mant
    val fp = if (dot >= 0) mant.substring(dot + 1) else ""
    var all = ip + fp
    exp += ip.length - 1
    val lead = all.indexOfFirst { it != '0' }
    all = all.substring(lead).trimEnd('0').ifEmpty { "0" }
    exp -= lead
    return all to exp
}
