package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A slab's two flexure rows are found by identity, not by the name the sheet prints.
 *
 * The solid-slab page reads the code-required steel off these rows, and it used to find them by matching the English
 * display name - so a rename or a translation of the label would have emptied the number the drawing carries, with
 * nothing thrown and nothing on the sheet saying a number was missing. The rows now carry a key the engine owns, and
 * the page selects on that. These tests pin the key's presence and that it selects a real flexure row, and they fail
 * on the commit before this one, where every row's key is null.
 */
class SlabCheckKeyTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun solidSlab(code: DesignCode) = engine.designSlab(
        lxM = 4.0, lyM = 5.0, deadLoad = 6.0, liveLoad = 3.0,
        fcu = 30.0, fy = 420.0, ts = 150.0, preferredDiameter = 12,
        code = code, type = CalculatorEngine.SlabType.SOLID
    )

    @Test
    fun eachFlexureKeySelectsExactlyOneRowOnEveryCode() {
        for (code in listOf(DesignCode.ECP, DesignCode.SBC, DesignCode.ACI)) {
            val rows = solidSlab(code).safetyChecks
            assertEquals(
                "exactly one row carries the main flexure key on $code",
                1, rows.count { it.key == CalculatorEngine.KEY_SLAB_FLEX_MAIN }
            )
            assertEquals(
                "exactly one row carries the secondary flexure key on $code",
                1, rows.count { it.key == CalculatorEngine.KEY_SLAB_FLEX_SECONDARY }
            )
        }
    }

    @Test
    fun theMainFlexureKeySelectsTheRowThatCarriesTheRequiredSteel() {
        val rows = solidSlab(DesignCode.ECP).safetyChecks
        val main = rows.first { it.key == CalculatorEngine.KEY_SLAB_FLEX_MAIN }
        val secondary = rows.first { it.key == CalculatorEngine.KEY_SLAB_FLEX_SECONDARY }
        assertTrue("the main row states a steel area", main.limit > 0.0)
        assertEquals("the main row is an area per metre", "mm²/m", main.unit)
        assertEquals("the secondary row is an area per metre", "mm²/m", secondary.unit)
        assertNotEquals(
            "the two keys do not select the same row",
            main.limit, secondary.limit
        )
    }
}
