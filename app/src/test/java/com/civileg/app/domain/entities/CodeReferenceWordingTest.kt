package com.civileg.app.domain.entities

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reference constants are printed beside the checks they name, so each one carries the clause and
 * nothing else: no "clause not verified" qualifier, and no page locator.
 *
 * This is the guard the wording change left behind. The page filter in [BeamNoteArabic] drops a
 * citation-only line on the shape of the citation, not on the qualifier, and the column detailing test
 * asserts the qualifier is absent from the notes it is handed; neither reads these constants, so neither
 * would notice the wording coming back at the source.
 */
class CodeReferenceWordingTest {

    @Test
    fun `no reference constant carries a not-verified qualifier or a page locator`() {
        val offenders = mutableListOf<String>()

        fun scan(type: Class<*>) {
            type.declaredClasses.forEach { scan(it) }
            type.declaredFields
                .filter { it.type == String::class.java }
                .forEach { field ->
                    field.isAccessible = true
                    val text = field.get(null) as? String ?: return@forEach
                    if (text.contains("not verified", ignoreCase = true) ||
                        text.contains("printed", ignoreCase = true)
                    ) {
                        offenders += "${type.simpleName}.${field.name} = $text"
                    }
                }
        }

        scan(CodeReference::class.java)
        assertTrue("reference constants carry a qualifier or a page locator: $offenders", offenders.isEmpty())
    }

}
