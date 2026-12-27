// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The drawing's annotations are placed from the model: a label that would print on top of one already placed is moved
 * clear of it. The case that made this necessary is a single-bay frame, where the member length and the height
 * dimension land on the same face of the same short member.
 */
class LabelLayoutTest {

    @Test
    fun aLabelWithRoomIsLeftWhereItIs() {
        val placed = listOf(LabelBox(0f, 0f, 40f, 14f))
        val box = LabelBox(200f, 200f, 60f, 14f)
        assertEquals(box, placeClear(box, placed))
    }

    @Test
    fun aLabelThatWouldLandOnAPlacedLabelMovesBelowIt() {
        // The rotated height dimension: 24 px wide, as tall as its text is long.
        val heightLabel = LabelBox(195f, 780f, 24f, 70f)
        val memberLabel = LabelBox(210f, 800f, 60f, 14f)
        val placed = placeClear(memberLabel, listOf(heightLabel))
        assertFalse(placed.overlaps(heightLabel, 4f))
        assertTrue("it keeps its own x", placed.x == memberLabel.x)
        assertTrue("it moves down, clear of the label it would have covered", placed.y > memberLabel.y)
    }

    @Test
    fun twoLabelsOnShortMembersDoNotOverlapEachOther() {
        // Two columns one metre apart at this scale: the anchors are closer together than the labels are wide.
        val placed = mutableListOf<LabelBox>()
        for (x in listOf(100f, 130f)) {
            val box = placeClear(LabelBox(x, 300f, 60f, 14f), placed)
            placed += box
        }
        assertFalse(placed[0].overlaps(placed[1], 4f))
    }

    @Test
    fun aStackOfCollidingLabelsReadsInTheOrderItWasPlaced() {
        val placed = mutableListOf<LabelBox>()
        for (i in 0 until 4) placed += placeClear(LabelBox(50f, 100f, 80f, 14f), placed)
        for (i in 0 until placed.size) {
            for (j in i + 1 until placed.size) {
                assertFalse("labels $i and $j overlap", placed[i].overlaps(placed[j], 4f))
            }
        }
        assertEquals(placed.map { it.y }, placed.map { it.y }.sorted())
    }
}
