package com.civileg.app.domain.entities

/**
 * Which way a safety-check row passes against its limit.
 *
 * The report's check table prints one limit cell per row under a single header, so the cell itself has to
 * say which way the row runs. Without it a minimum-type row reads as an arithmetic contradiction
 * ("0.23 | 0.21 PASS"), because its second number is a floor, not a ceiling.
 *
 * This is a field on the row, set where the row is built. It is never parsed back out of the row name.
 */
enum class CheckDirection(val symbol: String) {
    /** The limit is a ceiling: the row passes when value <= limit. The cell prints the bare number. */
    CAPACITY(""),

    /** The limit is a floor: the row passes when value >= limit. The cell prints the direction, then the number. */
    MINIMUM("\u2265 ")
}
