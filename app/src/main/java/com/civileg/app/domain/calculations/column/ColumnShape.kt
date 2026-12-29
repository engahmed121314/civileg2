package com.civileg.app.domain.calculations.column

/**
 * Which section the column page is designing, as one value that survives being saved and read back.
 *
 * Why this exists. The page carried a single boolean, isCircular, and a boolean can only say "a circle or not a circle".
 * The moment the page offers a third section, a record saved by the old page has no field that says which of the new
 * shapes it meant, and a reader that assumes a rectangle silently designs the wrong section for an old project. So the
 * shape becomes a name of its own, and the boolean stays beside it, written on every save, for two reasons: the old
 * records that carry only the boolean still read correctly, and anything that has not been moved onto the new field yet
 * keeps working.
 *
 * The reading rule, in one place. A record with no shape (null or blank - every record saved before this field existed)
 * reads as [CIRCULAR] when its old boolean is true and [RECTANGULAR] when it is false, which is exactly what the old
 * page meant by that boolean. A record with a shape reads as that shape, whatever the boolean says, because the shape is
 * the newer statement and the two cannot both be the answer.
 *
 * A name that is not one of these is refused - [of] answers null - rather than falling back to a rectangle. A record that
 * says something the app does not understand is not a record that meant a rectangle, and answering one would print a
 * design for a section nobody chose.
 *
 * Only [RECTANGULAR] and [CIRCULAR] are reachable from the page today. [TEE], [ELL] and [ROUNDED_RECTANGLE] are named
 * here so that the field has one migration rather than three; the page starts offering them when it can also enter their
 * dimensions, and until then nothing writes them.
 */
enum class ColumnShape(val storedName: String) {
    RECTANGULAR("RECTANGULAR"),
    CIRCULAR("CIRCULAR"),
    TEE("TEE"),
    ELL("ELL"),
    ROUNDED_RECTANGLE("ROUNDED_RECTANGLE");

    companion object {
        /**
         * The shape a stored record means: the stored name when it is one of these, otherwise the old boolean's own
         * meaning for a record that predates the name, and null for a name this app does not know.
         */
        fun of(stored: String?, isCircularLegacy: Boolean): ColumnShape? {
            if (stored == null || stored.isBlank()) return if (isCircularLegacy) CIRCULAR else RECTANGULAR
            val key = stored.trim().uppercase()
            return values().firstOrNull { it.storedName == key || it.name == key }
        }
    }
}
