package com.civileg.app.viewmodel

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.DesignRepository
import com.civileg.app.db.Plan2DRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.plan2d.ColumnTypeDef
import com.civileg.app.domain.plan2d.GridSpec
import com.civileg.app.domain.plan2d.PlanElementKind
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.domain.plan2d.Storey
import com.civileg.app.utils.SettingsManager
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The seam between the column page and the plan: a design saved from a block is recorded against that block.
 *
 * The plan states "not linked yet" for an element with no remembered design, and it remembers one only when a page
 * calls `linkDesign`. That call had exactly one caller in the app - the beam page - so a column designed from the plan
 * went back reading "not linked yet", which blames the engineer for a step the app never took.
 *
 * This is a wiring test and says so: it proves the call and its ids, not the design. The design is the engine's tests
 * and the plan's reader is PlanResultsTest; the hole was the seam between them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ColumnPlanLinkTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** One column type on a one-bay grid, with one placed column: the placed element is block 1. */
    private fun plan() = PlanState(
        grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
        storeys = listOf(Storey(1, 3000.0, 600.0)),
        columnTypes = listOf(ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP))
    ).place(PlanElementKind.COLUMN, "CT1", 0, 0)

    private fun viewModel(planRepository: Plan2DRepository) = ColumnViewModel(
        repository = mockk<DesignRepository>(relaxed = true),
        calculatorEngine = mockk<CalculatorEngine>(relaxed = true),
        settingsManager = SettingsManager(context),
        planRepository = planRepository
    )

    @Test
    fun `a save from a block records the design against that block`() {
        val planRepository = mockk<Plan2DRepository>(relaxed = true)
        coEvery { planRepository.load(1L) } returns Plan2DRepository.Load.Loaded(plan())
        val vm = viewModel(planRepository)

        vm.prefillFromPlan(1L, 1)
        shadowOf(Looper.getMainLooper()).idle()
        runBlocking { vm.linkToPlan(1L, 42L) }

        verify { planRepository.linkDesign(1L, 1, 42L) }
    }

    @Test
    fun `a page opened on its own records nothing`() {
        val planRepository = mockk<Plan2DRepository>(relaxed = true)
        val vm = viewModel(planRepository)

        runBlocking { vm.linkToPlan(1L, 42L) }

        verify(exactly = 0) { planRepository.linkDesign(any(), any(), any()) }
    }
}
