package com.civileg.app.domain.calculations.utils

import android.os.Parcel
import com.civileg.app.domain.calculations.beam.BeamStrength
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A beam result saved before designStrengthMpa existed carries no strength, and both surfaces that print it must
 * print nothing for such a record rather than a default. A default would state a strength the design never used,
 * which is the defect this field exists to prevent.
 *
 * The record below is built the way the saved one was: the constructor names only fields that existed before this
 * change, and designStrengthMpa is not among them. Building a new result with the field left unset would prove
 * nothing about records already on a user's device, so the parcel round trip is checked as well.
 */
@RunWith(RobolectricTestRunner::class)
class BeamResultDesignStrengthTest {

    /** A record as it was stored before this change: every argument below is a field that already existed. */
    private fun savedBeforeThisChange(): BeamResult = BeamResult(
        width = 250.0,
        depth = 600.0,
        mu = 180.0,
        vu = 120.0,
        isSafe = true,
        code = DesignCode.ACI,
        span = 6.0,
        appliedMoment = 180.0,
        appliedShear = 120.0,
        reinforcementBottom = ReinforcementBar(numBars = 4, diameter = 16),
        reinforcementTop = ReinforcementBar(numBars = 2, diameter = 12)
    )

    private fun roundTrip(result: BeamResult): BeamResult {
        val parcel = Parcel.obtain()
        try {
            result.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            return BeamResult.CREATOR.createFromParcel(parcel)
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun `a saved result carries no strength`() {
        assertNull(savedBeforeThisChange().designStrengthMpa)
    }

    @Test
    fun `a saved result round trips as no strength, not zero`() {
        val read = roundTrip(savedBeforeThisChange())
        assertNull("0.0 would print a strength the design never used", read.designStrengthMpa)
        assertNull(BeamStrength.reportRow(read.code, 25.0, read.designStrengthMpa))
    }

    @Test
    fun `a result that recorded one keeps it through the parcel and prints it`() {
        val result = savedBeforeThisChange().copy(designStrengthMpa = 24.0)
        val read = roundTrip(result)
        assertEquals(24.0, read.designStrengthMpa!!, 1e-9)
        assertNotNull(BeamStrength.reportRow(read.code, 30.0, read.designStrengthMpa))
    }
}
