// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall page and the report say which axial load the 6-8-3-5 (c) test was made against.
 *
 * The engine has one axial load and no load combinations, so the threshold is applied to whatever the user entered.
 * A reader who assumes it was applied to the earthquake combination will take a credited concrete term at face value
 * on a wall the print says must neglect it. The sentence has to survive in both surfaces, and in Arabic.
 */
class ECPWallAxialBasisNoteTest {

    // Resolved by walking up from the working directory rather than from a fixed prefix: Gradle runs this test with
    // the module directory as its working directory, so a path beginning "app/" resolves to "app/app/..." and the
    // file is never found - which is how this test passed where it was written and failed in CI. Both forms are
    // tried at each level, so it works from the module directory and from the repository root.
    private val engine: File = run {
        val rel = "src/main/java/com/civileg/app/domain/calculations/ecp/ECPShearWall.kt"
        generateSequence(File("").absoluteFile) { it.parentFile }
            .flatMap { dir -> sequenceOf(File(dir, "app/$rel"), File(dir, rel)) }
            .firstOrNull { it.isFile }
            ?: File(rel)
    }

    /** The sentence as the engine actually emits it: a copy in the test would pass while the engine said something
     *  else, which is the defect this is meant to catch. */
    private fun theSentence(): String {
        assertTrue("engine source is missing: ${engine.path}", engine.isFile)
        val line = engine.readLines().firstOrNull {
            it.contains("codeNotes.add(") && it.contains("6-8-3-5 (c) test is made against")
        }
        assertTrue("the engine no longer states which axial load the test used", line != null)
        return line!!.substringAfter("codeNotes.add(\"").substringBeforeLast("\")")
    }

    @Test
    fun theSentenceSaysWhichNumberTheTestUsed() {
        val note = theSentence()
        assertTrue("names the clause: $note", note.contains("6-8-3-5"))
        assertTrue("names the input: $note", note.contains("axial load entered"))
        assertTrue("says what to check it with: $note", note.contains("maximum axial compression"))
        assertTrue("names the combination: $note", note.contains("earthquake combination"))
    }

    @Test
    fun thePageCanWordItInArabic() {
        val note = theSentence()
        val arabic = ShearWallNoteArabic.reason(note)
        assertFalse("left in English on an Arabic page: $arabic", arabic == note)
        assertTrue("no Arabic script: $arabic", arabic.any { it in '\u0600'..'\u06FF' })
        assertTrue("lost the clause: $arabic", arabic.contains("6-8-3-5"))
    }
}
