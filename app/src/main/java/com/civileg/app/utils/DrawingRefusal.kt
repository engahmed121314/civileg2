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
}
