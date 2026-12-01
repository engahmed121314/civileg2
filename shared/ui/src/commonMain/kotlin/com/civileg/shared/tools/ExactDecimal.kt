package com.civileg.shared.tools

/**
 * Exact decimal expansion of a finite non-negative double, in common code (replaces `BigDecimal(double)`).
 * Returns the significant digits (no leading zeros, trailing zeros trimmed) and the decimal exponent of the first digit.
 * value = d1.d2d3... x 10^exp10, exactly.
 */
internal fun exactDigits(a: Double): Pair<String, Int> {
    require(a.isFinite() && a >= 0.0)
    if (a == 0.0) return "0" to 0
    val bits = a.toBits()
    val expBits = ((bits ushr 52) and 0x7FF).toInt()
    val frac = bits and ((1L shl 52) - 1)
    val m: Long; val e: Int
    if (expBits == 0) { m = frac; e = -1074 } else { m = frac or (1L shl 52); e = expBits - 1075 }
    // Little-endian base-1e9 limbs.
    var limbs = ArrayList<Long>()
    var t = m
    while (t > 0) { limbs.add(t % BASE); t /= BASE }
    var scale = 0
    if (e >= 0) {
        var left = e
        while (left > 0) { val s = minOf(left, 26); mul(limbs, 1L shl s); left -= s }
    } else {
        var left = -e
        scale = left
        while (left > 0) { val s = minOf(left, 12); var f = 1L; repeat(s) { f *= 5 }; mul(limbs, f); left -= s }
    }
    val sb = StringBuilder()
    sb.append(limbs.last())
    for (i in limbs.size - 2 downTo 0) sb.append(limbs[i].toString().padStart(9, '0'))
    val all = sb.toString()
    return all.trimEnd('0').ifEmpty { "0" } to (all.length - 1 - scale)
}

private const val BASE = 1_000_000_000L

private fun mul(limbs: ArrayList<Long>, f: Long) {
    var carry = 0L
    for (i in limbs.indices) {
        val v = limbs[i] * f + carry
        limbs[i] = v % BASE
        carry = v / BASE
    }
    while (carry > 0) { limbs.add(carry % BASE); carry /= BASE }
}
