package com.civileg.app.domain.calculations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The strap page has one cover, and the sheet prints the one the design ran on.
 *
 * Two literals stood behind this page: the drawing took `cover.toDoubleOrNull() ?: 75.0`, so a blank field became 75
 * on the sheet, and a second drawing call site passed `cover = 75.0` outright. Meanwhile the design never received the
 * field at all. This test is a source check because the defect is the shape of the call, and it goes red on the base
 * commit: both literals and the missing argument are there.
 */
class StrapSheetCoverSourceTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("no repository root above " + System.getProperty("user.dir"))

    private val screen = File(
        root,
        "app/src/main/java/com/civileg/app/ui/compose/screens/StrapFootingScreen.kt"
    ).readText()

    @Test
    fun `no cover literal reaches the sheet`() {
        assertFalse("a blank field must not become 75 on the sheet", screen.contains("cover.toDoubleOrNull() ?: 75.0"))
        assertFalse("a drawing call site must not hard-code the cover", screen.contains("cover = 75.0"))
    }

    @Test
    fun `the sheet prints the cover off the record`() {
        assertTrue(
            "both drawing call sites must print the record's cover",
            screen.split("cover = res.coverMm").size - 1 >= 2
        )
    }

    @Test
    fun `the entered cover reaches the design`() {
        assertTrue(
            "the design call must carry the entered cover, or the field is decoration",
            screen.contains("nCover!!")
        )
    }
}
