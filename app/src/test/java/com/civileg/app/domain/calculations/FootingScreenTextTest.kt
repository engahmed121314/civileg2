package com.civileg.app.domain.calculations

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Three strings on the footing screen that printed English beside Arabic.
 *
 * Two of them reuse resources the app already carries - the back arrow's description and the cost row's "Unavailable (no
 * price basis)" - rather than adding a second name for the same words. The third is a page-authored explanation of a
 * missing service load and gets its own resource.
 */
class FootingScreenTextTest {

    private val screen = "main/java/com/civileg/app/ui/compose/screens/FootingScreen.kt"

    private fun source(rel: String): String {
        val roots = listOf("src/", "app/src/", "../app/src/")
        val file = roots.map { File(it + rel) }.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $rel from ${File(".").absolutePath}")
        return file.readText(Charsets.UTF_8)
    }

    private fun resource(name: String, arabic: Boolean): String {
        val xml = source(if (arabic) "main/res/values-ar/strings.xml" else "main/res/values/strings.xml")
        return Regex("name=\"$name\"[^>]*>([^<]*)<").find(xml)?.groupValues?.get(1).orEmpty()
    }

    @Test
    fun theBackArrowReusesTheSharedDescription() {
        val s = source(screen)
        assertFalse(s.contains("contentDescription = \"Back\""))
        assertTrue(s.contains("contentDescription = stringResource(R.string.back)"))
    }

    @Test
    fun theCostRowReusesTheExistingResource() {
        val s = source(screen)
        assertFalse("the cost row no longer prints its own copy", s.contains("\"Unavailable (no price basis)\""))
        assertTrue(s.contains("stringResource(R.string.column_cost_unavailable)"))
        assertTrue("the existing English is unchanged",
            resource("column_cost_unavailable", arabic = false).contains("Unavailable (no price basis)"))
        assertTrue("and it already reads Arabic",
            resource("column_cost_unavailable", arabic = true).any { it in '\u0600'..'\u06FF' })
    }

    @Test
    fun theServiceLoadExplanationIsTranslated() {
        val s = source(screen)
        assertFalse(s.contains("\"Service-load basis unknown:"))
        assertTrue(s.contains("R.string.footing_service_load_basis_unknown"))
        val en = resource("footing_service_load_basis_unknown", arabic = false)
        val ar = resource("footing_service_load_basis_unknown", arabic = true)
        assertTrue("the English still says what it said", en.startsWith("Service-load basis unknown"))
        assertTrue("it still tells the reader to enter Ps", en.contains("Enter Ps"))
        assertTrue("the Arabic reads Arabic", ar.any { it in '\u0600'..'\u06FF' })
        assertFalse("the Arabic is not the English left standing", ar.contains("Service-load basis unknown"))
        assertTrue("Ps stays Latin in both", ar.contains("Ps") && en.contains("Ps"))
    }
}
