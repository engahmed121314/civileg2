package com.civileg.app.domain.calculations.base

/** Why a design request is outside the selected code's method. */
enum class OutOfScopeReason {
    /** ECP 203/2025 Table 6-1, the simplified two-way method, covers live loads up to 5 kN/m2. */
    ECP_TWO_WAY_LIVE_LOAD_ABOVE_METHOD_LIMIT
}

/**
 * The design request is outside what the selected code's method covers.
 *
 * The engine carries the reason and the numbers, never user-facing prose: the page
 * turns [reason] into a string resource and fills in [entered] and [limit]. The
 * message here is for logs and stack traces only.
 */
class OutOfScopeException(
    val reason: OutOfScopeReason,
    val entered: Double = 0.0,
    val limit: Double = 0.0
) : IllegalArgumentException("out of scope: $reason (entered $entered, limit $limit)")
