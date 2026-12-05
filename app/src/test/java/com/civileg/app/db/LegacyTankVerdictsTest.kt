package com.civileg.app.db

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank page decides SAFE or UNSAFE only. A record saved while it also had a third verdict ("NOT ASSESSED") must
 * reopen on the current rows, not as incomplete.
 */
class LegacyTankVerdictsTest {

    /** A record saved while the page had a third verdict: the old string in the verdict, the old rows with the flag. */
    private fun legacyTank(verdict: String = "NOT ASSESSED") = Design(
        id = 7, projectId = 1, type = DesignType.WATER_TANK, name = "Tank 100 m3",
        inputData = "{\"fcu\":30.0,\"fy\":420.0,\"length\":5.8,\"width\":5.8,\"height\":3.0,\"verdict\":\"$verdict\"}",
        results = "{\"type\":\"RECTANGULAR_GROUND\",\"capacity\":100.0,\"height\":3.0,\"length\":5.8,\"width\":5.8," +
            "\"fcu\":30.0,\"fy\":420.0,\"code\":\"SBC\",\"floorSupportConfirmed\":false,\"isSafe\":true," +
            "\"safetyChecks\":[{\"name\":\"Code Scope\",\"value\":0.0,\"limit\":0.0,\"unit\":\"-\"," +
            "\"isSafe\":false,\"notAssessed\":true}]}",
        isSafe = true, codeUsed = "SBC"
    )

    private fun engine() = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun `a legacy NOT ASSESSED tank reopens as SAFE or UNSAFE, never incomplete`() = runTest {
        val dao = mockk<DesignDao>(relaxed = true)
        coEvery { dao.getTankDesigns() } returns listOf(legacyTank())
        val written = slot<String>()
        coEvery { dao.updateInputData(any(), capture(written)) } returns Unit

        val rewritten = dao.migrateLegacyTankVerdicts(engine())

        assertEquals(1, rewritten)
        val verdict = written.captured
        assertTrue("verdict must be two-state: $verdict",
            verdict.contains("\"verdict\":\"SAFE\"") || verdict.contains("\"verdict\":\"UNSAFE\""))
        assertFalse("the old string must be gone: $verdict", verdict.contains("NOT ASSESSED"))
        assertNotEquals(DesignAssessment.INCOMPLETE, legacyTank().copy(inputData = verdict).assessment())
    }

    @Test
    fun `a record that already carries a two-state verdict is left alone`() = runTest {
        val dao = mockk<DesignDao>(relaxed = true)
        coEvery { dao.getTankDesigns() } returns listOf(legacyTank("UNSAFE"))

        val rewritten = dao.migrateLegacyTankVerdicts(engine())

        assertEquals(0, rewritten)
        coVerify(exactly = 0) { dao.updateInputData(any(), any()) }
    }

    @Test
    fun `a record whose stored inputs cannot be read keeps its record`() = runTest {
        val dao = mockk<DesignDao>(relaxed = true)
        coEvery { dao.getTankDesigns() } returns listOf(legacyTank().copy(results = "{}"))

        val rewritten = dao.migrateLegacyTankVerdicts(engine())

        assertEquals(0, rewritten)
        coVerify(exactly = 0) { dao.updateInputData(any(), any()) }
    }
}
