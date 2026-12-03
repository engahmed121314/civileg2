package com.civileg.core.util

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.time.ExperimentalTime

/**
 * Pure-Kotlin replacements for JVM-only APIs so :core compiles on every
 * Kotlin Multiplatform target (Android, HarmonyOS ohosArm64/ohosX64).
 *
 * [fmt] covers exactly the format verbs used in this module: %.Nf, %d, %s, %%.
 * Anything else in the pattern is copied through literally.
 * Rounding matches java.util.Formatter (HALF_UP) for the value ranges used here.
 */
fun fmt(pattern: String, vararg args: Any?): String {
    val sb = StringBuilder(pattern.length + 16)
    var argIndex = 0
    var i = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c == '%' && i + 1 < pattern.length) {
            when (val n = pattern[i + 1]) {
                '%' -> { sb.append('%'); i += 2; continue }
                'd' -> { sb.append((args[argIndex++] as Number).toLong()); i += 2; continue }
                's' -> { sb.append(args[argIndex++]); i += 2; continue }
                '.' -> {
                    var j = i + 2
                    var decimals = 0
                    var hasDigits = false
                    while (j < pattern.length && pattern[j].isDigit()) {
                        decimals = decimals * 10 + (pattern[j] - '0'); j++; hasDigits = true
                    }
                    if (hasDigits && j < pattern.length && pattern[j] == 'f') {
                        sb.append((args[argIndex++] as Number).toDouble().formatFixed(decimals))
                        i = j + 1
                        continue
                    }
                }
            }
        }
        sb.append(c)
        i++
    }
    return sb.toString()
}

private fun Double.formatFixed(decimals: Int): String {
    if (isNaN()) return "NaN"
    if (isInfinite()) return if (this > 0) "Infinity" else "-Infinity"
    val negative = this < 0 || (this == 0.0 && 1 / this < 0)
    val scale = 10.0.pow(decimals)
    val rounded = floor(abs(this) * scale + 0.5)
    val intPart = (rounded / scale).toLong()
    val sb = StringBuilder()
    if (negative) sb.append('-')
    sb.append(intPart)
    if (decimals > 0) {
        sb.append('.')
        val frac = (rounded % scale).toLong().toString()
        for (k in frac.length until decimals) sb.append('0')
        sb.append(frac)
    }
    return sb.toString()
}

/** Pure-Kotlin System.currentTimeMillis() for shared code. */
@OptIn(ExperimentalTime::class)
fun currentTimeMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()
