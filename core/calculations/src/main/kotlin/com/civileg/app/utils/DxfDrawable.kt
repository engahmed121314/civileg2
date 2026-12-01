package com.civileg.app.utils

/**
 * Interface for objects that can be exported to DXF.
 * Implement this in your drawing data classes.
 */
fun interface DxfDrawable {
    /**
     * Export this drawing to the given DxfExporter.
     */
    fun exportToDxf(exporter: DxfExporter)
}
