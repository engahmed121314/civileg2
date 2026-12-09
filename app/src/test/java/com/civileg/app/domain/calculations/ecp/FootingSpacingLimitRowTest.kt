package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.CheckDirection
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing's maximum bar spacing is an app ceiling: ECP 203 chapter 6-7 sets none for footings (read in full). The
 * row has to print all three terms, name the one that governed, and must not name a clause it does not have.
 */
class FootingSpacingLimitRowTest {

    private fun row(p: Double = 1200.0, colT: Double = 500.0) =
        CalculatorEngine(io.mockk.mockk(relaxed = true)).calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = p, ps = p / 1.5, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = colT, code = DesignCode.ECP
        ).safetyChecks.first { it.name == "Maximum Bar Spacing" }

    @Test fun theRowStatesAllThreeTermsAndNamesTheOneThatGoverned() {
        val r = row()
        assertEquals(CheckDirection.MAXIMUM, r.direction)
        val basis = r.basis.orEmpty()
        assertTrue(basis, basis.contains("250 mm"))
        assertTrue(basis, basis.contains("3d ="))
        assertTrue(basis, basis.contains("750 mm"))
        // The 250 mm term governs every footing this app can size: 6-7-1 item 5 floors the thickness at 300 mm, so the
        // effective depth is at least about 242 mm and 3d is over 700 mm. The row says which one, so this stays true
        // only as long as the thickness floor does, and a change there shows up here.
        assertTrue(basis, basis.contains("250 mm app limit governs"))
        assertEquals(250.0, r.limit, 1e-9)
        assertTrue(r.value <= r.limit + 1e-9)
    }

    @Test fun theRowNamesNoClauseBecauseThereIsNone() {
        val basis = row().basis.orEmpty()
        assertTrue(basis, basis.startsWith("App value, no clause"))
        assertFalse(basis, basis.contains("Eq"))
        assertFalse(basis, basis.contains("§"))
        assertFalse(basis, basis.contains("printed"))
    }
}
