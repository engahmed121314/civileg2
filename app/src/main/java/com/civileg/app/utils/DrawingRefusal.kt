package com.civileg.app.utils

/**
 * What a sheet prints where a page's drawing should have been.
 *
 * A page that cannot produce a drawing used to fall back to a screenshot of the phone: a picture of the app where the
 * drawing belongs, which prints, looks like a drawing, and says nothing about the page having failed. This is the
 * opposite - visible, specific and listable. Ten pages that cannot draw print ten lines with ten names, and each one
 * is a work item; a generic "no drawing" is a mystery.
 *
 * The sentence lives here, without Android, so it can be read and tested without a device.
 */
object DrawingRefusal {

    /** One line, naming the page and saying in one sentence why there is no drawing. */
    fun line(page: String, reason: String): String =
        "DRAWING NOT RENDERED - $page: the page's drawing could not be rendered ($reason)."

    /**
     * The other case: there is nothing to draw because the design is not complete yet.
     *
     * Not an error, and it must not read as one: a reader who has not pressed calculate has not hit a fault, they have
     * not asked the page a question yet. So the line says what the state is, and ends with the one thing to do about
     * it. [missing] names the values the page needs, when it can say which they are - a reader who is told cover and
     * column spacing are required does not have to guess what is unfinished.
     */
    fun noDrawingYet(page: String, missing: List<String> = emptyList()): String {
        val why = if (missing.isEmpty()) "the design is not complete" else "the design is not complete (${missing.joinToString(", ")} required)"
        return "NO DRAWING YET - $page: $why, so there is nothing to draw. Complete it on the page and export again."
    }
}
