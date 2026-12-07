package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfBitmapRenderer
import com.civileg.app.utils.DxfExporter
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The slab sheet must follow the calculation the page shows, not a set of defaults.
 *
 * SlabViewModel.buildDxfDrawing builds the sheet from the solved result and the inputs
 * that produced it, and exportToPdf hands DxfBitmapRenderer.render(that drawing) to the
 * report as its drawing. These tests read the sheet text and render that same bitmap.
 *
 * Panel: 4.0 x 5.0 m, t 150 mm, fcu 25, fy 400, 2.5 dead + 3.0 live, ECP solid.
 * Hand values behind the assertions: cover 20 mm (ECP 203/2025 Table 4-13, exposure
 * class 1, fcu <= 25 N/mm2); the sheet prints spans and thickness as
 * "4000 x 5000 x 150" (fmt prints a whole millimetre value without decimals).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SlabDrawingFollowsTheResultTest {

    private val repo = mockk<DesignRepository>(relaxed = true)

    private fun viewModel() = SlabViewModel(repo, CalculatorEngine(mockk(relaxed = true)))

    private fun solve(vm: SlabViewModel, lx: Double, ly: Double, ts: Double) {
        vm.calculateSlabPro(
            lx = lx, ly = ly, deadLoad = 2.5, liveLoad = 3.0,
            fcu = 25.0, fy = 400.0, ts = ts, preferredDiameter = 12,
            type = CalculatorEngine.SlabType.SOLID, code = DesignCode.ECP,
            prestressForce = 0.0, dropPanelThickness = 0.0, columnSize = 0.0,
            openingWidth = 0.0, openingLength = 0.0, ribWidth = 0.0, ribSpacing = 0.0,
            exposureClass = 1, deflectionConditionsConfirmed = true
        )
        assertNotNull("precondition: the design must produce a result", vm.result.value)
    }

    private fun sheet(vm: SlabViewModel): String {
        val drawing = vm.buildDxfDrawing()
        assertNotNull("the design must produce a drawing", drawing)
        return DxfExporter().renderToString(drawing!!)
    }

    @Test
    fun `the sheet carries the designed geometry, cover and review notes`() {
        val vm = viewModel()
        solve(vm, 4.0, 5.0, 150.0)
        val dxf = sheet(vm)
        assertTrue("the sheet states the designed spans and thickness", dxf.contains("4000 x 5000 x 150"))
        assertTrue(
            "the cover note names the value the calculation used",
            dxf.contains("Cover 20 mm is the value used in the calculation")
        )
        assertTrue(
            "with no unit prices the sheet says the cost is not issued",
            dxf.contains("Steel cost NOT ISSUED")
        )
        assertTrue(
            "the sheet states what it does not design",
            dxf.contains("Bottom mesh of a simply supported slab only")
        )
    }

    @Test
    fun `an input change reaches the sheet`() {
        val vm = viewModel()
        solve(vm, 4.0, 5.0, 150.0)
        assertTrue(sheet(vm).contains("4000 x 5000 x 150"))
        solve(vm, 4.0, 6.0, 200.0)
        val after = sheet(vm)
        assertTrue("the new spans and thickness reach the sheet", after.contains("4000 x 6000 x 200"))
        assertFalse("the previous thickness is gone", after.contains("4000 x 5000 x 150"))
    }

    @Test
    fun `the bitmap handed to the PDF is the designed sheet, not a blank one`() {
        val vm = viewModel()
        solve(vm, 4.0, 5.0, 150.0)
        val bitmap = DxfBitmapRenderer.render(vm.buildDxfDrawing())
        assertNotNull("exportToPdf passes this bitmap to the report", bitmap)
        assertTrue(bitmap!!.width > 0 && bitmap.height > 0)
        val background = bitmap.getPixel(0, 0)
        var different = 0
        for (y in 0 until bitmap.height step 8) {
            for (x in 0 until bitmap.width step 8) {
                if (bitmap.getPixel(x, y) != background) different++
            }
        }
        assertTrue("the sheet must not render blank (differing samples: $different)", different > 100)
    }
}
