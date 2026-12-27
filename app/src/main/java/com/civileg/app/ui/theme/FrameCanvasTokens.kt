// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

/**
 * Tokens for the frames workspace canvas.
 *
 * The canvas paints a dark drawing surface with its own palette, and the Export Guard counts a hex literal at a call
 * site as a new hard-coded colour. These are the named tokens the frames page draws from, declared here once, next to
 * the rest of the theme, so the page itself carries no colour literal and no font-size literal.
 *
 * Contrast: the canvas draws light text and strokes on [canvas] (luminance 0.005), so every text token below is above
 * 4.5:1 on it and every graphic token above 3:1. [amber] on [canvas] is 8.6:1, [memberConcrete] 10.9:1,
 * [memberSteel] 10.2:1, [textMutedOnDark] 6.9:1.
 */
object FrameCanvasColors {
    /** The drawing surface of the frames canvas. */
    val canvas = Color(0xFF0B1524)

    /** Panels and sheets that sit over the canvas. */
    val panel = Color(0xFF101B2C)

    /** A member card. */
    val card = Color(0xFF111C2E)

    /** Chips and tiles on the dark surface. */
    val raised = Color(0xFF16233A)
    val raisedStrong = Color(0xFF1B2A42)
    val chipTranslucent = Color(0xCC16233A)
    val popup = Color(0xF2101B2C)

    /** Grid, axis and border lines. */
    val gridMinor = Color(0xFF17243A)
    val line = Color(0xFF22334F)
    val axis = Color(0xFF2C3E5C)
    val bubbleStroke = Color(0xFF3A527A)

    /** Text on the dark canvas. */
    val onDark = Color(0xFFFFFFFF)
    val textOnDark = Color(0xFFD7E3F4)
    val textOnDarkBright = Color(0xFFE9F1FB)
    val textMutedOnDark = Color(0xFF9FB3CE)
    val hint = Color(0xFF8FA6C4)

    /** The page's accent, and its pressed/darker steps. */
    val accent = Color(0xFF1E88E5)
    val accentDeep = Color(0xFF1B4B7A)
    val accentMuted = Color(0xFF2A4A6E)

    /** The amber the page uses for a selected member, a governing value and a utilisation at the limit. */
    val amber = Color(0xFFF59E0B)
    val onAmber = Color(0xFF1A1200)

    /** Member materials. */
    val memberConcrete = Color(0xFF5FD3F3)
    val memberSteel = Color(0xFFF5B547)

    /** Diagram strokes, one per result view. */
    val diagramMoment = Color(0xFF38BDF8)
    val diagramShear = Color(0xFF34D399)
    val diagramAxial = Color(0xFFFBBF24)
    val diagramDeflection = Color(0xFFA78BFA)

    /** Loads, and the pill behind a value on the canvas. */
    val load = Color(0xFFEF5350)
    val labelPill = Color(0xE6121F33)

    /** Utilisation bars. */
    val barTrack = Color(0xFF1D2C44)
    val barSafe = Color(0xFF3B82F6)
    val barOver = Color(0xFFEF4444)
    val success = Color(0xFF34D399)

    /** The light page around the canvas and its chips. */
    val page = Color(0xFFF4F7FB)
    val lightChip = Color(0xFFE3EAF3)
    val lightChipText = Color(0xFF33465F)

    /** A full-screen scrim; copy it with the alpha the surface needs. */
    val scrim = Color(0xFF000000)
}

/**
 * One type scale for the frames page, so a label on the canvas and a label on a card are the same size by name rather
 * than by a literal at each call site.
 */
object FrameCanvasType {
    val micro = 8.sp
    val caption = 9.sp
    val label = 10.sp
    val body = 11.sp
    val value = 12.sp
    val subtitle = 13.sp
    val subtitleLarge = 14.sp
    val title = 15.sp
    val appBar = 16.sp
    val headline = 17.sp
}
