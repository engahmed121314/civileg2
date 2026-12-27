// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The bar-bending report printed a diameter re-parsed from the field, with `?: 16.0` behind it: a 16 mm bar nobody
 * entered, on the schedule the user files. The report must print the diameter the page calculated with, so the export
 * reads it from the viewmodel and no caller can hand it a number of its own.
 */
class RebarExportDiameterTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("cannot find the repository root from ${System.getProperty("user.dir")}")

    private fun vm(): String = File(root, "app/src/main/java/com/civileg/app/viewmodel/RebarToolViewModel.kt").readText()

    private fun exportBody(): String = vm().substringAfter("fun exportToPdf(").substringBefore("\n    fun ")

    @Test
    fun theExportTakesNoDiameterFromItsCaller() {
        val signature = exportBody().substringBefore(") {")
        assertTrue("the export must not take a diameter: $signature", !signature.contains("barDiameter"))
    }

    @Test
    fun theExportReadsTheDiameterThePageCalculatedWith() {
        assertTrue("the export must read the calculated diameter, and report nothing without one",
            Regex("""(?m)^\s*val barDia = lastBarDiameter \?: return$""").containsMatchIn(exportBody()))
    }

    @Test
    fun everyCalculationRecordsTheDiameterItUsed() {
        val recorded = Regex("""(?m)^\s*lastBarDiameter = diameter$""").findAll(vm()).count()
        assertEquals("weight, development length and lap splice each record their diameter", 3, recorded)
    }

    @Test
    fun theCrackWidthResultDoesNotReachTheReport() {
        // The report bundles development length, lap splice and weight. Crack width is a fourth section that is not in
        // it, so its diameter must not become the report's diameter: recording it would print the crack-width bar
        // against the other three sections' numbers.
        val body = exportBody()
        assertTrue("the report must not read the crack-width result: $body", !body.contains("crackWidth"))
        assertTrue("and the crack-width calculation must say why it does not record its diameter",
            vm().contains("Deliberately not recorded as lastBarDiameter"))
    }

    @Test
    fun theScreenInventsNoDiameter() {
        val src = File(root, "app/src/main/java/com/civileg/app/ui/compose/screens/RebarToolScreen.kt").readText()
        val calls = Regex(Regex.escape("viewModel.exportToPdf")).findAll(src).map { m ->
            val open = src.indexOf('(', m.range.last + 1)
            var depth = 0
            var end = src.length
            for (k in open until src.length) {
                when (src[k]) {
                    '(' -> depth++
                    ')' -> { depth--; if (depth == 0) { end = k; break } }
                }
            }
            src.substring(open, end + 1)
        }.toList()
        assertEquals("all three export buttons are checked", 3, calls.size)
        val offenders = calls.filter { it.contains("barDiameter") || it.contains("?:") }
        assertEquals("an export call must not name or invent a diameter: $offenders", emptyList<String>(), offenders)
    }
}
