package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.sqrt

/**
 * ECP 203-2025 Eq 4-1/4-2 (printed 4-5): Mu = (As fy/gs)(d - a/2) with a = (As fy/gs)/((0.67 fcu/gc) b), which gives
 * z = d(0.5 + sqrt(0.25 - K/0.893)) for K = Mu/(fcu b d^2), and the print caps the lever arm at z <= 0.95 d.
 *
 * The tank computed its own lever arm at three sites and used z = 0.7 d whenever 0.25 - K/0.893 went negative. No
 * clause prints 0.7 d: the printed expression simply ends where the root goes imaginary, and clamping the root at zero
 * is the conservative end of the same curve, which is what the one shared implementation does. These cases fail on that
 * code: the first two on the lever arm itself, the third on the steel it produces, the fourth on the source.
 */
class EcpTankLeverArmTest {

    private val t = 300.0
    private val cover = 35.0
    private val fcu = 30.0
    private val fy = 420.0
    private val d12 = t - cover - 12.0 / 2.0          // 259 for the first bar the loop tries
    private fun mu(kTarget: Double) = kTarget * fcu * 1000.0 * d12 * d12

    /** K = 0.263 at a 25 mm bar: past the point where the printed root is real, so z is the clamped 0.5 d, not 0.7 d. */
    @Test fun whereTheRootEndsTheLeverArmIsHalfTheDepth() {
        val des = ECPTank().designWaterFlexure(mu(0.25), fcu, fy, t, cover)
        assertTrue("the case must be past the root, K = " + des.K, 0.25 - des.K / 0.893 < 0.0)
        assertEquals(0.5 * des.d, des.lever, 1e-9)
        // As = Mu / (beta_cr fy/gs z): beta 0.58 for a 25 mm bar at fy 420 (Table 4-15), fs = 420/1.15 = 365.217,
        // z = 0.5 x 252.5 = 126.25, Mu = 0.25 x 30 x 1000 x 259^2 = 503.1 kN.m -> 18812.7 mm2/m.
        // The 0.7 d it replaces gave 13437.6 mm2/m on the same moment: 40 per cent less steel than the printed curve.
        assertEquals(18812.65, des.asRequired, 1.0)
    }

    /** K = 0.01: the printed root gives 0.9887 d, which the print's cap cuts to 0.95 d. */
    @Test fun theLeverArmIsCappedAtNinetyFivePerCentOfTheDepth() {
        val des = ECPTank().designWaterFlexure(mu(0.01), fcu, fy, t, cover)
        val uncapped = des.d * (0.5 + sqrt(0.25 - des.K / 0.893))
        assertTrue("the case must need the cap: uncapped " + uncapped + " vs d " + des.d, uncapped > 0.95 * des.d)
        assertEquals(0.95 * des.d, des.lever, 1e-9)
        // The minimum governs at this moment (0.1875% of b.t at 300 mm = 565.5), so the steel does not move here.
        assertEquals(565.49, des.asRequired, 1.0)
    }

    /** A moment in the range the tank actually designs: the printed expression is under the cap, so nothing moves. */
    @Test fun theOrdinaryRangeIsUnchanged() {
        val des = ECPTank().designWaterFlexure(mu(0.06), fcu, fy, t, cover)
        val printed = des.d * (0.5 + sqrt(0.25 - des.K / 0.893))
        assertTrue("the case must sit under the cap", printed < 0.95 * des.d)
        assertEquals(printed, des.lever, 1e-9)
        // As = 120.7e6 / (0.75 x 365.217 x 238.07) with beta 0.75 for a 16 mm bar at fy 420 (Table 4-15).
        assertEquals(1851.65, des.asRequired, 1.0)
    }

    /** The three sites are one implementation now: no site may carry its own fallback again. */
    /** Resolved the way the other source-reading tests here do: walk up from the working directory, with and without
     *  the app/ prefix, and name the paths tried when the file is not there. */
    private fun source(relative: String): String {
        var dir: File? = File("").absoluteFile
        repeat(4) {
            for (prefix in listOf("", "app/")) {
                val candidate = File(dir, prefix + relative)
                if (candidate.isFile) return candidate.readText()
            }
            dir = dir?.parentFile
        }
        throw AssertionError(
            "source not found: " + relative + " from " + File("").absolutePath +
                "; walked up four levels with and without the app/ prefix"
        )
    }

    @Test fun theTankNoLongerCarriesItsOwnLeverArm() {
        val source = source("src/main/java/com/civileg/app/domain/calculations/ecp/ECPTank.kt")
        assertFalse(
            "the tank must not compute a lever arm of its own: ECP 203-2025 Eq 4-1/4-2 lives in ECP2025Flexure",
            source.contains("d * 0.7")
        )
        assertEquals(
            "the three lever-arm sites must all call the shared implementation",
            3, Regex("ECP2025Flexure\\.leverArm\\(").findAll(source).count()
        )
    }
}
