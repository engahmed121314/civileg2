package com.civileg.app.domain.calculations.ecp

/**
 * The ECP 203 deflection limits a computed deflection is checked against, in one place.
 *
 * Read from the printed page 4-63 (clause 4-3-1-2-2, "الحدود المسموح بها للترخيم للكمرات والبلاطات"),
 * with item (c) continuing onto printed 4-64. The clause numbers are the ones printed; no edition year is
 * written here, per the standing rule, and the year is the app's to leave out because it cannot say which
 * edition it implements.
 *
 * Items (a) and (b), as printed:
 *  (a) total deflection under all loads, including temperature, shrinkage and creep, measured from the
 *      support level, for ordinary structures: beams, one-way slabs and two-way slabs L/250 (Eq. 4-74);
 *      cantilevers L/450 (Eq. 4-75). Printed page 4-63.
 *  (b) immediate deflection under live load, for members carrying non-structural elements of a nature not
 *      affected by deflection: L/360 (Eq. 4-76), where the immediate live-load deflection is
 *      delta_i = delta_(D+L) - delta_D (Eq. 4-77). Printed page 4-63.
 *
 * Item (c), the additional long-term deflection after finishes, is printed on 4-63 and 4-64 and is NOT in
 * this source yet: it joins as its own change, so nothing here can be read as a third check that runs.
 *
 * L is the span of the beam or slab, or the length of the cantilever. The clause prints that for two-way
 * slabs L is the short span and for flat plates without beams the long span; callers pass the span they
 * used for the member, and this object does not choose it for them.
 */
object EcpDeflectionLimits {
    /** The clause the limits below are printed under. */
    const val CLAUSE = "ECP 203 4-3-1-2-2"

    /** One limit as the clause prints it: the value, the ratio it is written as, and its equation. */
    data class Limit(val spanMm: Double, val divisor: Double, val ratio: String, val equation: String, val item: String) {
        /** The limit in millimetres. */
        val mm: Double get() = spanMm / divisor
    }

    /** Item (a): total deflection under all loads. */
    fun total(spanMm: Double, cantilever: Boolean = false): Limit =
        if (cantilever) Limit(spanMm, 450.0, "L/450", "Eq. 4-75", "a")
        else Limit(spanMm, 250.0, "L/250", "Eq. 4-74", "a")

    /** Item (b): immediate deflection under live load, with delta_i = delta_(D+L) - delta_D. */
    fun immediateLive(spanMm: Double): Limit = Limit(spanMm, 360.0, "L/360", "Eq. 4-76", "b")

    /** The two limits as one printed sentence, for a page or a note that has to say what it would check. */
    fun statement(spanMm: Double, cantilever: Boolean = false): String {
        val a = total(spanMm, cantilever)
        val b = immediateLive(spanMm)
        return "$CLAUSE: total ${a.ratio} (${a.equation}); immediate under live load ${b.ratio} (${b.equation}), " +
            "delta_i = delta_(D+L) - delta_D (Eq. 4-77)"
    }

    /**
     * What a surface says when the table method does not apply: the fact that a computed deflection is
     * required, and the limits it would be checked against. It states no result, because none was computed.
     */
    fun requiredStatement(spanMm: Double, cantilever: Boolean = false): String =
        "a computed deflection is required and would be checked against " + statement(spanMm, cantilever)
}
