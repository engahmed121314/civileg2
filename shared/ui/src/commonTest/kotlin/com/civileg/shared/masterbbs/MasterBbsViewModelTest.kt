package com.civileg.shared.masterbbs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class MasterBbsViewModelTest {
    private val row = BbsRow(16, "00", 5200.0, 12, 98.46)

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test fun loadsRows() {
        val vm = MasterBbsViewModel(object : MasterBbsSource {
            override suspend fun load(projectId: Long) = MasterBbsLoad(listOf(row), "opt")
        })
        vm.loadProjectBbs(1)
        assertEquals(listOf(row), vm.state.value.rows)
        assertFalse(vm.state.value.isLoading)
        assertNull(vm.state.value.errorMessage)
    }

    @Test fun reportsError() {
        val vm = MasterBbsViewModel(object : MasterBbsSource {
            override suspend fun load(projectId: Long): MasterBbsLoad = error("boom")
        })
        vm.loadProjectBbs(1)
        assertTrue(vm.state.value.errorMessage!!.contains("boom"))
        assertFalse(vm.state.value.isLoading)
    }

    @Test fun rejectsBadProjectId() {
        val vm = MasterBbsViewModel(object : MasterBbsSource {
            override suspend fun load(projectId: Long) = MasterBbsLoad(emptyList(), "")
        })
        assertFailsWith<IllegalArgumentException> { vm.loadProjectBbs(0) }
    }

    @Test fun formatsKg() {
        assertEquals("98.5", formatKg(98.46))
        assertEquals("0.0", formatKg(0.0))
    }
}
