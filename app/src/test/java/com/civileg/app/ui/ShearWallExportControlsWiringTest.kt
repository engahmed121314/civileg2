// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Wiring guard for the shear wall page's two export controls.
 *
 * The page-artifacts case finds a page's PDF control by the shared report label and its DXF control by the shared
 * drawing description, both read from the app's own resources. The wall page carried a label of its own ("Export
 * PDF") and a DXF button with no description at all, so the case found neither control and recorded a page that
 * exports nothing, while the page exported perfectly well from the screen. That is the failure this test exists to
 * keep out: it reads the page source and requires the shared label and the shared description to be what the two
 * controls carry, so a page-local wording cannot come back.
 */
class ShearWallExportControlsWiringTest {

    private fun screen(): String {
        val candidates = listOf(
            File("src/main/java/com/civileg/app/ui/compose/screens/ShearWallScreen.kt"),
            File("app/src/main/java/com/civileg/app/ui/compose/screens/ShearWallScreen.kt"),
            File("../app/src/main/java/com/civileg/app/ui/compose/screens/ShearWallScreen.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "the shear wall screen was not found from " + File(".").absolutePath +
                    "; looked in " + candidates.joinToString { it.absolutePath }
            )
        return file.readText()
    }

    @Test
    fun `the PDF control carries the shared report label the case matches on`() {
        val text = screen()
        assertTrue(
            "the PDF export control must be labelled with R.string.pdf_report, the label the artifact case looks for; " +
                "a page-local label is a control no case can reach",
            text.contains("label = stringResource(R.string.pdf_report)")
        )
        assertTrue(
            "the page's own export label is back; it reads differently from the shared one, so the case misses the control",
            !text.contains("R.string.sw_export_pdf")
        )
    }

    @Test
    fun `the DXF control carries the shared drawing description the case matches on`() {
        val text = screen()
        assertTrue(
            "the DXF export control must carry R.string.drawing_export_dxf_desc as its icon description, or the case " +
                "cannot see the control and reports a page that offers no DXF export",
            text.contains("iconContentDescription = stringResource(R.string.drawing_export_dxf_desc)")
        )
        assertTrue(
            "the description only reaches the semantics tree through an icon, so the DXF control has to carry one",
            text.contains("icon = Icons.Default.Architecture")
        )
    }
}
