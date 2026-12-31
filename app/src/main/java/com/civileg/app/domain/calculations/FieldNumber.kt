package com.civileg.app.domain.calculations

/**
 * A field's text as a number, or nothing.
 *
 * The pages used to write `field.toDoubleOrNull() ?: 20.0`, and a blank field then became a dimension nobody typed -
 * a 20 m span on a drawing, a 6.0 m slab side, a 500 kN column load. A default is not a value the engineer gave, and a
 * plausible one is worse than a zero because it reads as deliberate.
 *
 * So the parse returns null and the page refuses: the caller names the field that is empty and runs no design. What a
 * page may still do is seed its own text with a starting value the engineer can see and change; what it may not do is
 * invent one at the moment the number is read.
 *
 * A zero is a number. `0` typed in a field comes back 0.0 and reaches the guard, which is where a non-positive value
 * is refused by name - refusing it here would report an empty field for a field that was filled in.
 */
object FieldNumber {

    /** The number the field holds, or null when it is empty, not a number, or not finite. */
    fun orNull(text: String?): Double? {
        val value = text?.trim()?.toDoubleOrNull() ?: return null
        return if (value.isFinite()) value else null
    }

    /** The same for a count: whole numbers only, and null for anything else. */
    fun intOrNull(text: String?): Int? {
        val value = text?.trim()?.toIntOrNull() ?: return null
        return value
    }

    /** True when the field is empty after trimming - the case a page reports as "this field is empty". */
    fun isBlank(text: String?): Boolean = text.isNullOrBlank()
}
