// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils.exporters

/**
 * What a failed PDF report says about itself.
 *
 * The reporter catches every throwable, closes the document and deletes the half-written file, then returns null. By
 * the time the caller sees the null, the throwable is gone: the message it carried is the only thing that can tell a
 * user whether the sheet threw on a font, ran out of memory, or hit a bar callout the layout could not fit. A page
 * that shows nothing where its report should be is indistinguishable from a tap that did not register, so the reason
 * has to travel out with the null.
 *
 * This object is deliberately free of iText and of Android: the sentence is the part a test can hold, and it is the
 * part that was missing.
 */
object PdfReportFailure {

    /**
     * The reason as a reader needs it: the thrown class and its message, or the class alone when the throwable carries
     * no message.
     *
     * The class is printed first on purpose. A throwable with an empty message is common on Android - a bare
     * NullPointerException from inside a layout is the usual one - and a page that shows an empty sentence is the same
     * defect as a page that shows nothing.
     */
    fun reason(t: Throwable): String {
        val message = t.message
        return if (message.isNullOrBlank()) t.javaClass.simpleName else "${t.javaClass.simpleName}: $message"
    }
}
