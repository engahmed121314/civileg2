package com.civileg.app.domain.validation

/**
 * One home for turning what a person types into a number this app can parse.
 *
 * It existed in five places and they disagreed. The one that mattered: an ASCII comma followed by three
 * digits - "1,250" - was read as 1.25 by three of them, silently, a thousand-fold error that produced a
 * number instead of a refusal. The Arabic thousands separator U+066C was deleted by one, turned into a
 * decimal point by another, and left to fail the parse by two more.
 *
 * The rules below are deliberate and each one is here because a copy of this code got it wrong:
 *
 * 1. A separator is NEVER turned into a decimal point. The decimal separator is the dot and the Arabic
 *    decimal separator U+066B, in both forms, and nothing else. This is the rule that matters: one copy
 *    turned the Arabic comma U+060C - a punctuation mark - into a decimal point, so a typed Arabic comma
 *    silently became a decimal. A comma is never a decimal here.
 *
 * 2. A well-formed thousands grouping is accepted and stripped: a separator followed by exactly three
 *    digits, and only where the grouping repeats consistently - the first group of one to three digits,
 *    every later group of exactly three, and no separator after the decimal point. Anything else is
 *    refused rather than guessed at. "1,250" is 1250; "1,25" is not 1.25 and not 125, it is nothing.
 *
 * 3. U+2212, the minus sign a phone keyboard can produce, becomes an ASCII minus instead of being left to
 *    fail the parse. All five copies shared that blind spot.
 *
 * 4. Leading zeros are dropped, so "٠٥" and "05" both read as 5, and a bare ".5" reads as 0.5.
 *
 * A trailing exponent is kept, because FormValidator accepted one before this helper existed and dropping
 * it would refuse input the app already took: "1e3" stays 1e3.
 *
 * Everything else is refused: [canonicalNumber] returns null rather than a repaired string, because a
 * number the user did not type is worse than a refusal. Callers that must show the user what they typed
 * keep their own text; callers that must not fail loudly fall back to it.
 */
object ArabicDigits {

    private const val ARABIC_THOUSANDS = '\u066C'
    private const val ARABIC_COMMA = '\u060C'

    /**
     * The canonical Latin form of [raw], or null when it is not a number this app accepts.
     *
     * The result carries digits, at most one decimal point, an optional leading minus and an optional
     * exponent. It never carries a separator, because a separator that survived would be parsed as
     * something else by the next reader.
     */
    fun canonicalNumber(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        val latin = StringBuilder(trimmed.length)
        for (ch in trimmed) {
            when {
                ch in '\u0660'..'\u0669' -> latin.append('0' + (ch - '\u0660'))
                ch in '\u06F0'..'\u06F9' -> latin.append('0' + (ch - '\u06F0'))
                ch == '\u2212' -> latin.append('-')
                ch == '\u066B' -> latin.append('.')
                else -> latin.append(ch)
            }
        }

        var text = latin.toString()

        // An exponent is carried through untouched apart from its digits; only the mantissa is normalised.
        var exponent = ""
        val e = text.indexOfFirst { it == 'e' || it == 'E' }
        if (e >= 0) {
            exponent = text.substring(e)
            text = text.substring(0, e)
            val digits = exponent.substring(1)
            val signed = digits.removePrefix("+").removePrefix("-")
            if (signed.isEmpty() || !signed.all { it.isDigit() }) return null
        }

        val negative = text.startsWith('-')
        if (negative) text = text.substring(1)
        if (text.contains('-') || text.contains('+')) return null

        val dot = text.indexOf('.')
        if (dot != text.lastIndexOf('.')) return null
        val integerPart = if (dot >= 0) text.substring(0, dot) else text
        val fractionPart = if (dot >= 0) text.substring(dot + 1) else ""

        val integer = stripGrouping(integerPart) ?: return null
        if (fractionPart.any { !it.isDigit() }) return null
        if (integer.isEmpty() && fractionPart.isEmpty()) return null

        val integerDropped = integer.trimStart('0')
        val body = when {
            dot < 0 -> integerDropped.ifEmpty { "0" }
            integerDropped.isEmpty() -> "0.$fractionPart"
            else -> "$integerDropped.$fractionPart"
        }
        val signedBody = if (negative && body != "0") "-$body" else body
        return if (exponent.isEmpty()) signedBody else signedBody + exponent
    }

    /** [raw] parsed, or null when it is not a number. */
    fun toDoubleOrNull(raw: String): Double? =
        canonicalNumber(raw)?.toDoubleOrNull()?.takeIf { it.isFinite() }

    /**
     * Strips a well-formed grouping, or null when the grouping is malformed or uses a character that is not
     * a thousands separator at all.
     */
    private fun stripGrouping(integerPart: String): String? {
        if (integerPart.isEmpty()) return ""
        if (integerPart.contains(ARABIC_COMMA)) return null
        val separator = integerPart.firstOrNull { it == ',' || it == ARABIC_THOUSANDS }
        if (separator == null) {
            return if (integerPart.all { it.isDigit() }) integerPart else null
        }
        val groups = integerPart.split(separator)
        if (groups.size < 2) return null
        if (groups.any { it.isEmpty() || !it.all { c -> c.isDigit() } }) return null
        if (groups.first().length !in 1..3) return null
        if (groups.drop(1).any { it.length != 3 }) return null
        return groups.joinToString("")
    }
}
