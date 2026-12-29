package com.civileg.app.viewmodel

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.DesignRepository
import com.civileg.app.db.Plan2DRepository
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.plan2d.GridSpec
import com.civileg.app.domain.plan2d.PlanElementKind
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.domain.plan2d.RaftTypeDef
import com.civileg.app.domain.plan2d.Storey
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
 * The seam between the raft page and the plan: a design saved from a block is recorded against that block.
 *
 * The plan states "not linked yet" for an element with no remembered design, and it remembers one only when a page calls
 * `linkDesign`. The raft page had no save path and now has one; this pins that the design it saves reaches the block it
 * was designed for, so a designed raft stops reading "not linked yet" - and so the flag that says the raft page can save
 * is true of the page and of the plan at the same time.
 *
 * A wiring test, and it says so: it proves the call and its ids, not the design.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RaftPlanLinkTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** One raft type on a one-bay grid, with one placed raft: the placed element is block 1. */
    private fun plan() = PlanState(
        grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
        storeys = listOf(Storey(1, 3000.0, 600.0)),
        raftTypes = listOf(RaftTypeDef("RT1", "RT1", 6000.0, 6000.0, 600.0, 150.0, 25.0, 360.0, DesignCode.ECP))
    ).place(PlanElementKind.RAFT, "RT1", 0, 0)

    private fun viewModel(planRepository: Plan2DRepository) = RaftFoundationViewModel(
        planRepository = planRepository,
        designRepository = mockk<DesignRepository>(relaxed = true)
    )

    @Test
    fun `a save from a block records the design against that block`() {
        val planRepository = mockk<Plan2DRepository>(relaxed = true)
        coEvery { planRepository.load(1L) } returns Plan2DRepository.Load.Loaded(plan())
        val vm = viewModel(planRepository)

        runBlocking { vm.planTypeFields(1L, "", 1) }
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
