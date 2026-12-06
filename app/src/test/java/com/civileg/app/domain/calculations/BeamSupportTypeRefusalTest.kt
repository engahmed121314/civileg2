package com.civileg.app.domain.calculations

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An unknown support type must never be analysed as a simply supported beam. It refuses and names
 * the string it did not recognise.
 */
class BeamSupportTypeRefusalTest {

    private val engine = BeamDesignEngine()

    @Test
    fun analyzeBeam_unknownSupportType_throwsNamingTheType() {
        var refusal: IllegalArgumentException? = null
        try {
            engine.analyzeBeam(6.0, 20.0, "PINNED")
        } catch (e: IllegalArgumentException) {
            refusal = e
        }
        assertNotNull("analyzeBeam must refuse an unknown support type", refusal)
        assertTrue(
            "the refusal must name the type it did not recognise, was: ${refusal?.message}",
            refusal?.message?.contains("PINNED") == true
        )
    }

    @Test
    fun analyzeBeam_knownSupportTypes_stillAnalyse() {
        for (type in listOf("SS", "SIMPLY_SUPPORTED", "FF", "FIXED_FIXED", "FH", "FIXED_HINGED", "CANTILEVER")) {
            val r = engine.analyzeBeam(6.0, 20.0, type)
            assertTrue("$type produced no moment", r.maxMoment > 0.0)
        }
    }
}
