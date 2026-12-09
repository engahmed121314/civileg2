package com.civileg.app.utils.exporters

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The title block prints the saved project record, and blank where nothing has been saved.
 *
 * The report config used to open on "Civil EG Project", "Structural Engineer" and "Civil EG", so a sheet handed to a
 * client carried a project name and an engineer who do not exist. A blank field is honest; a placeholder is a claim.
 */
class ReportConfigTitleBlockTest {

    @Test
    fun `the default title block invents nothing`() {
        val config = ProfessionalEnglishPdfReporter.ReportConfig()
        assertEquals("project name must be blank until one is saved", "", config.projectName)
        assertEquals("engineer name must be blank until one is saved", "", config.engineerName)
        assertEquals("company name must be blank until one is saved", "", config.companyName)
    }

    @Test
    fun `a saved record is carried through unchanged`() {
        val config = ProfessionalEnglishPdfReporter.ReportConfig(
            projectName = "Zahraa Tower", engineerName = "A. Magdy", companyName = "Civil EG"
        )
        assertEquals("Zahraa Tower", config.projectName)
        assertEquals("A. Magdy", config.engineerName)
        assertEquals("Civil EG", config.companyName)
    }
}
