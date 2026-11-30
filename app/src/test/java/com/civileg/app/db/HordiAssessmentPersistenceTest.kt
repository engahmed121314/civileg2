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
import org.junit.Test

/** Producer side of Design.inputData.assessment (COMPLETE / INCOMPLETE / FAIL) for hollow-block results. */
class HordiAssessmentPersistenceTest {
    private fun slab(isSafe: Boolean, warnings: List<String>, bond: Boolean = false, serv: Boolean = false) =
        CalculatorEngine.SlabResult(
            type = CalculatorEngine.SlabType.HOLLOW_BLOCK, isSafe = isSafe, warnings = warnings,
            bondClassAssessed = bond, serviceabilityAssessed = serv,
            barBondClass = if (bond) BarBondClass.DEFORMED else BarBondClass.UNKNOWN
        )

    @Test fun `missing bond or assumed topping is INCOMPLETE not FAIL`() {
        val r = slab(false, listOf("Bar surface/bond class UNKNOWN - x", "Deflection not assessed: y", "ASSUMED INPUT: topping"))
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classifySlab(r))
    }

    @Test fun `known failed check wins over missing inputs`() {
        val r = slab(false, listOf("Bar surface/bond class UNKNOWN - x", "Shear demand 50.0 kN exceeds the concrete-only capacity"))
        assertEquals(HordiVerdict.Kind.FAIL, HordiVerdict.classifySlab(r))
    }

    @Test fun `safe but unqualified result is INCOMPLETE and never COMPLETE here`() {
        assertEquals(HordiVerdict.Kind.INCOMPLETE, HordiVerdict.classifySlab(slab(true, listOf("ASSUMED INPUT: topping"), bond = true, serv = false)))
    }

    @Test fun `qualified safe result with no warnings is COMPLETE`() {
        assertEquals(HordiVerdict.Kind.COMPLETE, HordiVerdict.classifySlab(slab(true, emptyList(), bond = true, serv = true)))
    }

    private fun repo(captured: io.mockk.CapturingSlot<Design>): DesignRepository {
        val designDao = mockk<DesignDao>(relaxed = true)
        coEvery { designDao.insertDesign(capture(captured)) } returns 1L
        return DesignRepository(designDao, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true))
    }

    @Test fun `saveSlabDesign writes assessment for hollow block and saved isSafe stays false when incomplete`() = runBlocking {
        val cap = slot<Design>()
        repo(cap).saveSlabDesign(1L, "h", slab(true, listOf("ASSUMED INPUT: topping")))
        assertEquals("INCOMPLETE", JSONObject(cap.captured.inputData).getString("assessment"))
        assertFalse(cap.captured.isSafe)
    }

    @Test fun `saveSlabDesign does not add assessment for other slab types`() = runBlocking {
        val cap = slot<Design>()
        repo(cap).saveSlabDesign(1L, "s", CalculatorEngine.SlabResult(type = CalculatorEngine.SlabType.SOLID, isSafe = true))
        assertFalse(JSONObject(cap.captured.inputData).has("assessment"))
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
}
