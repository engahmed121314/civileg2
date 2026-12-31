package com.civileg.app.domain.entities

import com.civileg.app.domain.calculations.FrameAnalysisEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A combination's name is a stored string, and the ECP defaults store the citation in the language they were written in:
 * "مع.3-1" in `name`, "Eq 3-1" in `nameEn`. A page that prints `name` in both languages therefore shows an Arabic citation
 * inside an English label, and a template that writes a member's name in one language shows that script on the other page.
 * These tests pin the rule for both: the page's language decides, and neither prints the other's script.
 */
class FrameComboNameLanguageTest {

    private fun hasArabic(s: String) = s.any { it in '\u0600'..'\u06FF' }

    @Test
    fun `the English page prints the English citation, not the Arabic one`() {
        val ecp = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ECP).first()

        // The premise: the stored name carries the Arabic citation.
        assertTrue("the ECP default name cites the clause in Arabic", hasArabic(ecp.name))

        val english = ecp.displayName(arabic = false)
        assertFalse("the English label carries no Arabic script: $english", hasArabic(english))
        assertTrue(english.contains("Eq 3-1"))
    }

    @Test
    fun `the Arabic page keeps the Arabic citation`() {
        val ecp = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ECP).first()

        val arabic = ecp.displayName(arabic = true)

        assertEquals(ecp.name, arabic)
        assertTrue(hasArabic(arabic))
    }

    @Test
    fun `a combination the modeler typed prints as typed`() {
        val custom = LoadCombinationFrame(name = "My case", dlFactor = 1.4, llFactor = 1.6, wlFactor = 0.0)

        assertEquals("My case", custom.displayName(arabic = false))
        assertEquals("My case", custom.displayName(arabic = true))
    }

    @Test
    fun `every default combination has a name for the English page, in English script`() {
        for (code in DesignCode.entries) {
            for (combo in FrameAnalysisSettings.defaultLoadCombinations(code)) {
                assertTrue("${code.name} combination has no English name", combo.nameEn.isNotBlank())
                val english = combo.displayName(arabic = false)
                assertFalse("${code.name} English label carries Arabic: $english", hasArabic(english))
            }
        }
    }

    /**
     * No template writes a name. The label resolves from the member's role and the sheet's language, so a generated
     * label still never shows the other language's script - the guarantee the named-template tests used to stand on.
     */
    private fun assertNamedByTheSheet(nodes: List<FrameNode>, members: List<FrameMember>) {
        assertTrue("no template member carries a stored name: ${members.map { it.name }}", members.all { it.name.isBlank() })
        for (member in members) {
            val english = com.civileg.app.utils.FrameMemberLabel.of(member, nodes, arabic = false)
            assertFalse("member ${member.id} reads with Arabic script on an English sheet: $english", hasArabic(english))
            val arabicLabel = com.civileg.app.utils.FrameMemberLabel.of(member, nodes, arabic = true)
            assertTrue("member ${member.id} is not named in Arabic on an Arabic sheet: $arabicLabel", hasArabic(arabicLabel))
        }
    }

    @Test
    fun `a template writes no name, and the sheet resolves one in its own language`() {
        val (nodes, members, _) = FrameAnalysisEngine.createSimplePortalFrame()
        assertNamedByTheSheet(nodes, members)
    }

    @Test
    fun `the multi-storey template writes no name either`() {
        val (nodes, members, _) = FrameAnalysisEngine.createMultiStoryFrame(listOf(6.0), listOf(4.0, 3.5), 15.0)
        assertNamedByTheSheet(nodes, members)
    }

    @Test
    fun `a name the modeler typed still wins over the role in either language`() {
        val nodes = listOf(
            FrameNode(id = 1, x = 0.0, y = 0.0, support = SupportType.Fixed),
            FrameNode(id = 2, x = 0.0, y = 3.0, support = SupportType.Free)
        )
        val member = FrameMember(id = 1, nodeI = 1, nodeJ = 2, memberType = FrameMemberType.Column, name = "Grid A column")
        assertEquals("Grid A column", com.civileg.app.utils.FrameMemberLabel.of(member, nodes, arabic = false))
        assertEquals("Grid A column", com.civileg.app.utils.FrameMemberLabel.of(member, nodes, arabic = true))
    }

}
