package com.civileg.app.ui.compose.components

import com.civileg.app.domain.calculations.aci.ACIStaircase
import com.civileg.app.domain.calculations.aci.NO_MN_RATIO
import com.civileg.app.domain.calculations.aci.NO_PN_RATIO
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StairType
import com.civileg.app.domain.calculations.base.StaircaseDesign
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.ecp.ECPStaircase
import com.civileg.app.domain.calculations.sbc.SBCStaircase
import com.civileg.app.domain.calculations.utils.checkReasonText
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every reason an engine can put on a row that did not run must have an Arabic twin.
 *
 * The card prints no sentence for a reason it cannot translate, because an English sentence inside the Arabic screen
 * is the defect the row model exists to remove. That makes a missing entry invisible to a user and invisible to a
 * reader of the code, so it is caught here instead: this test drives the engines and fails on every reason that has
 * no entry, naming the lane, the case and the sentence.
 *
 * The stair lanes are enumerated exhaustively because they are the ones whose reasons reach the card today. A new
 * engine whose reasons reach it belongs in this sweep the moment it does.
 */
class CheckRowReasonTranslationTest {

    private val lanes: Map<String, StaircaseDesign> = mapOf(
        "ECP" to ECPStaircase(), "ACI" to ACIStaircase(), "SBC" to SBCStaircase()
    )

    private fun input(type: StairType, support: StairSupportCondition) = StaircaseInput(
        stairType = type, span = 3.0, totalRise = 1.8, stairWidth = 1.2, waistThickness = 200.0,
        fcu = 25.0, fy = 400.0, supportCondition = support,
        landingLengthMm = 1200.0, landingWidthMm = 1200.0, landingThicknessMm = 150.0
    )

    /**
     * The flat-slab reasons are built at run time (they carry the list of why the empirical method did not apply), so
     * they can never be map entries. The engines write them with fsT, which already follows the device locale: an
     * Arabic sentence is not a miss, and the map's miss rule must not blank it.
     */
    @Test
    fun `the shear wall reasons for a capacity that is not positive have an Arabic twin`() {
        // Both are arithmetic, not a code claim: the section gave no positive capacity, so there is no ratio. They
        // are constants rather than built sentences, so the sweep below would not reach them.
        assertNotNull(checkReasonTranslation(NO_MN_RATIO))
        assertNotNull(checkReasonTranslation(NO_PN_RATIO))
    }

    @Test
    fun `an Arabic reason is not a translation miss`() {
        val arabic = "لم يُحسب: الطريقة التجريبية (ECP 203-2025 6-2-5-5-a) غير قابلة للتطبيق"
        assertTrue(reasonAlreadyArabic(arabic))
        assertNull(checkReasonTranslation(arabic))
        assertTrue(!reasonAlreadyArabic("the punching section d/2 beyond the reinforced zone is not assessed"))
    }

    @Test
    fun `every reason the stair engines put on a row that did not run has an Arabic twin`() {
        val misses = linkedSetOf<String>()
        var reasonsSeen = 0
        for ((laneName, lane) in lanes) {
            for (type in StairType.values()) {
                for (support in StairSupportCondition.values()) {
                    val result = runCatching { lane.designStaircase(input(type, support)) }.getOrNull() ?: continue
                    result.safetyChecks.filter { it.notAssessed }.forEach { check ->
                        val reason = checkReasonText(check.description)
                        if (reason.isBlank()) return@forEach
                        reasonsSeen++
                        if (checkReasonTranslation(reason) == null) {
                            misses.add("$laneName $type $support: $reason")
                        }
                    }
                }
            }
        }
        assertTrue("no unassessed reason was produced at all, so nothing was checked", reasonsSeen > 0)
        assertTrue(
            "these reasons have no Arabic twin, so the Arabic card prints its label and no sentence:\n" +
                misses.joinToString("\n"),
            misses.isEmpty()
        )
    }

    @Test
    fun `a sentence with no entry is reported as missing rather than passed through`() {
        // The check that the sweep above depends on: if the lookup answered every string, the sweep would be silent
        // about a new engine sentence.
        assertNull(
            "an untranslated sentence must come back as missing, not as itself",
            checkReasonTranslation("A sentence no engine writes yet")
        )
        assertNotNull(
            "the implemented-model sentence is in the map",
            checkReasonTranslation("Implemented analysis model for this stair case")
        )
    }
}
