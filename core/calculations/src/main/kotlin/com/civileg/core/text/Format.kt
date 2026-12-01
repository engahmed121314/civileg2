package com.civileg.core.text

/*
 * Multiplatform replacement for the JVM-only String.format family, with Locale.US semantics
 * (the app has always formatted numbers with Western digits and '.', see LocaleHelper).
 *
 * Importing `com.civileg.core.text.format` makes both call shapes used in the engines resolve here:
 *     "%.2f kN".format(x)            -> String.format(vararg) extension
 *     String.format("%.2f", x)       -> String.Companion.format
 * Supported conversions: %s %S %d %x %X %f %e %E %% %n, flags - 0 + space comma, width, precision.
 * Anything else throws IllegalArgumentException, the way java.util.Formatter rejects it.
 * FormatParityTest compares every supported shape against java.util.Formatter(Locale.US);
 * keep that test when changing this file.
 */

fun String.format(vararg args: Any?): String = formatUs(this, args)

fun String.Companion.format(format: String, vararg args: Any?): String = formatUs(format, args)

internal fun formatUs(fmt: String, args: Array<out Any?>): String {
    val sb = StringBuilder()
    var i = 0
    var next = 0
    while (i < fmt.length) {
        val c = fmt[i]
        if (c != '%') { sb.append(c); i++; continue }
        i++
        require(i < fmt.length) { "Format specifier '%' at end of: $fmt" }
        // optional explicit index: %1$s
        var j = i
        while (j < fmt.length && fmt[j].isDigit()) j++
        var index = -1
        if (j < fmt.length && fmt[j] == '$' && j > i) { index = fmt.substring(i, j).toInt() - 1; i = j + 1 }
        var left = false; var zero = false; var plus = false; var space = false; var group = false
        loop@ while (i < fmt.length) {
            when (fmt[i]) {
                '-' -> left = true
                '0' -> zero = true
                '+' -> plus = true
                ' ' -> space = true
                ',' -> group = true
                else -> break@loop
            }
            i++
        }
        var width = -1
        j = i
        while (j < fmt.length && fmt[j].isDigit()) j++
        if (j > i) { width = fmt.substring(i, j).toInt(); i = j }
        var precision = -1
        if (i < fmt.length && fmt[i] == '.') {
            i++
            j = i
            while (j < fmt.length && fmt[j].isDigit()) j++
            require(j > i) { "Bad precision in: $fmt" }
            precision = fmt.substring(i, j).toInt(); i = j
        }
        require(i < fmt.length) { "Incomplete format specifier in: $fmt" }
        val conv = fmt[i]; i++
        if (conv == '%') { sb.append(pad("%", width, left, false)); continue }
        if (conv == 'n') { sb.append('\n'); continue }
        val arg = if (index >= 0) args[index] else { require(next < args.size) { "Missing argument for %$conv in: $fmt" }; args[next++] }
        val body: String = when (conv) {
            's' -> { val s = arg.toString(); if (precision >= 0) s.take(precision) else s }
            'S' -> { val s = arg.toString().uppercase(); if (precision >= 0) s.take(precision) else s }
            'd' -> {
                val n: Long = when (arg) {
                    is Int -> arg.toLong(); is Long -> arg; is Short -> arg.toLong(); is Byte -> arg.toLong()
                    else -> throw IllegalArgumentException("%d needs an integer, got ${arg?.let { it::class.simpleName }}")
                }
                signed(n < 0, if (n < 0) (if (n == Long.MIN_VALUE) "9223372036854775808" else (-n).toString()) else n.toString(), group, plus, space, zero, width, left)
            }
            'x', 'X' -> {
                val h = when (arg) {
                    is Int -> arg.toUInt().toString(16); is Long -> arg.toULong().toString(16)
                    is Short -> (arg.toInt() and 0xFFFF).toString(16); is Byte -> (arg.toInt() and 0xFF).toString(16)
                    else -> throw IllegalArgumentException("%$conv needs an integer, got ${arg?.let { it::class.simpleName }}")
                }
                val t = if (conv == 'X') h.uppercase() else h
                if (zero && !left && width > t.length) t.padStart(width, '0') else t
            }
            'f', 'e', 'E' -> {
                val d: Double = when (arg) {
                    is Double -> arg; is Float -> arg.toDouble()
                    else -> throw IllegalArgumentException("%$conv needs a floating-point value, got ${arg?.let { it::class.simpleName }}")
                }
                if (d.isNaN()) pad("NaN", width, left, false)
                else if (d.isInfinite()) pad(if (d > 0) (if (plus) "+Infinity" else "Infinity") else "-Infinity", width, left, false)
                else {
                    val neg = d < 0 || (d == 0.0 && 1.0 / d < 0)
                    val prec = if (precision < 0) 6 else precision
                    val mag = if (conv == 'f') fixedMagnitude(kotlin.math.abs(d), prec) else expMagnitude(kotlin.math.abs(d), prec, conv == 'E')
                    signed(neg, if (conv == 'f' && group) groupInt(mag) else mag, false, plus, space, zero, width, left)
                }
            }
            else -> throw IllegalArgumentException("Unsupported conversion %$conv in: $fmt")
        }
        sb.append(pad(body, width, left, false))
    }
    return sb.toString()
}

private fun pad(s: String, width: Int, left: Boolean, @Suppress("UNUSED_PARAMETER") unused: Boolean): String =
    if (width <= s.length) s else if (left) s.padEnd(width) else s.padStart(width)

private fun signed(neg: Boolean, mag: String, group: Boolean, plus: Boolean, space: Boolean, zero: Boolean, width: Int, left: Boolean): String {
    val m = if (group) groupInt(mag) else mag
    val sign = if (neg) "-" else if (plus) "+" else if (space) " " else ""
    return if (zero && !left && width > sign.length + m.length) sign + m.padStart(width - sign.length, '0') else sign + m
}

private fun groupInt(s: String): String {
    val dot = s.indexOf('.')
    val ip = if (dot >= 0) s.substring(0, dot) else s
    val rest = if (dot >= 0) s.substring(dot) else ""
    // 'e' form has no grouping; callers only pass fixed or integer text here
    return ip.reversed().chunked(3).joinToString(",").reversed() + rest
}

/** Shortest decimal digits of a non-negative double and the decimal exponent of the first digit. "0" for zero. */
private fun shortestDigits(a: Double): Pair<String, Int> {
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

/** Non-negative value as "int.frac" with [decimals] places, rounding the shortest-repr digits HALF_UP like java.util.Formatter. */
internal fun fixedMagnitude(a: Double, decimals: Int): String {
    val (digits, exp) = shortestDigits(a)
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
    val ip = s.dropLast(decimals)
    val fp = s.takeLast(decimals)
    return if (decimals > 0) "$ip.$fp" else ip
}

/** Non-negative value in Java's %e shape: d.ddde+XX (at least two exponent digits). */
internal fun expMagnitude(a: Double, decimals: Int, upper: Boolean): String {
    val (digits, exp0) = shortestDigits(a)
    var exp = exp0
    var d = if (digits == "0") "0".padEnd(decimals + 1, '0') else digits.padEnd(decimals + 2, '0')
    var mant: String
    if (digits == "0") { mant = d.take(decimals + 1); exp = 0 }
    else {
        var num = d.take(decimals + 1).toCharArray()
        if (d[decimals + 1] >= '5') {
            var i = num.size - 1
            while (i >= 0) { if (num[i] == '9') { num[i] = '0'; i-- } else { num[i] = num[i] + 1; break } }
            if (i < 0) { num = charArrayOf('1') + num.copyOf(num.size - 1); exp += 1 }
        }
        mant = num.concatToString()
    }
    val m = if (decimals > 0) mant.take(1) + "." + mant.drop(1) else mant.take(1)
    val e = (if (exp < 0) "-" else "+") + kotlin.math.abs(exp).toString().padStart(2, '0')
    return m + (if (upper) "E" else "e") + e
}
