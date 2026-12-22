package com.civileg.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * The one set of chrome roles and the one set of drawing inks, so a page does not carry a palette of its own.
 *
 * Two vocabularies, deliberately, in one file:
 *
 *  - [AppStatus] is chrome. A safe value, a warning, a failure, a check that did not run - the same green on the
 *    steel page as on the footing page, because it means the same thing there. Every value comes from the theme's
 *    palette, so it follows the light and the dark scheme and is covered by the contrast guard's palette pairs
 *    (safe, warning and unsafe against surface, 4.5:1, both themes).
 *  - [AppInk] is the drawing. A moment curve and a bolt are not a surface or a warning, and naming them as if they
 *    were is how a drawing ends up recoloured by a theme change. Their values are fixed, they are checked against
 *    the surface they are painted on rather than against the theme, and they never follow the scheme.
 *
 * A page that finds itself wanting a new colour should map onto one of these. If none of them is right, the role
 * is missing and belongs here, added once with its contrast measured - not written at the call site under a name
 * of its own, which is how thirty pages end up with thirty slightly different greens.
 */
object AppStatus {
    /** A check that passed. */
    @Composable
    @ReadOnlyComposable
    fun safe(): Color = if (LocalIsDarkTheme.current) PremiumColorsDark.safe else PremiumColorsLight.safe

    /** Something to read before trusting the number, and a limit approached but not exceeded. */
    @Composable
    @ReadOnlyComposable
    fun warning(): Color = if (LocalIsDarkTheme.current) PremiumColorsDark.warning else PremiumColorsLight.warning

    /** A failure, and a value over its limit. */
    @Composable
    @ReadOnlyComposable
    fun danger(): Color = if (LocalIsDarkTheme.current) PremiumColorsDark.unsafe else PremiumColorsLight.unsafe

    /** A reference or a basis note. */
    @Composable
    @ReadOnlyComposable
    fun info(): Color = if (LocalIsDarkTheme.current) PremiumColorsDark.info else PremiumColorsLight.info

    /** A check the engine did not make: neither a pass nor a failure, so it carries neither colour. */
    @Composable
    @ReadOnlyComposable
    fun notRun(): Color = MaterialTheme.colorScheme.onSurfaceVariant

    /**
     * The background of a card whose whole content is a warning. A tint of [warning] rather than a solid colour,
     * so it stays a tint of the same warning in both schemes instead of a second, paler orange that has to be
     * maintained separately.
     */
    @Composable
    @ReadOnlyComposable
    fun warningContainer(): Color = warning().copy(alpha = 0.12f)
}

/**
 * The three accents a page may use to index its own sections.
 *
 * An accent is not a status and never means good or bad: it distinguishes one block from the next inside a dense
 * page, the way the numbered circles distinguish steps in a calculation trace. Three, not one, because a tab with
 * six cards of the same colour is harder to scan than a tab with six marked ones.
 *
 * The values come from the palette - blue, sand and cyan - so no page invents a hue. Green is deliberately not
 * among them: in this app green means a check passed, and a green section label is the same confusion as an
 * orange SAFE, only the other way round.
 */
object AppAccent {
    @Composable
    @ReadOnlyComposable
    fun one(): Color = if (LocalIsDarkTheme.current) PremiumColorsDark.secondary else PremiumColorsLight.secondary

    @Composable
    @ReadOnlyComposable
    fun two(): Color = if (LocalIsDarkTheme.current) PremiumColorsDark.tertiary else PremiumColorsLight.tertiary

    @Composable
    @ReadOnlyComposable
    fun three(): Color = if (LocalIsDarkTheme.current) PremiumColorsDark.accent else PremiumColorsLight.accent
}

/**
 * The drawing inks: what a drawing is drawn with on the dark drawing surface ([AppSurfaces.drawingCard]).
 *
 * Measured against that surface, WCAG 2.x, since a drawing is checked against the ground it is painted on:
 *
 *  - [textOnDark] 12.92:1 and [labelOnDark] 6.65:1 - text, above 4.5:1.
 *  - [bolt] 7.78:1, [momentLine] 8.78:1 and [bar] 4.46:1 - above the 3:1 graphic minimum.
 *  - [memberLine] 2.27:1 and [pin] 1.65:1 - BELOW it. The member lines and the connection pins are the two that
 *    are hard to see on the dark card today. They are recorded here at the values the pages already use, because
 *    changing a drawing colour is a drawing decision with its own screenshot, not a side effect of moving them
 *    into one file.
 *  - [baseFill] 1.05:1 is a fill, not a line: it is meant to sit just off the surface.
 */
object AppInk {
    /** Member and member-line ink on the drawing surface. */
    val memberLine = Color(0xFF4A5568)

    /** A bolt, a stud, a headed connector. */
    val bolt = Color(0xFFF39C12)

    /** Reinforcement and the bars on a section. */
    val bar = Color(0xFFE74C3C)

    /** A pin or a support marker. */
    val pin = Color(0xFF374151)

    /** The filled base of a footing or a plate. */
    val baseFill = Color(0xFF0F172A)

    /** A moment, shear or deflection curve. */
    val momentLine = Color(0xFFFFA726)

    /** The panel behind a drawing block that is not the card itself. */
    val panel = Color(0xFF1E1E2C)

    /** Text on the drawing surface, and its quieter strength for labels and dimensions. */
    val textOnDark = Color(0xFFE0E0E0)
    val labelOnDark = Color(0xFF94A3B8)
}
