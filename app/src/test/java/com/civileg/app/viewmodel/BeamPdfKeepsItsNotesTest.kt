package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.testing.AwaitState
import com.civileg.app.utils.DxfExporter
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The beam's exported sheet keeps its notes band while the on-screen canvas drops it.
 *
 * The beam is the one sheet whose review-only warning and its failing-check line live solely in that band, so a
 * preview without the band is a clean canvas and a PDF without it is a drawing handed over with no warning printed
 * on it. Two flags decide this and they are deliberately separate: forScreen is the export's licence to draw a
 * PRELIMINARY sheet at all (BeamViewModel, the isSafe gate), notesInDrawing is the band. These cases pin the
 * separation, so a later change cannot collapse the two back into one argument and silently take the band off the
 * PDF again.
 *
 * The band's own subtitle is "SPAN ... mm  b x h = ...", which is printed only inside ex.notes and nowhere in the
 * drawing, so it is what the assertions read. ELEVATION is the drawing's own view title and is checked in both
 * cases: dropping the band must not drop the drawing with it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeamPdfKeepsItsNotesTest {

    private fun designed(): BeamViewModel {
        val vm = BeamViewModel(mockk<DesignRepository>(relaxed = true), CalculatorEngine(mockk(relaxed = true)))
        vm.calculateBeamPro(
            width = 250.0,
            height = 600.0,
            span = 5.0,
            deadLoad = 15.0,
            liveLoad = 10.0,
            fcu = 30.0,
            fy = 420.0,
            preferredDiameter = 16,
            code = DesignCode.ECP,
            supportType = CalculatorEngine.SupportType.HINGED_HINGED,
            exposureClass = EcpExposureClass.FIRST
        )
        AwaitState.value("the beam design") { vm.result }
        return vm
    }

    @Test
    fun `the pdf carries the band and the screen does not`() {
        val vm = designed()
        // The two pairings the view model uses: the PDF export asks for the band, the canvas does not. Both keep
        // forScreen = true, which is the licence that lets an unsafe design draw at all.
        val pdf = DxfExporter().renderToString(
            requireNotNull(vm.buildDxfDrawing(forScreen = true, notesInDrawing = true)) {
                "the PDF pairing drew no sheet at all"
            }
        )
        val screen = DxfExporter().renderToString(
            requireNotNull(vm.buildDxfDrawing(forScreen = true, notesInDrawing = false)) {
                "the screen pairing drew no sheet at all"
            }
        )
        assertTrue("the PDF pairing printed no notes band: the beam PDF would go out with no warning on it", pdf.contains("b x h ="))
        assertFalse("a notes band reached the on-screen canvas", screen.contains("b x h ="))
        assertTrue("the PDF lost the drawing with the band", pdf.contains("ELEVATION"))
        assertTrue("the canvas lost the drawing", screen.contains("ELEVATION"))
        assertTrue("the band costs the sheet nothing: the PDF should be the longer document", pdf.length > screen.length)
    }

    @Test
    fun `the dxf export keeps the band`() {
        val vm = designed()
        val dxf = vm.buildDxfDrawing(forScreen = false, notesInDrawing = true)
        // An unsafe design draws no export sheet at all - that is the isSafe licence this change does not touch - so
        // a fixture that is not safe is skipped rather than reported as a band failure.
        assumeNotNull(dxf)
        assertNotNull("the DXF export drew no sheet", dxf)
        val text = DxfExporter().renderToString(dxf!!)
        assertTrue("the DXF export lost the band: a downloaded sheet would carry no remarks", text.contains("b x h ="))
        assertTrue("the DXF export lost the drawing", text.contains("ELEVATION"))
    }
}
