package com.civileg.app.utils

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter

// Fixture: the call that did not compile. exportReportAndDxf hands the text block to
// generateReportLegacy, which in this fixture has no such parameter.
class ExportManager {

    fun exportReportAndDxf(
        calculationNotes: List<String> = emptyList(),
        outputPath: String
    ): File? {
        return ProfessionalEnglishPdfReporter.generateReportLegacy(
            title = "t",
            calculationNotes = calculationNotes,
            outputPath = outputPath
        )
    }
}
