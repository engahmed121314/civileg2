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
        "Positive clear span" to "ECP 203-2025 §6-2-1-1-1 item أ, p. 6-3 (effective span)",
        "Effective flange width" to "$NONE, flange-width rule still pending",
        "support condition, material, width, moment and anchorage space" to
            "ECP 203-2025 §6-2-2-4 p. 6-15 (support width), Eq. 4-66/4-67 p. 4-50/4-51 (anchorage)",
        "support width" to "ECP 203-2025 §6-2-2-4 p. 6-15 (200 mm masonry bearing)",
        "negative moment" to "negative-moment design not implemented, $NONE",
        "available anchorage" to "ECP 203-2025 Eq. 4-66/4-67 p. 4-50/4-51",
        "load decomposition" to "ECP 203-2025 §6-2-2-2 p. 6-14 (live load sets the cross-rib count), other load inputs $NONE",
        "dead/live loads" to "ECP 203-2025 §6-2-2-2 p. 6-14 (live load), dead load and demand $NONE",
        "Exposure, sustained loading, duration and partition sensitivity" to
            "ECP 203-2025 Table 4-13 p. 4-72 (exposure), Eq. 4-73 p. 4-62 (duration)",
        "Sustained load fraction" to "ECP 203-2025 Eq. 4-70/4-73 p. 4-60/4-62",
        "Load duration" to "ECP 203-2025 Eq. 4-73 p. 4-62",
        "artition installation time" to "ECP 203-2025 Eq. 4-73 p. 4-62",
        "Actual cover, link/main bars, aggregate, stock length, seismic and solid zones" to
            "cover: ECP 203-2025 Table 4-13 p. 4-72, main bars and aggregate: §7-3-1 p. 7-6, link: §4-2-2-1-6, stock length, seismic and solid zones: $NONE",
        "cover, link diameter and solid zones" to "cover: ECP 203-2025 Table 4-13 p. 4-72, solid zones: $NONE",
        "aggregate" to "ECP 203-2025 §7-3-1 p. 7-6 (bar clear spacing, 1.5 x aggregate)",
        "main-bar diameter" to "ECP 203-2025 §7-3-1 p. 7-6, commercial diameter list $NONE",
        "Panel bar count" to NONE,
        "Stock-bar length" to NONE,
        "Concrete cube strength" to "implemented range of this engine, not a code clause",
        "Steel grade and concrete strength" to "implemented combinations of this engine, not a code clause",
        "web width, rib pitch" to "ECP 203-2025 §6-2-2-1 p. 6-14 (rib geometry)",
        "Rib pitch must exceed" to "ECP 203-2025 §6-2-2-1 p. 6-14",
        "Topping thickness" to "ECP 203-2025 §6-2-2-1 p. 6-14",
        "Effective flange width must not" to NONE,
        "Actual cover and bar geometry" to "ECP 203-2025 Table 4-13 p. 4-72, §7-3-1 p. 7-6"
    )

    fun annotate(item: String): String {
        val hit = rules.firstOrNull { item.contains(it.first, ignoreCase = true) }
        return if (hit == null) "$item [$NONE]" else "$item [${hit.second}]"
    }

    /** Summary-row value for an input that is missing: "Missing [clause or pointer]". */
    fun missingRow(item: String): String = "Missing" + annotate(item).removePrefix(item)

    fun annotateAll(items: List<String>): String = items.joinToString("; ") { annotate(it) }
}
