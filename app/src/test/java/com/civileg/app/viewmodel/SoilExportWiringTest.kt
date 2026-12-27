// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The soil report and the soil DXF both printed numbers re-parsed from the page, three of them with a fallback: an
 * applied moment of 0.0 and a 500 mm column. A sheet must show the design that was run, so both exports read the
 * inputs the design ran on and neither takes a dimension as a parameter.
 */
class SoilExportWiringTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("cannot find the repository root from ${System.getProperty("user.dir")}")

    private fun vm(): String = File(root, "app/src/main/java/com/civileg/app/viewmodel/SoilStructureViewModel.kt").readText()

    private fun body(fn: String): String = vm().substringAfter("fun $fn(").substringBefore("\n    fun ")

    @Test
    fun bothExportsReadTheDesignsInputs() {
        for (fn in listOf("exportToPdf", "exportDxf")) {
            assertTrue("$fn must read the design's inputs",
                Regex("""(?m)^\s*val i = lastInputs \?: return$""").containsMatchIn(body(fn)))
        }
    }

    @Test
    fun neitherExportTakesADimensionAsAParameter() {
        val dims = """(foundationLengthMm|foundationWidthMm|foundationThicknessMm|columnLoadKN|momentKNm|soilBearingCapacityKpa|soilUnitWeightKNm3|frictionAngleDeg|embedmentDepthMm)"""
        for (fn in listOf("exportToPdf", "exportDxf")) {
            val signature = body(fn).substringBefore(") {")
            assertTrue("$fn must not take a design number: $signature",
                !Regex("""(?m)^\s*$dims\s*:\s*Double""").containsMatchIn(signature))
        }
    }

    /** The text of a call, from its open parenthesis to the matching one, so a nested call cannot end the slice. */
    private fun callAt(src: String, from: Int): String {
        val open = src.indexOf('(', from)
        var depth = 0
        for (k in open until src.length) {
            when (src[k]) {
                '(' -> depth++
                ')' -> { depth--; if (depth == 0) return src.substring(open, k + 1) }
            }
        }
        return src.substring(open)
    }

    @Test
    fun everyValueTheDxfExportUsesIsBoundInsideIt() {
        // The first cut of this patch used gwtDepthM inside exportDxf without declaring it, and CI caught what the
        // patch did not: the body read a name that was a parameter of the sibling function. The line and the signature
        // are checked together so the two cannot drift again.
        val b = body("exportDxf")
        val signature = b.substringBefore(") {")
        assertTrue("the body passes the water table to the drawing", b.contains("waterTableDepthM = gwtDepthM"))
        assertTrue("so the signature must declare it: $signature",
            Regex("""(?m)^\s*gwtDepthM\s*:\s*Double\?""").containsMatchIn(signature))
    }

    @Test
    fun theScreenPassesNoNumericFallback() {
        val src = File(root, "app/src/main/java/com/civileg/app/ui/compose/screens/SoilStructureScreen.kt").readText()
        val calls = listOf("viewModel.exportToPdf", "viewModel.exportDxf")
            .flatMap { name -> Regex(Regex.escape(name)).findAll(src).map { callAt(src, it.range.last + 1) } }
        assertEquals("the screen must call both exports", 2, calls.size)
        val offenders = calls.filter { it.contains("?:") || it.contains("!!") }
        assertEquals("the export calls must not invent a number: $offenders", emptyList<String>(), offenders)
    }
}
