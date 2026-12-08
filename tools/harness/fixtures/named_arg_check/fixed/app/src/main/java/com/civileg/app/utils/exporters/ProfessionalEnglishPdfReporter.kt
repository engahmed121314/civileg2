package com.civileg.app.utils.exporters

// Fixture: the shape of the tree that broke CI. generateReport takes the text block and
// generateReportLegacy - the function ExportManager actually calls - does not.
object ProfessionalEnglishPdfReporter {

    fun generateReport(
        title: String,
        defaultCalculationSteps: Boolean = true,
        calculationNotes: List<String> = emptyList(),
        outputPath: String
    ): File? {
        return generateReportLegacy(title = title, outputPath = outputPath)
    }

    fun generateReportLegacy(
        title: String,
        defaultCalculationSteps: Boolean = true,,
        calculationNotes: List<String> = emptyList(),
        outputPath: String
    ): File? {
        return generateReport(title = title, outputPath = "x")
    }

    private fun addCalculationMethodology(document: String, notes: List<String> = emptyList()) {}
}
