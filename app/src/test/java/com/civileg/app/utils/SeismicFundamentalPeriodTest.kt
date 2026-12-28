package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The seismic page's period, in the two states it can be in.
 *
 * The page used to print 0.01 s as the engine's T1 whenever the engine returned nothing positive. These cases pin both
 * halves: a formed period passes through unchanged at the page's own precision, and an unformed one is null and prints
 * a sentence instead of a number. The number in [aFormedPeriodIsUnchanged] is the point of the test - a "not null"
 * assertion would pass a fix that quietly moved a real design's T1.
 */
class SeismicFundamentalPeriodTest {

    @Test fun aFormedPeriodIsUnchanged() {
        // The engine's own value for a real case, to four places as it arrives: 0.6234 s must print as 0.623 sec.
        assertEquals(0.6234, SeismicFundamentalPeriod.formed(0.6234)!!, 0.0)
        assertEquals("0.623 sec", SeismicFundamentalPeriod.periodLine(SeismicFundamentalPeriod.formed(0.6234)))
        assertEquals("0.1234 g", SeismicFundamentalPeriod.accelLine(0.1234))
    }

    @Test fun anUnformedPeriodIsNullAndNotASubstitute() {
        assertNull(SeismicFundamentalPeriod.formed(0.0))
        assertNull(SeismicFundamentalPeriod.formed(-0.5))
        assertNull(SeismicFundamentalPeriod.formed(Double.NaN))
        assertNull(SeismicFundamentalPeriod.formed(Double.POSITIVE_INFINITY))
    }

    @Test fun theOldSubstituteCanNeverBePrinted() {
        // The value the page used to substitute: it must not be reachable from an unformed period, and the row must
        // say so in words rather than print 0.010.
        val line = SeismicFundamentalPeriod.periodLine(SeismicFundamentalPeriod.formed(0.0))
        assertEquals(SeismicFundamentalPeriod.NOT_FORMED, line)
        assertFalse(line.contains("0.010"))
        assertFalse(line.contains("sec"))
        assertTrue(line.contains("Not formed"))
    }

    @Test fun theAccelerationRowFollowsTheSameRule() {
        assertEquals(SeismicFundamentalPeriod.NOT_FORMED, SeismicFundamentalPeriod.accelLine(null))
        assertEquals("0.0000 g", SeismicFundamentalPeriod.accelLine(0.0))
        // 0.0 g is a value the spectrum can return and the page prints it; only a missing period makes it unissued.
        assertFalse(SeismicFundamentalPeriod.accelLine(0.0) == SeismicFundamentalPeriod.NOT_FORMED)
    }
}
