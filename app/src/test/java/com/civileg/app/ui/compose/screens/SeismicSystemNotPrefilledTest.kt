// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The SBC page does not open on a structural system.
 *
 * The system is the Table 12-1 row that supplies R, and R divides the base shear. The page opened on C4 (special
 * reinforced concrete moment frames, R = 6.5), the second-highest R of the fourteen rows, so an engineer who never
 * opened the list got almost the smallest seismic force the page can produce, for a system nobody stated.
 *
 * The refusal itself is pinned in SeismicRequiredInputsTest. What a JVM test cannot press is the dropdown, so this
 * reads the screen: the state starts null and no row of the table is written into it. A source test is the weak
 * shape; what would replace it is a case that opens the page and asserts the system dropdown reads "not selected".
 */
class SeismicSystemNotPrefilledTest {

    private fun screenSource(): String {
        val rel = "main/java/com/civileg/app/ui/compose/screens/SeismicScreen.kt"
        val candidates = listOf(File("src/$rel"), File("app/src/$rel"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("SeismicScreen.kt not found from ${File(".").absolutePath}; tried $candidates")
        return file.readText()
    }

    @Test
    fun `the structural system starts unselected`() {
        val source = screenSource()
        assertTrue(
            "the system state does not start empty",
            source.contains("var sbcSystemCode by remember { mutableStateOf<String?>(null) }")
        )
        assertFalse(
            "a Table 12-1 row is still written into the system state as its initial value",
            Regex("""var sbcSystemCode by remember \{ mutableStateOf\(""").containsMatchIn(source)
        )
    }

    @Test
    fun `the system reaches the engine only after the page refuses a blank one`() {
        val source = screenSource()
        assertTrue(
            "the calculate path does not require the system before it builds the engine input",
            source.contains("val system = sbcSystemCode?.takeIf { it.isNotBlank() }")
        )
        assertFalse(
            "the engine input still reads the system state directly",
            source.contains("system = SbcSeismicSystems.byCode(sbcSystemCode)")
        )
    }
}
