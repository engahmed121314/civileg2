// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import java.time.LocalDate
import java.time.YearMonth

/**
 * The little the two spreadsheet readers share: how a heading is read, how a number is read the way
 * a spreadsheet prints it, and which month a price column says it belongs to.
 *
 * None of this decides anything about a price. It only turns what the file says into the words the
 * readers compare, so that a heading typed in Arabic and the same heading typed in English are one
 * heading, and a cell that holds no number is a cell that holds no number rather than a zero.
 */
object BoqSheets {

    /** A heading or a cell as a key: trimmed, lowercased, without the marks a printer adds. */
    fun normalize(text: String): String = text
        .trim()
        .lowercase()
        .replace("\u0640", "")
        .filterNot { it == ' ' || it == '_' || it == '-' || it == '.' || it == ':' || it == '\u00A0' }

    /**
     * A number as a spreadsheet prints it: grouped with commas, possibly in Arabic-Indic digits.
     * Anything that is not a number reads as null, so a row is refused instead of priced at zero.
     */
    fun number(raw: String): Double? {
        if (raw.isBlank()) return null
        val ascii = StringBuilder()
        for (character in raw.trim()) {
            when (character) {
                in '\u0660'..'\u0669' -> ascii.append('0' + (character - '\u0660'))
                in '\u06F0'..'\u06F9' -> ascii.append('0' + (character - '\u06F0'))
                ',', '\u066C', '\u060C', ' ', '\u00A0', '\u200F', '\u200E' -> Unit
                else -> ascii.append(character)
            }
        }
        val text = ascii.toString()
        if (text.isEmpty()) return null
        val value = text.toDoubleOrNull() ?: return null
        return value.takeIf { it.isFinite() }
    }

    /** A whole number as a spreadsheet prints it, or null when the cell is not one. */
    fun whole(raw: String): Int? {
        val value = number(raw) ?: return null
        if (value != value.toLong().toDouble()) return null
        if (value < 0.0 || value > Int.MAX_VALUE.toDouble()) return null
        return value.toInt()
    }

    /** The text of a cell as it should be printed: a number the file stores as 49.0 prints as 49. */
    fun printed(raw: String): String {
        val trimmed = raw.trim()
        val value = number(trimmed) ?: return trimmed
        return if (value == value.toLong().toDouble()) value.toLong().toString() else trimmed
    }

    private val MONTHS: List<List<String>> = listOf(
        listOf("يناير", "january", "jan"),
        listOf("فبراير", "february", "feb"),
        listOf("مارس", "march", "mar"),
        listOf("أبريل", "ابريل", "april", "apr"),
        listOf("مايو", "may"),
        listOf("يونيو", "يونيه", "june", "jun"),
        listOf("يوليو", "يوليه", "july", "jul"),
        listOf("أغسطس", "اغسطس", "august", "aug"),
        listOf("سبتمبر", "september", "sep", "sept"),
        listOf("أكتوبر", "اكتوبر", "october", "oct"),
        listOf("نوفمبر", "november", "nov"),
        listOf("ديسمبر", "december", "dec")
    )

    private val ISO_MONTH = Regex("(\\d{4})\\s*[-/]\\s*(\\d{1,2})(?!\\d)")
    private val MONTH_FIRST = Regex("(\\d{1,2})\\s*[-/]\\s*(\\d{4})")
    private val YEAR = Regex("(?:19|20)\\d{2}")

    /**
     * The month a heading states, or null when it states none.
     *
     * A heading that names a month and no year, or a year and no month, states no month: neither is
     * a date, and a price stamped with a date the file never wrote is exactly what the page refuses
     * to print. `سعر نوفمبر 2026`, `November 2026`, `2026-11` and `11/2026` all state one.
     */
    fun monthOf(heading: String): YearMonth? {
        val text = heading.trim().lowercase()
        if (text.isEmpty()) return null
        ISO_MONTH.find(text)?.let { match ->
            val year = match.groupValues[1].toIntOrNull() ?: return@let
            val month = match.groupValues[2].toIntOrNull() ?: return@let
            if (month in 1..12) return YearMonth.of(year, month)
        }
        MONTH_FIRST.find(text)?.let { match ->
            val month = match.groupValues[1].toIntOrNull() ?: return@let
            val year = match.groupValues[2].toIntOrNull() ?: return@let
            if (month in 1..12) return YearMonth.of(year, month)
        }
        val year = YEAR.find(text)?.value?.toIntOrNull() ?: return null
        val month = monthIndexIn(text) ?: return null
        return YearMonth.of(year, month)
    }

    private fun monthIndexIn(text: String): Int? {
        MONTHS.forEachIndexed { index, aliases ->
            for (alias in aliases) {
                val found = if (alias.any { it in '\u0600'..'\u06FF' }) {
                    text.contains(alias)
                } else {
                    Regex("(^|[^a-z])" + Regex.escape(alias) + "([^a-z]|$)").containsMatchIn(text)
                }
                if (found) return index + 1
            }
        }
        return null
    }

    /** The name of a month, as a page prints it: `نوفمبر` or `November`. */
    fun monthName(month: Int, arabic: Boolean): String? = MONTHS.getOrNull(month - 1)?.let { aliases ->
        if (arabic) aliases.firstOrNull()
        else aliases.getOrNull(1)?.replaceFirstChar { it.uppercase() }
    }

    /**
     * A date printed as the month it falls in (`November 2026`), for a rate that is known to the
     * month and not to the day. Text that is not a date is printed as it is rather than guessed at.
     */
    fun monthLabel(iso: String, arabic: Boolean): String {
        val month = try {
            YearMonth.from(LocalDate.parse(iso.trim()))
        } catch (e: Exception) {
            return iso
        }
        val name = monthName(month.monthValue, arabic) ?: return iso
        return "$name ${month.year}"
    }

    /** The first day of a stated month, as the page prints a date. */
    fun firstDay(month: YearMonth): String = month.atDay(1).toString()

    /** The three-letter currency a heading or a title line names, or null when it names none. */
    fun currencyIn(text: String): String? {
        val upper = text.uppercase()
        for (code in listOf("EGP", "SAR", "AED", "USD", "EUR", "GBP")) {
            if (Regex("(^|[^A-Z])" + code + "([^A-Z]|$)").containsMatchIn(upper)) return code
        }
        return when {
            text.contains("جنيه") || text.contains("جنية") -> "EGP"
            text.contains("ريال") -> "SAR"
            text.contains("درهم") -> "AED"
            text.contains("دولار") -> "USD"
            else -> null
        }
    }
}
