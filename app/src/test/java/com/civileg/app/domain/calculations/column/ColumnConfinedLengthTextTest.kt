package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.7.5.1's confined length reaches a reader.
 *
 * The engine has filled `ColumnResult.confinementLength` since the clause was added - 1100.0 for an SBC column and
 * 0.0 for ACI, which holds no such rule - and the only reader in the tree was a test asserting those two numbers.
 * A clause that tells a detailer where the hinge-zone ties start and stop was held in a field no surface printed.
 *
 * The mapping is tested here rather than through a whole ColumnResult, so the two cases that matter are pinned
 * without building one: a positive length becomes the sentence with its clause, and 0.0 becomes nothing at all
 * rather than a printed zero, which would read as a computed confined length of nothing.
 */
class ColumnConfinedLengthTextTest {

    @Test
    fun anSbcColumnPrintsTheLengthWithItsClause() {
        val text = ColumnOutputModel.confinedLengthText(1100.0)
        assertTrue("a positive confined length must reach the reader: $text", text != null)
        assertTrue("the sentence must carry the clause that produced it: $text", text!!.contains("18.7.5.1"))
        assertTrue("the sentence must carry the number: $text", text.contains("1100"))
    }

    @Test
    fun aCodeWithNoConfinedLengthRulePrintsNothing() {
        assertNull("0.0 is the engine's way of saying the code holds no such rule; printing it would be a zero " +
            "where the app means nothing", ColumnOutputModel.confinedLengthText(0.0))
    }

    @Test
    fun theSentenceNamesTheTermsOfTheClause() {
        val text = ColumnOutputModel.confinedLengthText(450.0)!!
        assertTrue("18.7.5.1 is the greatest of three terms and the sentence must say which: $text",
            text.contains("column depth") && text.contains("clear span") && text.contains("450"))
    }
}
