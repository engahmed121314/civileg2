package com.civileg.app.utils

import android.util.Log
import com.civileg.app.domain.calculations.utils.BbsEntry
import java.io.File
import java.io.FileOutputStream

/**
 * File and logging side of [DxfExporter]. The DXF writer itself lives in the pure
 * :core:calculations module and only produces text ([DxfExporter.renderToString]);
 * these extensions persist it on Android. Call syntax is unchanged
 * (`DxfExporter().exportDxf(...)`, `DxfExporter.writeSibling(...)`,
 * `exporter.exportSiteLayout(...)`); callers outside this package import the extension.
 */
private const val TAG = "DxfExporter"

/**
 * Write a DXF companion (`<pdfName>.dxf`) next to [pdfFile].
 * Best-effort: returns the DXF file, or null if writing failed.
 */
fun DxfExporter.Companion.writeSibling(
    pdfFile: File,
    drawing: DxfDrawable,
    bbsEntries: List<BbsEntry> = emptyList()
): File? = try {
    val dxf = File(pdfFile.parentFile, pdfFile.nameWithoutExtension + ".dxf")
    DxfExporter().exportDxf(drawing, dxf.absolutePath, bbsEntries)
} catch (e: Exception) {
    Log.e(TAG, "DXF companion export failed: ${e.message}", e)
    null
}

/**
 * Export a [DxfDrawable] to a `.dxf` file.
 *
 * @return the written file, or null when the drawing could not be persisted.
 */
fun DxfExporter.exportDxf(
    drawing: DxfDrawable,
    outputPath: String,
    bbsEntries: List<BbsEntry> = emptyList()
): File? {
    val content = this.renderToString(drawing, bbsEntries)
    return try {
        val file = File(outputPath)
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { out -> out.write(content.toByteArray(Charsets.US_ASCII)) }
        file
    } catch (e: Exception) {
        Log.e(TAG, "DXF export failed: ${e.message}", e)
        null
    }
}

/**
 * Legacy export for site layout (backward compatibility).
 * Writes a complete DXF sheet: plot boundary, axes, columns and footings.
 */
fun DxfExporter.exportSiteLayout(
    columns: List<ColumnLoad>,
    plotWidth: Double,
    plotLength: Double,
    soilCapacity: Double = 200.0,
    outputPath: String
): File {
    val widthMm = plotWidth * 1000.0
    val lengthMm = plotLength * 1000.0
    val drawing = DxfDrawable { ex ->
        ex.addSheetFrame(
            contentWidth = widthMm,
            contentHeight = lengthMm,
            title = "SITE GENERAL LAYOUT",
            subtitle = "Column positions and footing outlines",
            scaleText = "1:100"
        )
        ex.addPolyline(
            listOf(0.0 to 0.0, widthMm to 0.0, widthMm to lengthMm, 0.0 to lengthMm),
            "0",
            closed = true
        )
        columns.map { it.x }.distinct().sorted().forEach { x ->
            ex.addLine2D(x, -1000.0, x, lengthMm + 1000.0, "AXES")
        }
        columns.map { it.y }.distinct().sorted().forEach { y ->
            ex.addLine2D(-1000.0, y, widthMm + 1000.0, y, "AXES")
        }
        columns.forEach { col ->
            ex.addPolyline(
                listOf(
                    (col.x - col.width / 2.0) to (col.y - col.depth / 2.0),
                    (col.x + col.width / 2.0) to (col.y - col.depth / 2.0),
                    (col.x + col.width / 2.0) to (col.y + col.depth / 2.0),
                    (col.x - col.width / 2.0) to (col.y + col.depth / 2.0)
                ),
                "COLUMNS",
                closed = true
            )
            val footingSide = Math.sqrt((col.axialLoad * 1.1) / soilCapacity) * 1000.0
            ex.addPolyline(
                listOf(
                    (col.x - footingSide / 2.0) to (col.y - footingSide / 2.0),
                    (col.x + footingSide / 2.0) to (col.y - footingSide / 2.0),
                    (col.x + footingSide / 2.0) to (col.y + footingSide / 2.0),
                    (col.x - footingSide / 2.0) to (col.y + footingSide / 2.0)
                ),
                "FOOTINGS",
                closed = true
            )
            ex.addText(col.x + col.width / 2.0, col.y + col.depth / 2.0, col.id, 150.0, "TEXT")
        }
    }
    val file = File(outputPath)
    this.exportDxf(drawing, file.absolutePath)
    return file
}
