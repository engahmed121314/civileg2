// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.frameview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The template constants are the arguments the loaders are called with, and the loaders guard span and height as positive and
 * the UDL as non-negative. A template that broke those guards would throw on a button tap, so they are pinned here.
 */
class FrameTemplatesTest {

    @Test
    fun `portal template satisfies the loader guards`() {
        assertTrue(FrameTemplates.PORTAL_SPAN_M > 0.0)
        assertTrue(FrameTemplates.PORTAL_HEIGHT_M > 0.0)
        assertTrue(FrameTemplates.PORTAL_UDL_KN_M >= 0.0)
    }

    @Test
    fun `two story template satisfies the loader guards`() {
        assertTrue(FrameTemplates.TWO_STORY_SPAN_M > 0.0)
        assertTrue(FrameTemplates.TWO_STORY_LOWER_HEIGHT_M > 0.0)
        assertTrue(FrameTemplates.TWO_STORY_UPPER_HEIGHT_M > 0.0)
        assertTrue(FrameTemplates.TWO_STORY_UDL_KN_M >= 0.0)
    }

    @Test
    fun `both templates span the same bay so the cards describe one family`() {
        assertEquals(FrameTemplates.PORTAL_SPAN_M, FrameTemplates.TWO_STORY_SPAN_M, 0.0)
    }
}
