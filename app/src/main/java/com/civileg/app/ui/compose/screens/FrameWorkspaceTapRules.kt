// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

/**
 * What a tap does while the member tool is active.
 *
 * Drawing a frame means placing several members in a row, so the member tool stays active after each placement: a tap
 * on an existing node chains the next member from the pending node, and a tap on empty canvas adds a node. The one tap
 * that must place nothing is a tap that lands on a member already drawn with no node under it - that is a user asking
 * to read the member, and adding a node and a member on top of it draws a duplicate over the member being looked at.
 */
enum class MemberModeTap { OpenCard, Place }

fun memberModeTap(tap: FrameCanvasTap): MemberModeTap =
    if (tap.nodeId == null && tap.memberId != null) MemberModeTap.OpenCard else MemberModeTap.Place
