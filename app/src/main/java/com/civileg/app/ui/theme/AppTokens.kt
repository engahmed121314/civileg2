package com.civileg.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Chrome tokens: the shapes, the spacing and the surfaces every screen shares.
 *
 * There are two palettes in this app and they are two on purpose.
 *
 *  - Chrome (this file, Color.kt, Theme.kt): buttons, inputs, cards, titles, and the frame the drawing card
 *    sits in. Every value is a theme role, so a screen that uses it follows the light and the dark scheme
 *    without knowing either of them.
 *  - Ink ([com.civileg.app.ui.compose.components.drawings.DrawingColors]): what a drawing is drawn with -
 *    rebar, concrete, dimensions, hatch, the sheet's own table lines. An ink colour has to stay legible when
 *    the sheet is printed and has to match the hatch legend, which is a different question from a card
 *    border. Its one source is DrawingColors, and it is checked against the sheet it is painted on, not
 *    against the theme surface behind the canvas.
 *
 * Do not merge the two for tidiness. One card border and one rebar line answer different questions, and a
 * single palette would have to pick one of the two answers. The rule that does apply to both is already in
 * force: no colour literal at a call site. Chrome values live here or in Color.kt; ink values live in
 * DrawingColors.
 *
 * Contrast, measured on the pairs these tokens produce (WCAG 2.x; tools/guards/contrast_check.py holds the
 * same pairs as a check):
 *  - onSurface on [AppSurfaces.card]: 9.22:1 light, 7.00:1 dark (surfaceVariant at 0.30 over background).
 *  - white on [AppSurfaces.drawingCard]: 17.06:1; the drawing toolbar's accent 0xFF4A90D9 on it: 5.10:1.
 */
object AppShape {
    /** Text fields, selects, and the drawing card. */
    val input = RoundedCornerShape(12.dp)

    /** Every result, calculation and table card. */
    val card = RoundedCornerShape(16.dp)

    /** Chips: the one fully rounded shape. */
    val pill = RoundedCornerShape(50)
}

object AppSpacing {
    /** Between two blocks on a screen. */
    val block = 16.dp

    /** Between two fields in one row. */
    val fieldGap = 12.dp

    /** Between an icon and its title, and between a card's title and its body. */
    val inner = 8.dp

    /** Inside a card. */
    val cardPadding = 16.dp
}

object AppSurfaces {
    /** The calculation, table and safety cards. */
    @Composable
    @ReadOnlyComposable
    fun card(): Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f)

    /** The result card: one step stronger than [card], so a result reads as the outcome and not another table. */
    @Composable
    @ReadOnlyComposable
    fun resultCard(): Color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)

    /**
     * The drawing card. Dark in both themes on purpose: it is the frame the sheet sits in, and the ink set is
     * proven against it (white 17.06:1). The value is the one the approved drawing card has carried since it
     * was built. It is not a theme surface and does not follow the scheme.
     *
     * If the drawing surface ever turns light - a paper-white sheet in the light theme - this token stops being
     * the contrast reference and the ink set has to be re-proven against the new sheet, because §12.5 checks a
     * drawing against the paper it paints. Either this card stays fixed and the ink tokens carry the contrast,
     * or the ink tokens are wrong for the surface they are drawn on; it cannot be left to be discovered by eye.
     */
    val drawingCard: Color = Color(0xFF1A1A2E)
}
