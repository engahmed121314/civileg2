package com.civileg.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The colours the steel page still carries under its own names, waiting on the role decision.
 *
 * The page's drawing inks have moved to [AppInk] - they are the drawing, they are fixed, and they do not follow
 * the theme. What is left here is chrome: the statuses, the utilization bands, the accents and three text weights.
 *
 * Every one of these would change shade if it moved onto [AppStatus] or a Material role, and a shade that moves is
 * a screen that changes on a page he reads every day. So they stay named at their current values until that change
 * is made deliberately, in one commit, with its own screenshot pair - not carried in with a refactor.
 *
 * Two of them are not shade questions at all:
 *  - [statusSafe] prints the page's SAFE status in orange, where the role set says safe is green. Mapping it
 *    changes what the page says, not just what it looks like.
 *  - [accentMagenta], [accentBlue] and [accentGreen] are three section accents, and the role set has one accent.
 *    Either the page loses its colour coding or the set gains three accents; that is a design question.
 */
object SteelDesignColors {
    /** The loading spinner on this page. */
    val progress = Color(0xFF1565C0)

    /** The three accent colours the page cycles through for its section marks. */
    val accentMagenta = Color(0xFFE91E63)
    val accentBlue = Color(0xFF2196F3)
    val accentGreen = Color(0xFF4CAF50)

    /** Warnings: the text and the pale card it sits on. */
    val warning = Color(0xFFF57C00)
    val warningBackground = Color(0xFFFFF3E0)

    /** A check that passed, and the status colour this page prints for it. */
    val pass = Color(0xFF2E7D32)
    val statusSafe = Color(0xFFEF6C00)

    /** Utilization bands: below 85 %, up to 100 %, over 100 %. */
    val utilizationGreen = Color(0xFF43A047)
    val utilizationAmber = Color(0xFFFFA000)
    val utilizationRed = Color(0xFFE53935)

    /** The quantity table's total and its two text weights. */
    val totalWeight = Color(0xFF1E3A8A)
    val textStrong = Color(0xFF1E293B)
    val textMuted = Color(0xFF64748B)
}
