package com.civileg.app.domain.calculations.provenance

import java.math.BigDecimal
import java.math.RoundingMode

/** Where a computed value comes from. Anything the user typed is not a source, it is an override. */
enum class ProvenanceSource(val wire: String) {
    /** Read from a table in the selected code (the label names the code and table). */
    CODE_TABLE("code_table"),
    /** Calculated from other inputs on the page (the inputs list names them). */
    DERIVED("derived");

    companion object {
        fun fromWire(s: String): ProvenanceSource =
            entries.firstOrNull { it.wire == s } ?: throw IllegalArgumentException("Unknown provenance source '$s'")
    }
}

/**
 * A value the app worked out itself, kept together with where it came from and whether the user replaced it.
 * It never exists without a named source, and it is never silently replaced: [userValue] is set only by an explicit
 * [override], and [reset] brings back [computed].
 */
data class ComputedValue(
    val key: String,
    val unit: String,
    val computed: Double,
    val source: ProvenanceSource,
    val sourceLabel: String,
    val inputs: List<String> = emptyList(),
    val userValue: Double? = null
) {
    init {
        require(key.isNotBlank()) { "key is required" }
        require(sourceLabel.isNotBlank()) { "A computed value must name its source ($key)" }
        require(computed.isFinite()) { "Computed value for $key is not a finite number" }
        require(userValue == null || userValue.isFinite()) { "User value for $key is not a finite number" }
    }

    /** The number the design uses: the user's value when they replaced it, otherwise the computed one. */
    val value: Double get() = userValue ?: computed
    val isOverridden: Boolean get() = userValue != null

    /** Replace the computed value by hand. Typing the computed number back counts as no override. */
    fun override(v: Double): ComputedValue {
        require(v.isFinite()) { "Override for $key is not a finite number" }
        return if (v == computed) copy(userValue = null) else copy(userValue = v)
    }

    fun reset(): ComputedValue = copy(userValue = null)
}

/** Plain-decimal text of a value for a field: up to 3 decimals, no trailing zeros, no locale, no exponent. */
fun formatComputedValue(v: Double): String =
    BigDecimal(v).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
