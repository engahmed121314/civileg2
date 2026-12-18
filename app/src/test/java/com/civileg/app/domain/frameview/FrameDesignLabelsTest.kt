package com.civileg.app.domain.frameview

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The engines used to bake the build's language into the member label, so a design computed on an Arabic screen
 * printed Arabic inside the English report. The label is now resolved by the surface that prints it.
 */
class FrameDesignLabelsTest {

    @Test
    fun anUnnamedMemberIsLabelledInTheLanguageOfTheSurfaceThatPrintsIt() {
        assertEquals("Member 3", FrameDesignLabels.of(name = "", memberId = 3, arabic = false))
        assertEquals("عضو 3", FrameDesignLabels.of(name = "", memberId = 3, arabic = true))
    }

    @Test
    fun aNameTheUserTypedIsPrintedAsTyped() {
        assertEquals("B1", FrameDesignLabels.of(name = "B1", memberId = 3, arabic = false))
        assertEquals("كمرة السطح", FrameDesignLabels.of(name = "كمرة السطح", memberId = 3, arabic = false))
        assertEquals("B1", FrameDesignLabels.of(name = "B1", memberId = 3, arabic = true))
    }
}
