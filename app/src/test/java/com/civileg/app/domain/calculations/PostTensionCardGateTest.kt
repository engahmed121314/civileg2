package com.civileg.app.domain.calculations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The post-tensioning card is no longer hidden by a zero, and neither engine writes a zero where it computed nothing.
 *
 * This one reads the source files, so it compiles and runs against the tree before the change, where it fails: the
 * card was gated on `prestressForce > 0.0` (so a post-tensioned ECP slab, whose effective force was 0.0, showed no
 * card and no reason), and both engines carried 0.0 for numbers they never produced.
 *
 * Why a source read: this harness has no Compose runtime and no Android framework, so the card cannot be composed
 * here. The behaviour of the card's content is covered by PostTensionCardContentTest, and the engines' own results by
 * ECPPostTensionLossesNotComputedTest and SBCPostTensionedSlabTest.
 */
class PostTensionCardGateTest {

    private fun source(rel: String): String {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() }?.readText(charset = Charsets.UTF_8)
            ?: error("file $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    @Test
    fun theCardIsNoLongerHiddenWhenTheEffectiveForceIsZero() {
        val screen = source("main/java/com/civileg/app/ui/compose/screens/AdvancedDesignScreen.kt")
        assertFalse(
            "the card must not be gated on a non-zero effective force",
            screen.contains("takeIf { it.prestressForce > 0.0 }")
        )
        assertTrue(
            "the card must print the numbers the member has and name the ones it does not",
            screen.contains("PostTensionCardContent.of(pt)")
        )
        assertTrue(
            "the card must name what it did not compute in one line",
            screen.contains("card.missing.isNotEmpty()")
        )
    }

    @Test
    fun theEcpPathNoLongerReportsZerosForWhatItCannotCompute() {
        val ecp = source("main/java/com/civileg/app/domain/calculations/ecp/ECPAdvancedSlab.kt")
        assertFalse("the effective force must not be reported as 0.0", ecp.contains("prestressForce = 0.0,"))
        assertFalse("the service stress must not be reported as 0.0", ecp.contains("stressAtService = 0.0,"))
        assertTrue(
            "each absent number must be named with what it waits for",
            ecp.contains("PTNotComputed(PTField.PRESTRESS_FORCE")
        )
    }

    @Test
    fun theSbcPathNoLongerWritesAZeroTransferStress() {
        val sbc = source("main/java/com/civileg/app/domain/calculations/sbc/SBCPostTensionedSlab.kt")
        assertFalse(
            "a transfer stress this path does not compute must not be carried as 0.0",
            sbc.contains("stressAtTransfer = 0.0")
        )
        assertTrue(sbc.contains("PTField.STRESS_AT_TRANSFER"))
    }
}
