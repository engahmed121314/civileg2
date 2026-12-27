// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The member tool stays active while a frame is drawn, so the one tap that must not place anything is the tap on a
 * member that is already there. These are the four taps a user can make with the member tool active.
 */
class FrameWorkspaceTapRulesTest {

    @Test
    fun aTapOnAMemberWithNoNodeUnderItOpensItsCard() {
        val tap = FrameCanvasTap(worldX = 2.0, worldY = 1.5, nodeId = null, memberId = 7)
        assertEquals(MemberModeTap.OpenCard, memberModeTap(tap))
    }

    @Test
    fun aTapOnAnExistingNodeStillChainsTheNextMember() {
        val tap = FrameCanvasTap(worldX = 0.0, worldY = 0.0, nodeId = 3, memberId = null)
        assertEquals(MemberModeTap.Place, memberModeTap(tap))
    }

    @Test
    fun aTapOnEmptyCanvasStillAddsANode() {
        val tap = FrameCanvasTap(worldX = 4.0, worldY = 2.0, nodeId = null, memberId = null)
        assertEquals(MemberModeTap.Place, memberModeTap(tap))
    }

    @Test
    fun aTapThatHitsBothANodeAndAMemberPlacesThroughTheNode() {
        // A node wins: the member under the finger passes through the node, and drawing continues from that node.
        val tap = FrameCanvasTap(worldX = 0.0, worldY = 0.0, nodeId = 3, memberId = 7)
        assertEquals(MemberModeTap.Place, memberModeTap(tap))
    }
}
