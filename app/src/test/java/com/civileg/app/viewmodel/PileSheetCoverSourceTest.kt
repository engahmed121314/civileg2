package com.civileg.app.viewmodel

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pile cap sheet must be drawn with the cover the design was made with.
 *
 * It was drawn with a literal 75 mm in the view model while the screen passed the typed cover to the engine,
 * so a user who entered 50 mm got a sheet drawn at 75 mm - a wrong number on a drawing, not a default
 * question. The guard pins the cure at its three points: the result carries the cover, the three code lanes
 * fill it from the input, and the view model reads it from the result instead of writing its own.
 */
class PileSheetCoverSourceTest {

    private fun source(rel: String): String {
        val tried = listOf(File("src/main/java/$rel"), File("app/src/main/java/$rel"))
        val found = tried.firstOrNull { it.exists() }
            ?: error("$rel not found; tried ${tried.joinToString { it.absolutePath }}")
        return found.readText()
    }

    @Test
    fun `the sheet's cover comes from the design, not from a literal in the view model`() {
        val vm = source("com/civileg/app/viewmodel/PileFoundationViewModel.kt")
        assertFalse(
            "PileFoundationViewModel still writes the sheet's cover as a literal, so a typed cover is drawn over",
            vm.contains("coverMm = 75.0")
        )
        assertTrue(
            "PileFoundationViewModel does not read the sheet's cover from the design result",
            vm.contains("coverMm = res.capCoverMm")
        )
    }

    @Test
    fun `the result carries the cover and all three code lanes fill it from the input`() {
        assertTrue(
            "PileDesignResult does not carry the cover the design used",
            source("com/civileg/app/domain/PileDesignResult.kt").contains("val capCoverMm: Double")
        )
        for (lane in listOf(
            "com/civileg/app/domain/calculations/ecp/ECPPileFoundation.kt",
            "com/civileg/app/domain/calculations/aci/ACIPileFoundation.kt",
            "com/civileg/app/domain/calculations/sbc/SBCPileFoundation.kt"
        )) {
            assertTrue("$lane does not echo the input cover into the result", source(lane).contains("capCoverMm = input.capConcreteCover"))
        }
    }
}
