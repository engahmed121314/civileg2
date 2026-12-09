package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Writes the sample sheets to disk so the CI DXF guard has real drawings to examine.
 *
 * The guard (tools/guards/dxf_validate.py) used to be pointed at the repository root, which holds no .dxf files, so its
 * loop body never ran and the job exited 0 having validated nothing. This test produces the files it reads: one DXF per
 * sheet in [DxfLintCases], rendered by the same exporter the page uses, written to app/build/dxf-samples/.
 *
 * The assertion here is the non-emptiness the guard needs: the directory must exist and hold one file per case, because
 * a guard over an empty directory passes for the same reason a loop over an empty list does.
 */
class DxfSampleExportTest {

    @Test
    fun everySampleSheetIsWrittenForTheDxfGuard() {
        val dir = File("build/dxf-samples")
        dir.deleteRecursively()
        assertTrue("could not create ${dir.absolutePath}", dir.mkdirs())

        val cases = DxfLintCases.all
        assertTrue("DxfLintCases is empty: there is nothing for the guard to read", cases.isNotEmpty())

        val written = ArrayList<File>()
        for (case in cases) {
            val dxf = DxfExporter().renderToString(case.build())
            assertTrue("${case.name} rendered no DXF text", dxf.isNotBlank())
            val slug = case.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
            val file = File(dir, "$slug.dxf")
            file.writeText(dxf)
            written += file
        }

        val onDisk = dir.listFiles { f -> f.isFile && f.name.endsWith(".dxf") }.orEmpty()
        assertTrue(
            "wrote ${written.size} sheet(s) but ${onDisk.size} .dxf file(s) are on disk in ${dir.absolutePath}",
            onDisk.size == cases.size
        )
        for (f in onDisk) {
            assertTrue("${f.name} is empty", f.length() > 0L)
        }
        println("DXF samples for the guard: ${dir.absolutePath} (${onDisk.size} file(s))")
    }
}
