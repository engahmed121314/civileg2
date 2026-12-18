package com.civileg.app.utils.exporters

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Both surfaces print the prestress losses from [PTLossTable], and this test is the one that fails on the code
 * before the change: it reads the two source files, so it compiles and runs against the old tree, where the screen
 * formatted all six components itself and the report carried the total alone.
 *
 * Why a source read and not a screen run: this harness has no Compose runtime, no Android framework and no PDF
 * renderer, so neither the card nor the report can be built here. What can be pinned is the thing that actually went
 * wrong - each surface keeping its own copy of the component list - and that is a property of the source.
 */
class PTLossReportParityTest {

    private fun source(rel: String): String {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() }?.readText(charset = Charsets.UTF_8)
            ?: error("file $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    private val components = listOf(
        "elasticShortening", "creep", "shrinkage", "steelRelaxation", "friction", "anchorageSlip"
    )

    @Test
    fun theLossesCardPrintsTheSharedListAndNoLongerItsOwnCopy() {
        val screen = source("main/java/com/civileg/app/ui/compose/screens/PostTensionedScreen.kt")
        assertTrue(
            "the losses card must print PTLossTable.components(result.losses)",
            screen.contains("PTLossTable.components(result.losses)")
        )
        components.forEach { field ->
            assertFalse(
                "the losses card must not format $field itself any more",
                screen.contains("fmt(result.losses.$field)")
            )
        }
    }

    @Test
    fun theReportPrintsEveryComponentBeforeTheTotalItAddsUpTo() {
        val exporter = source("main/java/com/civileg/app/utils/exporters/PostTensionedExporter.kt")
        assertTrue(
            "the report must print PTLossTable.reportRows(losses)",
            exporter.contains("PTLossTable.reportRows(losses)")
        )
        val rowsIndex = exporter.indexOf("*lossRows,")
        val totalIndex = exporter.indexOf("\"Total Losses\" to")
        assertTrue(
            "the components must sit in the report's results table, before the total line",
            rowsIndex > 0 && totalIndex > rowsIndex
        )
    }
}
