package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SlendernessClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The column's SECOND direction, out of plane.
 *
 * The rule itself, fed each code once, so the numbers are pinned to the clause's own definition rather than to a page.
 * The page's own behaviour through designColumn is pinned in ColumnOutOfPlaneDesignTest, which needs the engine and so
 * runs where the app's Android classpath exists.
 */
class OutOfPlaneSlendernessTest {

    // ── the rule: one call per code ────────────────────────────────────────────────────────────────────────────────

    /** ECP 6-4-4: lambda_b = He_b/b, and the Table 6-7 / 6-8 pair follows the minor-axis bracing condition. */
    @Test
    fun ecpTakesTheTablePairOfTheMinorAxis() {
        val braced = OutOfPlaneSlenderness.evaluate(DesignCode.ECP, 4400.0, 400.0, braced = true)
        assertEquals(11.0, braced.lambda, 1e-9)
        assertEquals(15.0, braced.shortLimit, 0.0)
        assertEquals(30.0, braced.maxLimit, 0.0)
        assertEquals(SlendernessClass.Short, braced.band)

        // Same length, same side, other bracing condition: 11 is above the unbraced 10 and below the unbraced 23.
        val unbraced = OutOfPlaneSlenderness.evaluate(DesignCode.ECP, 4400.0, 400.0, braced = false)
        assertEquals(10.0, unbraced.shortLimit, 0.0)
        assertEquals(23.0, unbraced.maxLimit, 0.0)
        assertEquals(SlendernessClass.Slender, unbraced.band)

        // Above the Table 6-8 ceiling the code has no method for the member.
        val overCeiling = OutOfPlaneSlenderness.evaluate(DesignCode.ECP, 12400.0, 400.0, braced = true)
        assertEquals(31.0, overCeiling.lambda, 1e-9)
        assertTrue(overCeiling.notPermitted)
        assertEquals(SlendernessClass.NotPermitted, overCeiling.band)
    }

    /** A circular section takes the lambda_D pair (12 / 25 braced), and its side is the diameter. */
    @Test
    fun circularTakesTheDiameterPair() {
        val r = OutOfPlaneSlenderness.evaluate(DesignCode.ECP, 5000.0, 400.0, braced = true, circular = true)
        assertEquals(12.5, r.lambda, 1e-9)
        assertEquals(12.0, r.shortLimit, 0.0)
        assertEquals(25.0, r.maxLimit, 0.0)
        assertEquals(SlendernessClass.Slender, r.band)
    }

    /** ACI 318-14 6.2.5 / SBC 304-CR-18 6.2.5: lambda = He_b/(b/root12) against 22, whatever the bracing. */
    @Test
    fun aciAndSbcCompareWithTwentyTwo() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val r = OutOfPlaneSlenderness.evaluate(code, 3000.0, 400.0, braced = true)
            assertEquals(3000.0 / (400.0 / kotlin.math.sqrt(12.0)), r.lambda, 1e-9)
            assertEquals(22.0, r.shortLimit, 0.0)
            assertEquals(22.0, r.maxLimit, 0.0)
            assertEquals(SlendernessClass.Slender, r.band)
            // The bracing condition does not move an ACI/SBC limit: the braced branch of 6.2.5 needs M1/M2, which no
            // page has as an input, so 22 is applied and it is stricter, never looser.
            assertEquals(r.lambda, OutOfPlaneSlenderness.evaluate(code, 3000.0, 400.0, braced = false).lambda, 0.0)
        }
    }

    /** No declared length is not a pass: the rule reports it and carries no band. */
    @Test
    fun aBlankLengthIsNotAVerdict() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val r = OutOfPlaneSlenderness.evaluate(code, null, 400.0)
            assertFalse(r.evaluated)
            assertNull(r.band)
            assertEquals(0.0, r.lambda, 0.0)
        }
        // A zero or negative length is the same state, and so is a side that cannot be formed.
        assertFalse(OutOfPlaneSlenderness.evaluate(DesignCode.ECP, 0.0, 400.0).evaluated)
        assertFalse(OutOfPlaneSlenderness.evaluate(DesignCode.ECP, 3000.0, 0.0).evaluated)
    }

}
