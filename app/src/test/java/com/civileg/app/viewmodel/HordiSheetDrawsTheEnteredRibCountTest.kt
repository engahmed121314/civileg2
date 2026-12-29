package com.civileg.app.viewmodel

import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.JoistDetailCase
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.utils.DxfExporter
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The hordi sheet draws the panel the case states, not a capped version of it.
 *
 * The page used to derive the sheet's rib count as `actualRibCount.coerceIn(1, 12)`. Two things were wrong with that
 * and both are on the same sheet: a 14-rib panel was drawn as 12 ribs and titled "PLAN (12 RIBS ALONG THE SPAN)", while
 * the quantity beside it multiplied the one-rib take-off by the count the user entered; and a case that stated no count
 * at all was drawn as a one-rib strip instead of being refused. Neither statement was true of the member, and nothing
 * on the sheet said the count had been cut.
 *
 * The cap was not protecting a drawable width: this sheet carries no paper frame (it is model space, framed by its own
 * content), so a wide panel makes a wide drawing rather than a smaller one. That is why the fix is to draw the true
 * count and to say on the sheet what the panel is, not to scale or to refuse.
 *
 * The assertions are whole sentences and a whole text, read out of the emitted DXF rather than recomputed from the
 * inputs: the numbers below are what the sheet actually prints. They fail on the capped page - the title reads
 * "PLAN (12 RIBS ALONG THE SPAN)" for a 14-rib case and the panel sentence does not exist - and pass once the count is
 * the case's own.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HordiSheetDrawsTheEnteredRibCountTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val support = JoistDetailCase.Support(
        JoistDetailCase.Restraint.SIMPLE, JoistDetailCase.SupportMaterial.CONCRETE, 1000.0, 0.0, 900.0
    )

    /**
     * The case ECP2020JoistBottomTakeoffTest designs from, with the rib count as the only variable: 5.0 m clear span,
     * 500 mm rib spacing, 150 x 200 rib under a 50 topping, 2 dia 16 per rib, 25 mm cover to the link.
     */
    private fun detail(ribs: Int?) = JoistDetailCase(
        ribs, 5000.0, 500.0, support, support,
        JoistDetailCase.LoadBasis(4.0, 3.0, 20.0, 5.0, 12.0, true),
        JoistDetailCase.Serviceability(JoistDetailCase.Exposure.PROTECTED_INTERIOR, 0.5, 60.0, null, false),
        JoistDetailCase.Detailing(25.0, 0.0, 20.0, 16, 2, 12000.0, false, 1000.0, 1000.0)
    )

    private fun HordiSlabViewModel.design(ribs: Int?) = calculateHordiSlab(
        fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribSpacing = 500.0,
        totalThickness = 250.0, toppingThickness = 50.0, span = 5000.0,
        designMoment = 20.0, designShear = 5.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        designCode = "ECP", coverMm = 25.0,
        detailCase = detail(ribs)
    )

    private fun viewModel() = HordiSlabViewModel(
        repository = mockk<DesignRepository>(relaxed = true),
        planRepository = mockk(relaxed = true),
        designDispatcher = dispatcher
    )

    /** The DXF text the page's own sheet builder emits for a case stating [ribs]. */
    private fun sheetFor(ribs: Int?): String {
        var dxf = ""
        runTest(dispatcher) {
            val vm = viewModel()
            vm.design(ribs)
            advanceUntilIdle()
            assertNull(
                "the case must design before its sheet can be read; the page reported: " + vm.error.value,
                vm.error.value
            )
            assertNotNull("the case must design, or this test measures nothing", vm.result.value)
            val drawing = vm.buildDxfDrawing()
            assertNotNull("a stated panel must have a sheet; the page reported: " + vm.dxfUnavailableReason(), drawing)
            dxf = DxfExporter().renderToString(drawing!!)
        }
        return dxf
    }

    /** The plan's own title line, so a failure prints what the sheet actually said. */
    private fun planTitle(dxf: String): String =
        dxf.lines().firstOrNull { it.contains("RIBS ALONG THE SPAN") }?.trim() ?: "<no plan title on the sheet>"

    @Test
    fun `a fourteen-rib panel is drawn and titled as fourteen ribs`() {
        val dxf = sheetFor(14)
        assertTrue(
            "the plan must be titled with the case's own rib count; the sheet says: " + planTitle(dxf),
            dxf.contains("PLAN (14 RIBS ALONG THE SPAN)")
        )
        assertFalse(
            "the 12-rib cap is back on the sheet; the plan title reads: " + planTitle(dxf),
            dxf.contains("PLAN (12 RIBS")
        )
        assertTrue(
            "the sheet must state the panel it drew, in the panel's own numbers",
            dxf.contains("14 ribs at 500 mm centres, 7000 mm wide")
        )
    }

    @Test
    fun `a twenty-rib panel draws its own width and says so`() {
        val dxf = sheetFor(20)
        assertTrue(
            "the plan must be titled with the case's own rib count; the sheet says: " + planTitle(dxf),
            dxf.contains("PLAN (20 RIBS ALONG THE SPAN)")
        )
        assertTrue(
            "the panel sentence must carry the width the count makes, not a fitted one",
            dxf.contains("20 ribs at 500 mm centres, 10000 mm wide")
        )
    }

    @Test
    fun `a case that states no rib count has no sheet and the page says why`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.design(null)
        advanceUntilIdle()
        assertNull(
            "a panel whose rib count is not stated must not be drawn as one rib",
            vm.buildDxfDrawing()
        )
        val reason = vm.dxfUnavailableReason()
        assertNotNull("the refusal must be a sentence, not a silent null", reason)
        assertTrue(
            "the refusal must name the rib count as the missing input; it says: " + reason,
            reason!!.contains("rib count is not stated")
        )
    }
}
