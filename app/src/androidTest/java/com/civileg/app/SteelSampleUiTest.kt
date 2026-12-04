package com.civileg.app

import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Steel page sample cases for the closure audit: the member, the bolted connection and the welded connection.
 *
 * Lane: the ECP steel selection (SteelCodeEdition.of(ECP) reads "ECP 205"; DesignCode.kt claims no verified edition for
 * any code, so none is claimed here either). The section properties are computed from the geometry the library holds,
 * not read from a table, so every number below is hand-calculated with the same formulas the page runs. The resistance
 * factors are the page's own constants: 0.85 bending, 0.80 compression, 0.90 shear, 0.75 for the connection checks.
 *
 * MEMBER (Member Design tab, HEB 100, ST37 fy 240, length 3.0 m so Lb = L = 3000 mm, Pu 150 kN, Mu 10 kN.m, Vu 20 kN):
 *  A = 2 x 100 x 10 + 80 x 6 = 2480 mm2; Ix = (100 x 100^3 - 94 x 80^3)/12 = 4.3227e6 mm4; Sx = Ix/50 = 86453 mm3;
 *  Zx = 100 x 10 x 90 + 6 x 80^2/4 = 99600 mm3; Iy = 2 x 10 x 100^3/12 + 80 x 6^3/12 = 1.6681e6 mm4; ry = 25.93 mm.
 *  Flexure: Mp = Fy Zx = 23.904 kN.m (F2-1). Flange lambda_f = (100-6)/(2 x 10) = 4.70 is below lambda_pf = 10.97 and
 *   web lambda_w = 80/6 = 13.33 is below lambda_rw = 164.5, so Mn = Mp before lateral-torsional buckling. Lp =
 *   1.76 ry sqrt(E/Fy) = 1318 mm (F2-5) and Lr = 9396 mm (F2-6), so Lb = 3000 mm falls between them: Mn = 23.904 -
 *   (23.904 - 0.7 Fy Sx) x (3000-1318)/(9396-1318) = 21.95 kN.m (F2-2), and 0.85 x 21.95 = 18.66 kN.m, shown 18.7.
 *  Shear: Aw = 80 x 6 = 480 mm2 and h/tw = 13.3 is under the web shear-buckling limit, so Cv = 1 and
 *   Vn = 0.6 x 240 x 480 = 69.12 kN (G2-1); 0.90 x 69.12 = 62.21 kN, shown 62.2.
 *  Compression: lambda = 3000/25.93 = 115.7, Fe = pi^2 E/lambda^2 = 147.6 MPa, Fcr = 0.658^(Fy/Fe) Fy = 121.5 MPa
 *   (the inelastic curve calculateFcr applies), so 0.80 x 121.5 x 2480/1000 = 241.0 kN.
 *  Utilization = max(150/241.0, 10/18.66, 20/62.21) = 0.622 -> 62%, member safe.
 *  Input change: Pu 300 kN on the same section gives 300/241.0 = 1.245 -> 124% and a failed status; the three
 *   capacities do not move because none of them depends on Pu.
 *
 * BOLTED (Connections tab, Bolted (Shear), M20 grade 8.8, 4 bolts, spacing 75 mm, edge 40 mm, plate 10 mm, Fu 400 MPa,
 *  Vu 100 kN): Ab = 314.2 mm2 and Fnv = 0.45 x 800 = 360 MPa, so 0.75 x 360 x 314.2 = 84.83 kN per bolt in shear
 *  (J3-1, J3-6). Bearing: Lc at the edge = 40 - 22/2 = 29 mm gives 0.75 x 1.2 x 29 x 10 x 400 = 104.4 kN, the
 *  2.4 d t Fu case gives 144.0 kN and Lc between bolts = 53 mm gives 190.8 kN, so bearing does not govern and the
 *  shear value 84.83 kN controls (J3-10). 100/(84.83 x 4) = 0.295 -> 29%. Tension capacity 0.75 x 600 x 314.2 =
 *  141.4 kN (J3-5, Table J3.2).
 *
 * WELDED (Connections tab, Combined Conn., fillet 6 mm, 200 mm, E70XX FEXX 482 MPa, force 100 kN, plate 10 mm):
 *  throat = 0.707 x 6 = 4.242 mm, Aw = 848.4 mm2, Fw = 0.60 x 482 = 289.2 MPa, so 0.75 x 289.2 x 848.4 = 184.02 kN
 *  (J2-4), shown 184.0, and 100/184.02 = 0.543 -> 54%.
 */
class SteelSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "steel") }

    /**
     * Brings a tab of the scrollable tab row into view first: the row scrolls horizontally and a tab can sit off screen,
     * where a click lands outside the window and nothing happens.
     */
    private fun tab(label: String) {
        runCatching { rule.onAllNodes(hasScrollAction())[0].performScrollToNode(k.L(label)) }
        k.tapClickable(k.L(label))
    }

    /**
     * Waits until the screen carries [text]. The engines run in a coroutine and the previous result stays composed
     * until the new one lands, so waiting on a result header alone can return against the old result.
     */
    private fun awaitText(text: String, timeoutMs: Long = 90000) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            rule.waitForIdle()
            if (k.exists(k.L(text))) return
            android.os.SystemClock.sleep(150)
        }
        throw AssertionError("no '$text' on screen after " + (timeoutMs / 1000) + " s")
    }

    /**
     * The member report is written to Documents, which SampleKit.export already watches. The weld and bolt reports are
     * written to the app cache instead, so this is the same monitor-and-copy step pointed at that directory: the
     * ACTION_VIEW monitor stays registered until the file is copied, otherwise the PDF viewer opens for real and takes
     * the screen away from the next case.
     */
    private fun exportFromCache(name: String, button: SemanticsMatcher) {
        val dir = k.context.cacheDir
        val existing = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        val viewer = k.instrumentation.addMonitor(
            IntentFilter(Intent.ACTION_VIEW).apply { addDataType("application/pdf") }, null, true
        )
        try {
            k.settleForeground()
            k.tapClickable(button)
            val deadline = System.currentTimeMillis() + 60000
            var f: File? = null
            while (System.currentTimeMillis() < deadline) {
                f = dir.listFiles()?.filter { it.extension == "pdf" && it.name !in existing && it.length() > 100 }
                    ?.maxByOrNull { it.lastModified() }
                if (f != null) break
                android.os.SystemClock.sleep(1000)
            }
            if (f == null) {
                k.failures += "EXPORT " + name + ": no .pdf file appeared in the app cache within 60 s"
                return
            }
            android.os.SystemClock.sleep(1500)
            f.copyTo(File(k.out, name + ".pdf"), overwrite = true)
            k.settleForeground()
        } finally { k.instrumentation.removeMonitor(viewer) }
    }

    @Test fun steelOwnerCases() {
        k.open("home_steel")
        k.step("1-bolted-connection") {
            // Tabs are switched before any result exists, so the tab label is the only exact "Connections" on the page.
            tab("Connections")
            k.setField("Dia (mm)", "20"); k.setField("No. of bolts", "4")
            k.setField("Spacing (mm)", "75"); k.setField("Edge dist. (mm)", "40")
            k.setField("Plate thickness (mm)", "10"); k.setField("Plate tensile strength (MPa)", "400")
            k.setField("Shear Vu (kN)", "100")
            k.tapClickable(k.L("Design Connection"))
            k.waitVisible(k.L("Bolted Connection Results"), 60000)
            awaitText("84.8 kN")
            k.toTop(); k.shot("1-bolted"); k.dump("1-bolted")
            k.expect("1-bolted", "84.8 kN", "104.4", "141.4", "29%", "Check passes")
            exportFromCache("1-bolted-connection", k.L("PDF Report"))
        }
        k.step("2-welded-connection") {
            // Combined Conn. designs the weld only, so the card below carries one PDF button and no bolt result.
            k.tapClickable(k.L("Combined Conn."))
            k.setField("Weld Size s (mm)", "6"); k.setField("Weld Length L (mm)", "200")
            k.setField("Factored Force (kN)", "100")
            k.tapClickable(k.L("Design Connection"))
            k.waitVisible(k.L("Welded Connection Results"), 60000)
            awaitText("184.0 kN")
            k.toTop(); k.shot("2-welded"); k.dump("2-welded")
            k.expect("2-welded", "184.0 kN", "848.4", "54%", "Check passes")
            k.expectAbsent("2-welded", "Bolted Connection Results")
            exportFromCache("2-welded-connection", k.L("PDF Report"))
        }
        k.step("3-member-ecp") {
            tab("Member Design")
            k.tapClickable(k.L("Egyptian Code"))
            // Picking the category auto-selects that category's first profile, so the profile dropdown never has to be
            // scrolled to reach HEB 100.
            k.tapClickable(k.L("IPE (European I-Beams)"))
            k.tapClickable(k.L("HEB (European Wide Flange)"))
            k.setField("Axial Pu (kN)", "150"); k.setField("Moment Mu (kN.m)", "10")
            k.setField("Shear Vu (kN)", "20"); k.setField("Length (m)", "3.0")
            k.tapClickable(k.L("Analyze Member"))
            k.waitVisible(k.L("Detailed Design Results"), 90000)
            awaitText("62%")
            k.toTop(); k.shot("3-member"); k.dump("3-member")
            k.expect("3-member", "HEB 100", "24.8 cm²", "19.5 kg/m",
                "241.0 kN", "18.7 kN.m", "62.2 kN", "62%", "Member is Safe")
            k.export("3-member-ecp", k.L("PDF Report"))
        }
        k.step("4-member-input-change") {
            k.setField("Axial Pu (kN)", "300")
            k.tapClickable(k.L("Analyze Member"))
            awaitText("124%")
            k.toTop(); k.shot("4-member-input-change"); k.dump("4-member-input-change")
            k.expect("4-member-input-change", "241.0 kN", "18.7 kN.m", "62.2 kN", "124%", "Section Inadequate")
            k.expectAbsent("4-member-input-change", "62%", "Member is Safe")
        }
        k.finish()
    }
}
