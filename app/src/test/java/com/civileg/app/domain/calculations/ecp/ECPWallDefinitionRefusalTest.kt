package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType

import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * A member that is not a wall is refused before any design runs.
 *
 * ECP 203 6-5-1 item 1: a wall is a vertical plate member whose section's longer dimension
 * exceeds five times the smaller, and whose thickness is at least 120 mm. A 100 mm member is not a wall under
 * the clause this page implements, and designing it as one produced a steel ratio measured against a rule that
 * never applied to it.
 *
 * The condition is on the section, so it is max(Lw, bw) against five times min(Lw, bw). The SBC and ACI
 * engines carry the narrower Lw against 5 bw, which agrees for a normal wall and disagrees for a section wider
 * than it is long; the test at the end pins that difference rather than leaving it to be discovered.
 */
class ECPWallDefinitionRefusalTest {

    private val engine = ECPShearWall()

    private fun refusal(input: ShearWallInput): String {
        try {
            engine.designWall(input)
        } catch (e: IllegalArgumentException) {
            return e.message ?: ""
        }
        fail("the member was designed instead of refused")
        error("unreachable")
    }

    @Test
    fun `a member under five times as long as it is thick is refused with the clause and both dimensions`() {
        val message = refusal(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5, wallLength = 100.0, wallThickness = 160.0))
        assertTrue("the clause is not named: $message", message.contains("Not a wall under 6-5-1 item 1"))
        assertTrue("the condition is not stated: $message",
            message.contains("the longer dimension of the section must exceed five times the smaller"))
        assertTrue("the two dimensions are not this member's: $message",
            message.contains("Lw = 100 mm against bw = 160 mm"))
        assertTrue("the required length is not printed beside the actual one: $message",
            message.contains("the longer dimension is 160 mm and would have to exceed 500 mm"))
        assertTrue("the reader is not told where the member is designed: $message",
            message.contains("Design it on the column page"))
        assertTrue("the refusal is not in Arabic as well: $message", message.contains("ليس حائطاً"))
    }

    @Test
    fun `exactly five times is not enough`() {
        // 1500 / 300 = 5.0, and the clause says the longer dimension must be greater than five times the
        // smaller, so the boundary itself is refused.
        val message = refusal(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5, wallLength = 1500.0, wallThickness = 300.0))
        assertTrue(message, message.contains("Not a wall under 6-5-1 item 1"))
    }

    @Test
    fun `a section just over five times is designed`() {
        val result = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5, wallLength = 1501.0, wallThickness = 300.0))
        assertTrue("the wall produced no result", result.safetyChecks.isNotEmpty())
    }

    @Test
    fun `the ratio is taken on the section, so a section wider than it is long is a wall`() {
        // 1200 / 200 = 6. The print's form accepts this member; Lw against 5 bw would refuse it, and that is
        // the difference the engines carry, stated here so it is visible.
        val result = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, numberOfStories = 5, wallLength = 200.0, wallThickness = 1200.0))
        assertTrue("the print's form of the condition is not the one applied", result.safetyChecks.isNotEmpty())
    }
}
