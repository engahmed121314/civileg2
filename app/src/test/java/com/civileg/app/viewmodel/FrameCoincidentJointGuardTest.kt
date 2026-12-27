// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.modeler.FrameModelValidator
import com.civileg.app.ui.compose.screens.fitFrameViewport
import com.civileg.app.ui.compose.screens.fitFrameViewportToWidth
import com.civileg.app.ui.compose.screens.frameGeometryOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A frame cannot hold two joints at one point, and a model that is one point is never fitted as if it had an extent.
 *
 * This is the sequence that produced twelve joints at (15.0, -15.25) and ten members of no length: the first tap on an
 * empty page lands at the default 60 px per metre, the model then has zero width, the fit divided by it and clamped to
 * 30000 px/m, and at that scale every later tap snapped into the same quarter metre. Nothing refused it, so the count
 * in the header climbed while the drawing showed one dot.
 *
 * The assertions are on the model and on the fit, not on a message: the refusal is a state the page renders, and what
 * has to stay true is that the state cannot be built.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FrameCoincidentJointGuardTest {

    private lateinit var application: Application
    private lateinit var db: AppDatabase
    private lateinit var repository: DesignRepository

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        // The view model restores an autosaved draft on construction; a draft left by another test would be a second,
        // unstated input into every assertion here.
        application.getSharedPreferences("frame_modeler_draft", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(application, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = DesignRepository(
            db.designDao(), db.footingDao(), db.columnDao(), db.slabDao(), db.beamDao(),
            db.stairDao(), db.retainingWallDao(), db.tankDao(), db.inventoryDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun viewModel() = FrameAnalysisViewModel(application, repository)

    /**
     * The canvas path, twice at one point: the first joint is added, the second is refused, and the fit stays at the
     * default scale instead of being clamped to the ceiling on a model of zero width.
     */
    @Test
    fun `a second joint at an occupied coordinate is refused and the fit keeps the default scale`() {
        val vm = viewModel()

        val first = vm.addNode(15.0, -15.25)
        assertNotNull("the first joint at a free coordinate is added", first)

        val second = vm.addNode(15.0, -15.25)
        assertNull("a joint on top of another is refused", second)
        assertEquals("the model still holds one joint", 1, vm.nodes.value.orEmpty().size)
        assertEquals(
            "the page is told which joint already holds the point",
            FrameAnalysisViewModel.ModelNotice.DuplicateJoint(first!!),
            vm.modelNotice.value
        )

        val nodes = vm.nodes.value.orEmpty()
        assertEquals("one distinct x line", 1, frameGeometryOf(nodes).axes.size)
        assertEquals("one distinct y line", 1, frameGeometryOf(nodes).levels.size)
        assertEquals(
            "a model with no extent is not fitted to the ceiling",
            60f,
            fitFrameViewportToWidth(nodes, 1080f, 1900f).scale,
            0f
        )
        assertEquals(60f, fitFrameViewport(nodes, 1080f, 1900f).scale, 0f)
    }

    /** The tolerance is the validator's, so a joint a hair inside it is refused as well and the two agree. */
    @Test
    fun `a joint within the validator's tolerance is the same point`() {
        val vm = viewModel()
        assertNotNull(vm.addNode(4.0, 2.0))
        val inside = FrameModelValidator.DUPLICATE_TOLERANCE_M / 2.0
        assertNull(vm.addNode(4.0 + inside, 2.0))
        assertEquals(1, vm.nodes.value.orEmpty().size)
    }

    /** A member needs two distinct joints; the same joint twice is refused rather than written as a member of no length. */
    @Test
    fun `a member between one joint and itself is refused`() {
        val vm = viewModel()
        val a = vm.addNode(0.0, 0.0)!!
        val member = vm.addMember(a, a, FrameMaterialType.Concrete, FrameMemberType.Column)
        assertNull(member)
        assertTrue("no member is written", vm.members.value.orEmpty().isEmpty())
        assertEquals(FrameAnalysisViewModel.ModelNotice.ZeroLengthMember, vm.modelNotice.value)
    }

    /** A frame that does have an extent is still fitted to it, so the guard above is not a blanket refusal to fit. */
    @Test
    fun `a frame with an extent is fitted to the model and its members are accepted`() {
        val vm = viewModel()
        val a = vm.addNode(0.0, 0.0)!!
        val b = vm.addNode(6.0, 0.0)!!
        val c = vm.addNode(6.0, 4.0)!!
        assertEquals(3, vm.nodes.value.orEmpty().size)
        val fit = fitFrameViewportToWidth(vm.nodes.value.orEmpty(), 1080f, 1900f)
        assertTrue("a 6 m model is fitted above the default scale, not held at it", fit.scale > 60f)
        assertNotNull(vm.addMember(a, b, FrameMaterialType.Concrete, FrameMemberType.Beam))
        assertNotNull(vm.addMember(b, c, FrameMaterialType.Concrete, FrameMemberType.Column))
        assertEquals(2, vm.members.value.orEmpty().size)
    }
}
