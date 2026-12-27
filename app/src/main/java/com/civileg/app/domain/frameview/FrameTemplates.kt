// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.frameview

/**
 * The two starter frames the page offers, in one place.
 *
 * The pill bar and the start cards both create these models, so the numbers live here rather than being typed at each call
 * site: two sets of constants would drift and the card would promise a span the loader did not build. These are the values
 * the page already used for its template buttons; nothing new was chosen here.
 */
object FrameTemplates {

    /** Single-storey portal: span, column height, and the UDL on the beam. */
    const val PORTAL_SPAN_M = 6.0
    const val PORTAL_HEIGHT_M = 4.0
    const val PORTAL_UDL_KN_M = 20.0

    /** Two-storey portal: span, lower storey height, upper storey height, and the UDL on the beams. */
    const val TWO_STORY_SPAN_M = 6.0
    const val TWO_STORY_LOWER_HEIGHT_M = 4.0
    const val TWO_STORY_UPPER_HEIGHT_M = 3.5
    const val TWO_STORY_UDL_KN_M = 15.0
}
