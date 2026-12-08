package com.civileg.app.shared.state

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one rule the pages share: a result belongs to the inputs it was computed from, and nothing else.
 *
 * TEST-SNAPSHOT-1: equal inputs match, a changed input does not.
 * TEST-SNAPSHOT-2: a page with no snapshot blocks, because it cannot show which inputs the result belongs to.
 */
class InputSnapshotTest {

    private data class Inputs(val spanM: Double, val loadKnM: Double)

    @Test
    fun equalInputsMatch() {
        val snap = InputSnapshot.of(Inputs(5.0, 20.0))
        assertTrue(snap.stillMatches(Inputs(5.0, 20.0)))
        assertFalse(snap.blocksResult(Inputs(5.0, 20.0)))
    }

    @Test
    fun changedInputBlocks() {
        val snap = InputSnapshot.of(Inputs(5.0, 20.0))
        assertTrue(snap.blocksResult(Inputs(5.0, 21.0)))
    }

    @Test
    fun stringKeyWorksTheSameWay() {
        val snap = InputSnapshot.of("5.0|20.0|25|360")
        assertFalse(snap.blocksResult("5.0|20.0|25|360"))
        assertTrue(snap.blocksResult("5.0|20.0|30|360"))
    }

    @Test
    fun noSnapshotBlocks() {
        val none: InputSnapshot<Inputs>? = null
        assertTrue(none.blocksResult(Inputs(5.0, 20.0)))
    }
}
