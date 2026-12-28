package com.civileg.app

import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins what the artifact harness accepts as "the tap took".
 *
 * The SELECTION read-back asked isSelected() alone, and a toggleable Row exposes ToggleableState instead: the column
 * case's SBC code chip and seismic-confinement switch both took, the dump printed both, and the case recorded two
 * selection failures. Accepting both states is the fix, and this test is what stops it drifting into accepting
 * everything - the third case is a control that did not change, and it has to stay a failure.
 */
class SelectionReadBackTest {

    /** A selectable chip that took the tap: Selected = true. */
    @Test fun selectedIsASelection() {
        val config = SemanticsConfiguration()
        config.set(SemanticsProperties.Selected, true)
        assertTrue("a control reporting Selected = true is selected", showsSelection(config))
    }

    /** A toggleable Row or switch that took the tap: ToggleableState = On, and no Selected at all. */
    @Test fun toggleableOnIsASelection() {
        val config = SemanticsConfiguration()
        config.set(SemanticsProperties.ToggleableState, ToggleableState.On)
        assertTrue("a control reporting ToggleableState = On is selected", showsSelection(config))
    }

    /** A tap that did not take: every state present, none of them the case's choice. */
    @Test fun aControlThatDidNotChangeIsNot() {
        assertFalse("no state at all is not a selection", showsSelection(SemanticsConfiguration()))
        val off = SemanticsConfiguration()
        off.set(SemanticsProperties.Selected, false)
        assertFalse("Selected = false is not a selection", showsSelection(off))
        val toggledOff = SemanticsConfiguration()
        toggledOff.set(SemanticsProperties.ToggleableState, ToggleableState.Off)
        assertFalse("ToggleableState = Off is not a selection", showsSelection(toggledOff))
        val indeterminate = SemanticsConfiguration()
        indeterminate.set(SemanticsProperties.ToggleableState, ToggleableState.Indeterminate)
        assertFalse("Indeterminate is not the case's choice", showsSelection(indeterminate))
    }
}
