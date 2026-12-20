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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The beam PDF's drawing image carries the notes band, and the screen form does not.
 *
 * What this pins: the argument the export passes. `buildDxfDrawing()` never dropped the band - `forScreen` defaults
 * to false - so a test on that call would pass on the commit where the export asked for the screen form and the beam
 * PDF lost the band. The export now calls [BeamViewModel.exportDrawing], and this asserts on that, which is the thing
 * that broke.
 *
 * What it does not cover: that the renderer paints every primitive it parses. A builder that stopped emitting the
 * band fails this test, because the text would not be in the DXF; a renderer that dropped TEXT entities would not,
 * and that is a different test.
 *
 * The band is the only place the sheet's "REVIEW ONLY - NOT A FABRICATION DETAIL" warning appears, so its absence
 * from the exported image is the one thing that could make a beam PDF read as a fabrication drawing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BeamExportDrawingNotesTest {

    private fun viewModel() = BeamViewModel(
        repository = mockk<DesignRepository>(relaxed = true),
        calculatorEngine = CalculatorEngine(mockk(relaxed = true))
    )

    private fun designed(): BeamViewModel {
        val vm = viewModel()
        // Light load on a generous section, with the exposure class entered: a result that is not safe draws no
        // export sheet at all, and this test is about the band, not about the safety gate.
        vm.calculateBeamPro(
            width = 300.0,
            height = 700.0,
            span = 5.0,
            deadLoad = 10.0,
            liveLoad = 5.0,
            fcu = 30.0,
            fy = 420.0,
            preferredDiameter = 16,
            code = DesignCode.ECP,
            supportType = CalculatorEngine.SupportType.HINGED_HINGED,
            exposureClass = EcpExposureClass.FIRST
        )
        AwaitState.value("a beam result", read = { vm.result })
        return vm
    }

    @Test
    fun theExportDrawingCarriesTheReviewOnlyBand() {
        val vm = designed()
        val drawing = vm.exportDrawing()
        assertNotNull("the export has to produce a drawing for a designed beam", drawing)
        val dxf = DxfExporter().renderToString(drawing!!)
        assertTrue(
            "the exported drawing lost the review-only warning, which appears nowhere else in the PDF:\n$dxf",
            dxf.contains("REVIEW ONLY - NOT A FABRICATION DETAIL")
        )
    }

    @Test
    fun theScreenFormIsTheOneWithoutTheBand() {
        // The discriminating half: if both forms carried the band, the assertion above would prove nothing about the
        // argument the export passes.
        val vm = designed()
        val screen = vm.buildDxfDrawing(forScreen = true)
        assertNotNull("the screen form has to draw something for a designed beam", screen)
        val dxf = DxfExporter().renderToString(screen!!)
        assertFalse(
            "the on-screen form must not carry the export band:\n$dxf",
            dxf.contains("REVIEW ONLY - NOT A FABRICATION DETAIL")
        )
    }
}
