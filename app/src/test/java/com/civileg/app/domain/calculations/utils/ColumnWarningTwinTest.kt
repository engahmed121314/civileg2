package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class ColumnWarningTwinTest {

    @Test
    fun `english warning keeps its own text`() {
        assertEquals(
            "Shear: Vu 20 > phi Vc 18",
            columnEnglishTwin("Shear: Vu 20 > phi Vc 18", null)
        )
    }

    @Test
    fun `arabic warning with no twin is marked, not handed on bare`() {
        val arabic = "التحقق من النسبة"
        assertEquals(NOT_ENGLISH_WARNING + arabic, columnEnglishTwin(arabic, null))
    }

    @Test
    fun `twin wins over the marker`() {
        assertEquals("Ratio check", columnEnglishTwin("التحقق من النسبة", "Ratio check"))
    }
}
