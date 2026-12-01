package com.civileg.shared.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectViewModelTest {
    private val rec = object : ProjectReportExporter {
        var calls = 0; var last: ProjectSummaries.ReportRows? = null; var fail: Exception? = null
        override suspend fun exportProjectSummary(projectName: String, rows: ProjectSummaries.ReportRows, designCount: Int) {
            fail?.let { throw it }; calls++; last = rows
        }
    }
    @BeforeTest fun up() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @AfterTest fun down() = Dispatchers.resetMain()

    private fun design(p: Long, t: DesignType, c: Double, steel: Double, cost: Double, safe: Boolean = true, at: Long = 0, name: String = "d") =
        Design(projectId = p, type = t, name = name, inputData = "{}", results = "{}", isSafe = safe, codeUsed = "ECP",
            concreteVolume = c, steelWeight = steel, totalCost = cost, createdAt = at)

    @Test fun projectsNewestFirstAndActiveCount() = runTest {
        val store = InMemoryProjectStore()
        store.insertProject(Project(name = "old", createdAt = 1)); store.insertProject(Project(name = "new", createdAt = 2, status = ProjectStatus.COMPLETED))
        assertEquals(listOf("new", "old"), store.projects().first().map { it.name })
        assertEquals(1, store.activeProjectCount().first())
    }

    @Test fun deleteCascadesLikeForeignKey() = runTest {
        val store = InMemoryProjectStore()
        val id = store.insertProject(Project(name = "p"))
        store.insertDesign(design(id, DesignType.BEAM, 1.0, 1.0, 1.0))
        store.insertMaterial(MaterialItem(projectId = id, name = "m", unit = "kg", quantity = 1.0, unitPrice = 1.0, totalPrice = 1.0, category = MaterialCategory.STEEL))
        store.deleteProject(Project(id = id, name = "p"))
        assertTrue(store.allDesigns().first().isEmpty()); assertTrue(store.materialsForProject(id).first().isEmpty())
    }

    @Test fun designInsertRequiresProjectAndReplacesById() = runTest {
        val store = InMemoryProjectStore()
        assertFailsWith<IllegalArgumentException> { store.insertDesign(design(99, DesignType.BEAM, 0.0, 0.0, 0.0)) }
        val p = store.insertProject(Project(name = "p"))
        val id = store.insertDesign(design(p, DesignType.BEAM, 1.0, 1.0, 1.0, name = "a"))
        store.insertDesign(design(p, DesignType.BEAM, 2.0, 1.0, 1.0, name = "b").copy(id = id))
        assertEquals(listOf("b"), store.designsForProject(p).first().map { it.name })
    }

    @Test fun summaryMatchesAndroidFormulas() {
        val ds = listOf(design(1, DesignType.BEAM, 2.5, 100.0, 1000.0), design(1, DesignType.BEAM, 1.5, 50.0, 0.0), design(1, DesignType.COLUMN, 1.0, 20.0, 500.0))
        val s = ProjectSummaries.summarize(ds)
        assertEquals(5.0, s.totalConcrete); assertEquals(170.0, s.totalSteel); assertEquals(1500.0, s.totalCost)
        assertEquals(3, s.designCount); assertEquals(2, s.pricedDesignCount)
        assertEquals(mapOf("BEAM" to 1000.0, "COLUMN" to 500.0), s.costBreakdown)
    }

    @Test fun reportRowsMatchOriginalStrings() {
        val ds = listOf(design(1, DesignType.BEAM, 2.456, 100.04, 1000.005, safe = true, name = "B1"),
            design(1, DesignType.WIND_LOAD, 0.0, 0.0, 0.0, safe = true, name = "W"), design(1, DesignType.COLUMN, 1.0, 1.0, 1.0, safe = false, name = "C1"))
        val r = ProjectSummaries.reportRows(ds)
        assertEquals("BEAM: B1", r.inputs["Design 1"])
        assertEquals("3.46 m³", r.results["Total Concrete"]); assertEquals("101.0 kg", r.results["Total Steel"])
        assertEquals("1001.01", r.results["Total Cost (priced designs only)"])
        assertEquals("1 of 2 with a pass/fail verdict", r.results["Safe Designs"]); assertEquals("1", r.results["Calculators Without Verdict (not counted)"])
        assertFalse(r.isSafe)
    }

    @Test fun viewModelExportsAndReportsErrors() = runTest {
        val store = InMemoryProjectStore(); val vm = ProjectViewModel(store, rec)
        val p = store.insertProject(Project(name = "p"))
        vm.exportProjectSummaryToPdf(p, "p"); assertEquals(0, rec.calls)      // no designs: silent, like Android
        vm.saveDesign(design(p, DesignType.BEAM, 1.0, 1.0, 1.0))
        vm.exportProjectSummaryToPdf(p, "p"); assertEquals(1, rec.calls)
        rec.fail = IllegalStateException("disk full")
        vm.exportProjectSummaryToPdf(p, "p")
        assertEquals("PDF export failed: disk full / فشل تصدير PDF", vm.errorMessage.value)
    }

    @Test fun viewModelExposesFlows() = runTest {
        val store = InMemoryProjectStore(); val vm = ProjectViewModel(store, rec)
        vm.allProjects.launchIn(backgroundScope); vm.activeProjectCount.launchIn(backgroundScope)
        runCurrent() // let WhileSubscribed sharing coroutines subscribe before mutating
        vm.insert(Project(name = "a")); vm.insert(Project(name = "b", status = ProjectStatus.ON_HOLD))
        runCurrent() // propagate store emissions into the StateFlows
        assertEquals(2, vm.allProjects.value.size); assertEquals(1, vm.activeProjectCount.value)
    }
}
