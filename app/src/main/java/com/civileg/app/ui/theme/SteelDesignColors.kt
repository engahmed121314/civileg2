package com.civileg.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The steel page's own colours, named once.
 *
 * The page carried twenty-four distinct values across eighty-one call sites: the same amber written four times,
 * the same green three, a card surface repeated six. Named here, one value each, so the page says what a colour is
 * for instead of what it is.
 *
 * These are not theme roles and this file does not pretend they are. Mapping them onto roles changes the shade -
 * the theme's safe green is 047857 where this page uses 2E7D32, its error is DC2626 where this page uses EF6C00 -
 * and a shade that moves is a screen that changes, which is a separate decision with its own screenshot, not a
 * rename. What this file buys first is that the decision can be made in one place and counted.
 *
 * The drawing ink here (member lines, bolts, plates, the moment curve, the base fill) belongs to the drawing, not
 * to the chrome: it is checked against the dark surface it is painted on, the way DrawingColors is checked against
 * the sheet. When this page's six hand-built dark cards become the shared drawing card, these are the values that
 * card's ink will come from.
 */
object SteelDesignColors {
    /** The loading spinner on this page. */
    val progress = Color(0xFF1565C0)

    /** The three accent colours the page cycles through for its section marks. */
    val accentMagenta = Color(0xFFE91E63)
    val accentBlue = Color(0xFF2196F3)
    val accentGreen = Color(0xFF4CAF50)

    /** The dark panel behind the drawing blocks that are not the card itself. */
    val panel = Color(0xFF1E1E2C)

    /** Warnings: the text, its icon and the pale card it sits on. */
    val warning = Color(0xFFF57C00)
    val warningBackground = Color(0xFFFFF3E0)

    /** A check that passed, and the status colour this page prints for it. */
    val pass = Color(0xFF2E7D32)
    val statusSafe = Color(0xFFEF6C00)

    /** Utilization bands: below 85 %, up to 100 %, over 100 %. */
    val utilizationGreen = Color(0xFF43A047)
    val utilizationAmber = Color(0xFFFFA000)
    val utilizationRed = Color(0xFFE53935)

    /** Drawing ink: bolts, bars, member lines, plates, pins, the base and the moment curve. */
    val bolt = Color(0xFFF39C12)
    val bar = Color(0xFFE74C3C)
    /** Member lines and the connection plates drawn on them: one value, one name. */
    val memberLine = Color(0xFF4A5568)
    val pin = Color(0xFF374151)
    val baseFill = Color(0xFF0F172A)
    val momentLine = Color(0xFFFFA726)

    /** Text on the dark drawing surface, at two strengths. */
    val textOnDark = Color(0xFFE0E0E0)
    val labelOnDark = Color(0xFF94A3B8)

    /** The quantity table's three text weights and its total. */
    val totalWeight = Color(0xFF1E3A8A)
    val textStrong = Color(0xFF1E293B)
    val textMuted = Color(0xFF64748B)
}
