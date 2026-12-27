// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain

/**
 * Collects the kind of each pile warning beside the warning itself.
 *
 * The warnings list stays what it was - a plain list of strings that a site which has not been converted still writes to,
 * still compiles, and still prints. This class writes the same list and records the kind of each line it wrote, so the
 * conversion is one site at a time and a missed site is a missing kind rather than a broken engine.
 *
 * The two lists are only the same length when every site is converted, which is exactly what the completeness test
 * checks: a result whose warnings and kinds differ in length has a site still writing to the list directly. Until then
 * [partitionPileWarnings] reads the unkinded tail as BUILDING, so nothing is hidden.
 */
class PileWarnings(private val lines: MutableList<String> = ArrayList()) {

    private val kinds = ArrayList<PileWarningKind>()

    fun add(line: String, kind: PileWarningKind) {
        lines += line
        kinds += kind
    }

    /** Adds [line] when it is not null; a helper with nothing to say adds nothing, and no kind is recorded for it. */
    fun addIfPresent(line: String?, kind: PileWarningKind) {
        if (line != null) add(line, kind)
    }

    fun addAll(more: List<String>, kind: PileWarningKind) {
        more.forEach { add(it, kind) }
    }

    fun kinds(): List<PileWarningKind> = kinds.toList()
}
