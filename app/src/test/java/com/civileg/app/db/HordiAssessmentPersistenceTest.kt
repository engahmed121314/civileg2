package com.civileg.app.db

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.ecp.ECPHordiSlabDesign
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.HordiVerdict
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Producer side of Design.inputData.assessment (COMPLETE / INCOMPLETE / FAIL) for hollow-block results. */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34]) // Robolectric here supports up to SDK 35; the app targets 36
class HordiAssessmentPersistenceTest {
    private fun slab(isSafe: Boolean, warnings: List<String>, bond: Boolean = false, serv: Boolean = false, failed: Boolean? = null) =
        CalculatorEngine.SlabResult(
            type = CalculatorEngine.SlabType.HOLLOW_BLOCK, isSafe = isSafe, warnings = warnings,
            bondClassAssessed = bond, serviceabilityAssessed = serv,
            barBondClass = if (bond) BarBondClass.DEFORMED else BarBondClass.UNKNOWN,
            assessedFailure = failed
        )

    @Test fun `missing inputs with no assessed failure is INCOMPLETE whatever the warning wording`() {
        val r = slab(false, listOf("some new wording", "ASSUMED INPUT: topping"), failed = false)
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classifySlab(r))
    }

    @Test fun `assessed failure wins over missing inputs whatever the warning wording`() {
        val r = slab(false, listOf("Bar surface/bond class UNKNOWN - x"), failed = true)
        assertEquals(HordiVerdict.Kind.FAIL, HordiVerdict.classifySlab(r))
        assertEquals(HordiVerdict.Kind.FAIL, HordiVerdict.classifySlab(slab(false, emptyList(), failed = true)))
    }

    @Test fun `legacy result without the flag is FAIL only when every qualification was assessed`() {
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classifySlab(slab(false, listOf("x"), bond = false)))
        assertEquals(HordiVerdict.Kind.FAIL, HordiVerdict.classifySlab(slab(false, listOf("x"), bond = true, serv = true)))
    }

    @Test fun `safe but unqualified result is INCOMPLETE`() {
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classifySlab(slab(true, listOf("ASSUMED INPUT: topping"), bond = true, serv = false, failed = false)))
    }

    @Test fun `qualified safe result is COMPLETE`() {
        assertEquals(HordiVerdict.Kind.COMPLETE, HordiVerdict.classifySlab(slab(true, emptyList(), bond = true, serv = true, failed = false)))
    }

    private fun repo(captured: io.mockk.CapturingSlot<Design>): DesignRepository {
        val designDao = mockk<DesignDao>(relaxed = true)
        coEvery { designDao.insertDesign(capture(captured)) } returns 1L
        return DesignRepository(designDao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true))
    }

    @Test fun `saveSlabDesign writes assessment for hollow block and saved isSafe stays false when incomplete`() = runBlocking {
        val cap = slot<Design>()
        // The span and grade are supplied rather than left to the store's defaults: this test is about the assessment
        // column, and a call that supplies nothing cannot tell a correct default from a fabricated one.
        repo(cap).saveSlabDesign(1L, "h", slab(true, listOf("ASSUMED INPUT: topping"), failed = false), 4.0, 5.0, 25.0, 360.0)
        assertEquals("INCOMPLETE", JSONObject(cap.captured.inputData).getString("assessment"))
        assertFalse(cap.captured.isSafe)
    }

    @Test fun `SOLID slab saves its own slab assessment, not the hordi verdict`() = runBlocking {
        val cap = slot<Design>()
        val solid = CalculatorEngine.SlabResult(type = CalculatorEngine.SlabType.SOLID, isSafe = true)
        repo(cap).saveSlabDesign(1L, "s", solid, 4.0, 5.0, 25.0, 360.0)
        // the hordi classifier is only applied to HOLLOW_BLOCK; SOLID keeps the slab contract value
        assertEquals(solid.assessment.name, JSONObject(cap.captured.inputData).getString("assessment"))
    }

    private fun ecp(moment: Double, bond: BarBondClass, support: SlabSupportCondition, loading: DeflectionLoadingApplicability) =
        ECPHordiSlabDesign().designHordiSlab(
            fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribSpacing = 600.0, totalThickness = 250.0,
            toppingThickness = 60.0, span = 3000.0, designMoment = moment, designShear = 5.0,
            loadCombination = LoadCombination.DEAD_LIVE, barBondClass = bond,
            supportCondition = support, loadingApplicability = loading)

    @Test fun `saveHordiSlabDesign writes FAIL when a check failed even with unknown bond`() = runBlocking {
        val failed = ecp(500.0, BarBondClass.UNKNOWN, SlabSupportCondition.UNSPECIFIED, DeflectionLoadingApplicability.UNDECLARED)
        val cap = slot<Design>()
        repo(cap).saveHordiSlabDesign(1L, "f", failed)
        assertEquals("FAIL", JSONObject(cap.captured.inputData).getString("assessment"))
    }

    @Test fun `saveHordiSlabDesign writes INCOMPLETE when only inputs are missing`() = runBlocking {
        val inc = ecp(5.0, BarBondClass.UNKNOWN, SlabSupportCondition.UNSPECIFIED, DeflectionLoadingApplicability.UNDECLARED)
        val cap = slot<Design>()
        repo(cap).saveHordiSlabDesign(1L, "i", inc)
        assertEquals("INCOMPLETE", JSONObject(cap.captured.inputData).getString("assessment"))
    }

    @Test fun `ECP geometry rules 1 and 2 do not depend on topping`() {
        val a = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.geometry(80.0, 900.0, 300.0, 50.0).take(2).map { it.passed }
        val b = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.geometry(80.0, 900.0, 300.0, 250.0).take(2).map { it.passed }
        assertEquals(a, b)
        assertEquals(listOf(false, false), a) // clear 820 > 700 ; web 80 < max(100, 100)
    }

    @Test fun `review failures list is the single source and saved assessment is FAIL`() = runBlocking {
        // engine result with every input declared and nothing failed -> would be COMPLETE without the review failure
        val ok = ecp(10.0, BarBondClass.DEFORMED, SlabSupportCondition.SIMPLY_SUPPORTED,
            DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS)
        val cap0 = slot<Design>()
        repo(cap0).saveHordiSlabDesign(1L, "ok", ok)
        assertEquals("COMPLETE", JSONObject(cap0.captured.inputData).getString("assessment"))
        // verdict with a screen-known review failure
        assertEquals(HordiVerdict.Kind.FAIL, HordiVerdict.classify(ok, listOf("Section check failed (ECP rib section)")).kind)
        assertEquals(emptyList<String>(), HordiVerdict.reviewFailures(null))
    }

    @Test fun `non-finite engine values are stored as null in inputData and the save does not throw`() = runBlocking {
        // moment 500 kN.m: Eq 4-1/4-2 has no real root, so the engine reports requiredReinforcement = +Infinity
        // (and utilization = +Infinity because nothing is provided). JSON cannot hold Infinity.
        val failed = ecp(500.0, BarBondClass.DEFORMED, SlabSupportCondition.SIMPLY_SUPPORTED,
            DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS)
        assertFalse(failed.requiredReinforcement.isFinite())
        val cap = slot<Design>()
        repo(cap).saveHordiSlabDesign(1L, "inf", failed)
        val json = JSONObject(cap.captured.inputData)
        assertTrue(json.isNull("requiredReinforcement"))
        assertEquals("FAIL", json.getString("assessment"))
        // results column (gson) must also be written, not throw
        assertTrue(cap.captured.results.isNotEmpty())
    }
}
