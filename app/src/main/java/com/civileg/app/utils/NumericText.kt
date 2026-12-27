// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

/**
 * One reading of a number a user typed, for every screen and exporter in the app.
 *
 * The app grew six private converters, one per screen or field, and they disagree about the thousands separator in a
 * way that changes the magnitude: `1,250` was read as 1.25 by three of them, as 1250 by one, and rejected by the rest.
 * That is a thousand-fold error with nothing shown to the user. This object is the one place the rules live.
 *
 * The rules, as decided for this row:
 *
 *  1. A separator is never a decimal point. `,`, U+066C (`٬`) and U+060C (`،`) separate thousands; only `.` and
 *     U+066B (`٫`) mark the decimal position. The old converters turned a comma into a dot when it was the only one,
 *     which is where `1,250` became 1.25.
 *  2. A well-formed thousands grouping is accepted and its separators are stripped, and anything malformed is
 *     rejected rather than guessed at, so the field can say why. Well-formed means groups of three digits after the
 *     first group of one to three: `1,250`, `1,250,000`, `١٬٢٥٠`. Malformed means `1,25`, `12,34`, `,250`, `1,2500`,
 *     or a separator anywhere in the fraction.
 *  3. U+2212 (`−`, the minus sign a mobile keyboard produces) becomes an ASCII minus. A leading `+` is kept as a sign.
 *  4. A leading zero is dropped from the integer part, and both decimal forms are accepted: `٠٫٥` and `0.5` are the
 *     same number. A zero that stands alone before the decimal point stays, so `0.5` does not become `.5`.
 *
 * Two readings the rules did not settle, stated here rather than left to each call site:
 *
 *  - An exponent is kept, because one of the six converters accepted one (`1e3`) and dropping it would silently
 *    change what that field takes.
 *  - Inner whitespace is not a grouping separator for a typed number. `1 250` is rejected, not read as 1250: a person
 *    typing that is ambiguous, and a guess is what this object exists to stop. A file is not a person. A spreadsheet
 *    exports `1 250` with a regular or a no-break space because its locale groups in threes, and refusing it makes a
 *    real file fail to import for a formatting reason the user cannot see, so the import path asks for
 *    [spaceGrouping] and gets one rule with one word changed, not a second parser.
 *
 * No Android type is imported here, so the same object serves a Compose field, a validator and a PDF reporter, and it
 * is testable without a device.
 */
object NumericText {

    /** Why a typed number could not be read. The field turns one of these into a sentence for the user. */
    enum class Problem {
        /** Nothing but whitespace. A blank field is empty, not malformed. */
        BLANK,

        /** Digits and separators, but not a number: a letter, an inner space, two signs, a stray separator. */
        NOT_A_NUMBER,

        /** A separator in a position no grouping puts it: `1,25`, `,250`, `1,2500`, `1,250.5,3`. */
        MALFORMED_GROUPING,

        /** More than one decimal mark: `1.2.3`. */
        MANY_DECIMAL_POINTS,

        /** A sign with no digits after it: `-`. */
        LONE_SIGN,

        /** Readable, but not a finite number: `1e999`. */
        NOT_FINITE
    }

    /** The Latin-digit form of what was typed, or why it cannot be read. */
    sealed interface Latin {
        data class Ok(val text: String) : Latin
        data class Unreadable(val problem: Problem) : Latin
    }

    /** The value of what was typed, with the Latin form beside it, or why it cannot be read. */
    sealed interface Read {
        data class Ok(val value: Double, val latin: String) : Read
        data class Unreadable(val problem: Problem) : Read
    }

    /**
     * The digits and separators of [raw] in Latin form, without deciding whether they are a number.
     *
     * [spaceGrouping] is for a machine-produced number and never for a typed one: when it is set, a single regular
     * space or no-break space is read as a thousands separator, and it is held to the same well-formed grouping as a
     * comma, so `1 250` and `1 250 000` read, `1 25` is refused, and a space anywhere in the fraction is refused. It
     * is never a decimal mark.
     */
    fun latin(raw: String, spaceGrouping: Boolean = false): Latin {
        val text = raw.trim()
        if (text.isEmpty()) return Latin.Unreadable(Problem.BLANK)

        val mapped = StringBuilder(text.length)
        for (ch in text) {
            // An invisible bidi mark carries no value, so removing it cannot change a magnitude. A spreadsheet leaves
            // these around a number in an Arabic cell, and BoqRateSheet used to delete them along with every separator.
            if (ch == '\u200E' || ch == '\u200F') continue
            mapped.append(
                when (ch) {
                    in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')      // Arabic-Indic
                    in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')      // Extended Arabic-Indic
                    '\u2212' -> '-'                                      // minus sign, not hyphen
                    '\u066B' -> '.'                                      // Arabic decimal separator
                    '\u066C', '\u060C', ',' -> ','                       // every separator is a separator
                    ' ', '\u00A0' -> if (spaceGrouping) ',' else ch       // only an exported file groups with a space
                    else -> ch
                }
            )
        }
        val s = mapped.toString()

        var sign = ""
        var body = s
        if (body.isNotEmpty() && (body[0] == '-' || body[0] == '+')) {
            sign = if (body[0] == '-') "-" else ""
            body = body.substring(1)
            if (body.isEmpty()) return Latin.Unreadable(Problem.LONE_SIGN)
        }

        // An exponent is kept: it was accepted before, so it stays accepted.
        var exponent = ""
        val e = body.indexOfFirst { it == 'e' || it == 'E' }
        if (e >= 0) {
            val tail = body.substring(e + 1)
            body = body.substring(0, e)
            val digits = tail.removePrefix("+").removePrefix("-")
            if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return Latin.Unreadable(Problem.NOT_A_NUMBER)
            exponent = "e" + (if (tail.startsWith("-")) "-" else "") + digits
        }

        val marks = body.count { it == '.' }
        if (marks > 1) return Latin.Unreadable(Problem.MANY_DECIMAL_POINTS)
        val integer = body.substringBefore('.').let { if (marks == 1) it else body }
        val fraction = if (marks == 1) body.substringAfter('.') else ""

        if (fraction.contains(',')) return Latin.Unreadable(Problem.MALFORMED_GROUPING)

        val grouped = integer.contains(',')
        if (grouped && !WELL_FORMED_GROUPING.matches(integer)) return Latin.Unreadable(Problem.MALFORMED_GROUPING)
        val integerDigits = integer.replace(",", "")
        if (integerDigits.isEmpty() && fraction.isEmpty()) return Latin.Unreadable(Problem.NOT_A_NUMBER)
        if (!integerDigits.all { it in '0'..'9' }) return Latin.Unreadable(Problem.NOT_A_NUMBER)
        if (!fraction.all { it in '0'..'9' }) return Latin.Unreadable(Problem.NOT_A_NUMBER)

        val trimmed = integerDigits.trimStart('0').ifEmpty { "0" }
        val rebuilt = StringBuilder()
        rebuilt.append(sign).append(trimmed)
        if (fraction.isNotEmpty()) rebuilt.append('.').append(fraction)
        rebuilt.append(exponent)
        return Latin.Ok(rebuilt.toString())
    }

    /** The number [raw] states, or why it does not state one. See [latin] for [spaceGrouping]. */
    fun read(raw: String, spaceGrouping: Boolean = false): Read = when (val latin = latin(raw, spaceGrouping)) {
        is Latin.Unreadable -> Read.Unreadable(latin.problem)
        is Latin.Ok -> {
            val value = latin.text.toDoubleOrNull()
            when {
                value == null -> Read.Unreadable(Problem.NOT_A_NUMBER)
                !value.isFinite() -> Read.Unreadable(Problem.NOT_FINITE)
                else -> Read.Ok(value, latin.text)
            }
        }
    }

    /**
     * The text a numeric field shows while the user types: Arabic-Indic digits, the Arabic decimal separator and the
     * keyboard minus sign become their Latin forms, and everything else is left exactly as typed.
     *
     * This is deliberately not latin(): a field must not reject or rewrite what is being typed, since a grouping is
     * only well-formed once the user has finished it, so a separator is left alone and the reading, not the field,
     * decides whether the text is a number. It is still one map: the field no longer carries a comma rule of its own,
     * which is what turned 1,5 into 1.5 under the cursor.
     */
    fun digitsToLatin(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            sb.append(
                when (ch) {
                    in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                    in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                    '\u066B' -> '.'
                    '\u2212' -> '-'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /**
     * The printing direction: Latin digits and separators as Arabic-Indic digits and the Arabic separators, for a
     * sentence an Arabic reader reads. Letters, spaces and anything else are left as they are, so a label that
     * carries a unit survives.
     */
    fun toArabicIndic(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(
                when {
                    ch in '0'..'9' -> '\u0660' + (ch - '0')
                    ch == '.' -> '\u066B'
                    ch == ',' -> '\u066C'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /** One to three digits, then groups of exactly three, separated by a single comma. */
    private val WELL_FORMED_GROUPING = Regex("""\d{1,3}(,\d{3})+""")
}
