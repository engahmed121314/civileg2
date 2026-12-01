package com.civileg.app.domain.drawing

/**
 * Platform seam for drawing PDFs.
 *
 * The engines and [SheetComposer] produce a [DrawingScene]; each platform supplies the
 * renderer that turns it into PDF bytes (iText on Android in :app, a native renderer on
 * iOS/HarmonyOS). Implementations must not recompute any design value: they only draw
 * what the scene contains, so the screen, PDF and DXF stay identical.
 */
fun interface DrawingPdfRenderer {
    fun renderToPdfBytes(scene: DrawingScene): ByteArray
}
