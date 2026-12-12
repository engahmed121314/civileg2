package com.civileg.app.ui.compose.components

import com.civileg.app.domain.validation.ArabicDigits

/**
 * Normalizes what a user types into a numeric field so every screen's plain parse works.
 *
 * The rules live in [ArabicDigits], one home for all of them; this is the text-shaped view of the same
 * conversion. Text that is not a number comes back unchanged, so invalid input stays invalid and is
 * reported by the validator, never silently repaired.
 *
 * One behaviour changed when the rules were unified: a single comma is no longer read as a decimal point.
 * "2,5" used to become 2.5 here and is now left as typed, because a comma is a thousands separator and
 * "2,5" is not a well-formed grouping - a refusal rather than a guess.
 */
internal fun normalizeNumericInput(raw: String): String =
    ArabicDigits.canonicalNumber(raw) ?: raw
