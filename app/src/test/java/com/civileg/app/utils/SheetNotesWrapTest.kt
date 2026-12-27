// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The notes block on a sheet: a wrapped bulleted warning hangs its tail under the bullet text, so the
 * continuation cannot be read as a new note, and no word is lost either way.
 */
class SheetNotesWrapTest {

    private val warning = "- Punching shear at the edge column is not verified: the moment-transfer sign convention is not fixed in the supplied text, so the section d/2 beyond the reinforced zone is left out and the outer perimeter has to be re-checked by hand"

    @Test
    fun aWrappedBulletHangsItsTailUnderTheBulletText() {
        val out = ElementDxfDrawings.wrapNoteLine(warning, 60)
        assertTrue("the warning must wrap at all, or this test proves nothing: $out", out.size > 1)
        assertTrue("the first line keeps the bullet: $out", out[0].startsWith("- "))
        out.drop(1).forEach { assertTrue("a continuation hangs under the bullet text: [$it]", it.startsWith("    ")) }
        assertEquals("every word is kept", warning.split(' '), out.joinToString(" ").split(' ').filter { it.isNotEmpty() })
    }

    @Test
    fun aPlainNoteStillWrapsFlush() {
        val note = "Section 3:1, plan at true scale, rib positions are a schematic (centred in the panel); cover 25 mm"
        val out = ElementDxfDrawings.wrapNoteLine(note, 40)
        assertTrue("the note must wrap: $out", out.size > 1)
        assertTrue("a plain note gains no indent: $out", out.drop(1).none { it.startsWith(" ") })
        assertEquals("every word is kept", note.split(' '), out.joinToString(" ").split(' ').filter { it.isNotEmpty() })
    }

    /**
     * The status sentence a footing sheet prints. At the wrong character budget the break used to land inside the
     * phrase, and the notes block then held a line reading only "ISSUED" - a document status the sheet never wrote,
     * beside a bar table reading TOTAL (PRELIMINARY). The phrase stays whole at every budget the block can choose.
     */
    @Test
    fun aNegatedStatusIsNeverSplitFromItsNegation() {
        val note = "Pile and footing calcs, bearing and punching are assessed on the result page, not by this drawing. Cut lengths PRELIMINARY; steel cost NOT ISSUED"
        for (budget in 20..160) {
            val out = ElementDxfDrawings.wrapNoteLine(note, budget)
            assertTrue("the note must keep every word at budget $budget: $out",
                out.joinToString(" ").split(' ').filter { it.isNotEmpty() } == note.split(' '))
            assertTrue("NOT ISSUED is one atom, so it is never split at budget $budget: $out",
                out.any { it.contains("NOT ISSUED") })
            assertFalse("no line may be the bare word ISSUED at budget $budget: $out",
                out.any { it.trim() == "ISSUED" })
            assertFalse("no line may end at NOT and leave its word behind at budget $budget: $out",
                out.any { it.trim() == "NOT" })
        }
    }
}
