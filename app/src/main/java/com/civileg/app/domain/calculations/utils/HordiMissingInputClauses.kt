// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

/** Display-only: names the code clause next to each missing-input item of the partial joist review,
 * or says plainly that the engine has no sourced clause for it. Clause references were each read
 * from the supplied ECP 203/2025 scan (printed page in brackets). The review's own strings are not
 * changed, so list comparisons in the engine and tests are unaffected.
 */
object HordiMissingInputClauses {
    const val NONE = "no sourced clause in this engine"

    private val rules: List<Pair<String, String>> = listOf(
        "Actual panel rib count" to "quantity basis for the bar count, $NONE",
        "Positive clear span" to "ECP 203 §6-2-1-1-1 item a (effective span)",
        "Effective flange width" to "$NONE, flange-width rule still pending",
        "support condition, material, width, moment and anchorage space" to
            "ECP 203 §6-2-2-4 (support width), Eq. 4-66/4-67 (anchorage)",
        "support width" to "ECP 203 §6-2-2-4 (200 mm masonry bearing)",
        "negative moment" to "negative-moment design not implemented, $NONE",
        "available anchorage" to "ECP 203 Eq. 4-66/4-67",
        "load decomposition" to "ECP 203 §6-2-2-2 (live load sets the cross-rib count), other load inputs $NONE",
        "dead/live loads" to "ECP 203 §6-2-2-2 (live load), dead load and demand $NONE",
        "Exposure, sustained loading, duration and partition sensitivity" to
            "ECP 203 Table 4-13 (exposure), Eq. 4-73 (duration)",
        "Sustained load fraction" to "ECP 203 Eq. 4-70/4-73",
        "Load duration" to "ECP 203 Eq. 4-73",
        "artition installation time" to "ECP 203 Eq. 4-73",
        "Actual cover, link/main bars, aggregate, stock length, seismic and solid zones" to
            "cover: ECP 203 Table 4-13, main bars and aggregate: §7-3-1, link: §4-2-2-1-6, stock length, seismic and solid zones: $NONE",
        "cover, link diameter and solid zones" to "cover: ECP 203 Table 4-13, solid zones: $NONE",
        "aggregate" to "ECP 203 §7-3-1 (bar clear spacing, 1.5 x aggregate)",
        "main-bar diameter" to "ECP 203 §7-3-1, commercial diameter list $NONE",
        "Panel bar count" to NONE,
        "Stock-bar length" to NONE,
        "Concrete cube strength" to "implemented range of this engine, not a code clause",
        "Steel grade and concrete strength" to "implemented combinations of this engine, not a code clause",
        "web width, rib pitch" to "ECP 203 §6-2-2-1 (rib geometry)",
        "Rib pitch must exceed" to "ECP 203 §6-2-2-1",
        "Topping thickness" to "ECP 203 §6-2-2-1",
        "Effective flange width must not" to NONE,
        "Actual cover and bar geometry" to "ECP 203 Table 4-13, §7-3-1"
    )

    fun annotate(item: String): String {
        val hit = rules.firstOrNull { item.contains(it.first, ignoreCase = true) }
        return if (hit == null) "$item [$NONE]" else "$item [${hit.second}]"
    }

    /** Summary-row value for an input that is missing: "Missing [clause or pointer]". */
    fun missingRow(item: String): String = "Missing" + annotate(item).removePrefix(item)

    fun annotateAll(items: List<String>): String = items.joinToString("; ") { annotate(it) }
}
