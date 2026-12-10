package com.civileg.app.domain.validation

/**
 * The one way a number typed by a user is read.
 *
 * Accepts Western, Arabic-Indic and Extended Arabic-Indic digits, "." or the Arabic decimal
 * separator, and a single comma as decimal mark. Returns null for anything else, including
 * NaN, Infinity, hex floats and type suffixes such as "5d", so a half-typed or garbled value
 * is never read as a different number.
 *
 * Page code must call these instead of String.toDoubleOrNull / toIntOrNull / toFloatOrNull:
 * those do not read Arabic digits, so a value typed with them became a silent default.
 * UserNumberUsageTest fails when a page calls the plain functions again.
 */
fun String.parseUserDouble(): Double? = FormValidator.parseNumber(this)

fun String.parseUserFloat(): Float? = parseUserDouble()?.toFloat()?.takeIf { it.isFinite() }

/** A whole number. "5" and "٥" and "5.0" give 5; "5.5" gives null. */
fun String.parseUserInt(): Int? {
    val v = parseUserDouble() ?: return null
    if (v != Math.floor(v) || v < Int.MIN_VALUE.toDouble() || v > Int.MAX_VALUE.toDouble()) return null
    return v.toInt()
}

/** Text for a value that did not parse: names the field and quotes what was typed. */
fun unreadableNumberMessage(fieldName: String, typed: String): String =
    "$fieldName: \"${typed.trim()}\" is not a number"
