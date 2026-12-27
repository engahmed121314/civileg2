// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.utils.ExportManager
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Runs the report generation that the Bolted and Welded Report buttons call, with the inputs the steel page
 * sample uses (M20 8.8, 4 bolts, 84.8 kN per bolt, 29%; fillet 6 mm x 200 mm, 184.0 kN, 54%). A device run saw
 * no bolted PDF at all, and the writer only logs why it returns null, so this puts the reason in a test report.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SteelConnectionPdfGenerationTest {
    private fun generate(designType: String, titleEn: String, name: String, capacity: Double, ratio: Double): File? {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val out = File(context.cacheDir, "$name.pdf")
        return ExportManager(context).exportReportAndDxf(
            titleAr = "-",
            titleEn = titleEn,
            subtitle = "Code: ECP 205",
            designType = designType,
            inputs = mapOf("Design Code" to "ECP 205"),
            results = mapOf(
                "Total Capacity" to "${String.format("%.1f", capacity)} kN",
                "Status" to ConnectionExportStatus.statusText(ratio, true)
            ),
            safetyChecks = ConnectionExportStatus.checks("Capacity", capacity, ratio, true),
            isSafe = ConnectionExportStatus.isSafe(ratio, true),
            assessmentPending = !ConnectionExportStatus.isAssessed(ratio, true),
            drawingBitmap = null,
            outputPath = out.absolutePath
        ).pdfFile
    }

    @Test fun boltedReportIsWritten() {
        val f = generate("Bolted Connection", "Bolted Connection Design Report", "bolt", 339.3, 0.295)
        assertNotNull("bolted report returned no file", f)
        assertTrue(f!!.exists() && f.length() > 100)
    }

    @Test fun weldedReportIsWritten() {
        val f = generate("Welded Connection", "Welded Connection Design Report", "weld", 184.0, 0.543)
        assertNotNull("welded report returned no file", f)
        assertTrue(f!!.exists() && f.length() > 100)
    }
}
