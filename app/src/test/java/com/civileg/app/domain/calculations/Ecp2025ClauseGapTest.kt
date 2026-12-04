package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import com.civileg.app.domain.calculations.beam.BeamDrawingPackageBuilder
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import com.civileg.app.domain.calculations.ecp.EcpMinSteel
import com.civileg.app.domain.entities.BeamDesignResult
import com.civileg.app.domain.entities.BarGroup
import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.FrameNode
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SupportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * ECP 203-2025 clause gaps in the engine, one test per clause.
 *
 * Every test in this class is expected to FAIL on master b3bc3a62. Each failure message names the
 * printed page and the number the clause requires, so the red run is readable on its own.
 *
 * The printed pages are from the ECP 203-2025 scan (/downloads/file-6f2d5588.pdf, footer
 * "ECP 203/2025", cover "Sixth Update, 2025"). Printed page = PDF page - 80 for parts 2 to 4;
 * part 6 pages print as "N-6" and are at PDF = N + 191.
 *
 * These tests assert the clause. They do not change the engine.
 */
class Ecp2025ClauseGapTest {

    // ------------------------------------------------------------------ helpers

    private fun beamResult(
        width: Double,
        depth: Double,
        fy: Double,
        asRequired: Double
    ) = BeamDesignResult(
        beamWidth = width,
        beamDepth = depth,
        span = 6.0,
        clearSpan = 5.5,
        effectiveDepth = depth - 90.0,
        fcu = 30.0,
        fy = fy,
        deadLoad = 25.0,
        liveLoad = 15.0,
        designCode = DesignCode.ECP,
        supportType = "SS",
        sectionType = "RECTANGULAR",
        bottomBarCount = 6,
        bottomBarDia = 20,
        topBarCount = 2,
        topBarDia = 12,
        stirrupDia = 10,
        stirrupSpacingSupport = 100.0,
        stirrupSpacingMidspan = 150.0,
        asRequired = asRequired
    )

    /** Mark 05 is the side / skin group in the beam drawing package. */
    private fun sideBarGroup(depth: Double, width: Double, asRequired: Double): BarGroup? =
        BeamDrawingPackageBuilder.buildPackage(beamResult(width, depth, 500.0, asRequired))
            .groups
            .find { it.mark == "05" }

    private fun refusesFlexure(fcu: Double, fy: Double): Boolean = try {
        ECPBeam().calculateFlexureReinforcement(
            fcu = fcu,
            fy = fy,
            width = 300.0,
            effectiveDepth = 550.0,
            totalDepth = 620.0,
            designMoment = 150.0,
            loadCombination = LoadCombination.DEAD_LIVE
        )
        false
    } catch (e: IllegalArgumentException) {
        true
    }

    // ------------------------------------------------------------------ item 1

    @Test
    fun `item 1 - fy 280 must not take the ordinary mild steel minimum floor`() {
        // Printed 2-15 (PDF 43) and Table 2-8 on printed 2-17 (PDF 45): the load-carrying grades are
        // 240, 350, 400, 420, 500, 600 and 700 N/mm2. No 2025 bar has fy 280 or 300.
        val legalRibbedGrade = EcpMinSteel.floorRatio(30.0, 350.0) // B350DWR: 0.15% at fcu 30
        val typed280 = EcpMinSteel.floorRatio(30.0, 280.0)

        assertEquals(
            "ECP 203-2025 printed 2-15 and Table 2-8 (printed 2-17) list no fy 280 bar: the grades are " +
                "240, 350, 400, 420, 500, 600, 700. The engine still classifies fy 280 as ordinary mild " +
                "steel and applies the 0.25% floor, which no legal bar can receive.",
            legalRibbedGrade, typed280, 1e-12
        )
        val asMinAt280 = EcpMinSteel.beamArea(30.0, 280.0, 300.0, 550.0)
        val asMinAt350 = EcpMinSteel.beamArea(30.0, 350.0, 300.0, 550.0)
        assertTrue(
            "ECP 203-2025 printed 2-15 lists no fy 280 bar, so the flexure path must refuse the grade. " +
                "It designs with it instead: As,min = $asMinAt280 mm2 at fy 280 against $asMinAt350 mm2 for " +
                "the legal B350DWR (Eq 4-9, fcu 30, b 300, d 550).",
            refusesFlexure(30.0, 280.0)
        )
    }

    // ------------------------------------------------------------------ item 2

    @Test
    fun `item 2 - concrete and steel grade pairs the code forbids must be refused`() {
        // Table 2-13 on printed 2-22 (PDF 50), repeated in clause 4-1-2-4-1 item 3 on printed 4-2 (PDF 82):
        // 420 < fy <= 500 needs fcu >= 30; 500 < fy <= 600 needs fcu >= 35; 600 < fy <= 700 needs fcu >= 40.
        val forbidden = listOf(25.0 to 500.0, 30.0 to 600.0, 35.0 to 700.0)
        forbidden.forEach { (fcu, fy) ->
            assertTrue(
                "ECP 203-2025 Table 2-13 (printed 2-22) puts fcu $fcu with fy $fy in the not-permitted " +
                    "block. The ECP flexure path designed it instead of refusing the pair.",
                refusesFlexure(fcu, fy)
            )
        }
        assertFalse(
            "Control: fcu 30 with fy 420 is permitted by Table 2-13 and must still design.",
            refusesFlexure(30.0, 420.0)
        )
    }

    // ------------------------------------------------------------------ item 8

    @Test
    fun `item 8 - ECP effective inertia must follow printed 6-1`() {
        // Printed 1-6 and 2-6 (PDF 192, 193), part 6 clause 6-1: beams Ieff = 0.5 Ig, flat slabs 0.25 Ig,
        // columns 0.7 Ig uncracked and 0.5 Ig cracked, shear walls 0.7 Ig and 0.35 Ig.
        val nodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed),
            FrameNode(2, 6.0, 0.0, SupportType.Fixed)
        )
        val beam = FrameMember(
            id = 1,
            nodeI = 1,
            nodeJ = 2,
            materialType = FrameMaterialType.Concrete,
            memberType = FrameMemberType.Beam,
            concreteSection = ConcreteSectionProps(300.0, 500.0, 30.0, 400.0, 50.0)
        )
        val ecp = FrameAnalysisEngine.getMemberStiffnessProps(
            beam, nodes, FrameAnalysisSettings(designCode = DesignCode.ECP)
        )!!
        val aci = FrameAnalysisEngine.getMemberStiffnessProps(
            beam, nodes, FrameAnalysisSettings(designCode = DesignCode.ACI)
        )!!

        assertEquals(
            "ECP 203-2025 6-1 (printed 1-6 and 2-6) sets beams to 0.50 Ig. The engine applies 0.35 Ig " +
                "to every concrete beam under every design code.",
            0.50, ecp.I / ecp.Ig, 1e-9
        )
        assertTrue(
            "The effective inertia does not depend on the selected code: ECP and ACI return the same I " +
                "(${ecp.I}), so nothing reads DesignCode.ECP. Flat slabs (0.25 Ig) and shear walls " +
                "(0.70 / 0.35 Ig) have no member type at all.",
            abs(ecp.I - aci.I) > 1e-12
        )
    }

    // ----------------------------------------------------------------- item 12

    @Test
    fun `item 12 - R must be reduced to 85 percent when 6-8-2-2 detailing is not met`() {
        // Printed 81-6 (PDF 272), clause 6-8-2-1: where the requirements of 6-8-2-2 are not met, the
        // seismic loads are computed with 85% of the R value for limited-ductility frames from ECP 201.
        val engine = ECPSeismic()
        val typedR = 5.0
        val asTyped = engine.calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, typedR, 30.0)
        val asRequired = engine.calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, typedR * 0.85, 30.0)
        val understatement = (asTyped.baseShear / asRequired.baseShear - 1.0) * 100.0

        assertEquals(
            "The frame in this test does not meet 6-8-2-2, so ECP 203-2025 6-8-2-1 (printed 81-6) requires " +
                "R = 0.85 x 5.0 = 4.25. The engine has no input for the detailing status and used R = 5.0, " +
                "understating base shear by ${"%.1f".format(understatement)}%.",
            asRequired.baseShear, asTyped.baseShear, 1e-6
        )
        assertEquals(
            "The result reports the typed R back unchanged instead of the R the clause allows.",
            typedR * 0.85, asTyped.responseModification, 1e-9
        )
    }

    // ------------------------------------------------------------- items 5 and 6

    @Test
    fun `item 5 - side bars over 600 mm must meet the 8 percent area and the 300 mm spacing`() {
        // Printed 6-39 (PDF 230), clause 6-3-1-9 item 5: a beam deeper than 600 mm, other than the slab
        // thickness, takes side shrinkage bars with area >= 8% of the tension steel area and spacing <= 300 mm.
        val asRequired = 2500.0
        val group = sideBarGroup(depth = 750.0, width = 300.0, asRequired = asRequired)
        assertNotNull(
            "ECP 203-2025 6-3-1-9 item 5 (printed 6-39): a 750 mm deep beam must carry side shrinkage " +
                "bars. The drawing package has no mark 05 group.",
            group
        )
        group!!
        assertTrue(
            "6-3-1-9 item 5: side area >= 8% x $asRequired = 200 mm2. The package gives " +
                "${"%.1f".format(group.totalAreaMm2)} mm2 (${group.count} bars of ${group.diameterMm} mm).",
            group.totalAreaMm2 >= 0.08 * asRequired
        )
        assertNotNull(
            "6-3-1-9 item 5: side bar spacing <= 300 mm. The package sets no spacing value on the skin group.",
            group.spacingMm
        )
        assertTrue(
            "6-3-1-9 item 5: side bar spacing ${group.spacingMm} mm exceeds 300 mm.",
            group.spacingMm!! <= 300.0
        )
    }

    @Test
    fun `item 6 - side bars over 900 mm must meet the diameter equation`() {
        // Printed 6-39 (PDF 230), clause 6-3-1-9 item 6: a beam deeper than 900 mm, other than the slab
        // thickness, takes side shrinkage bars with area >= 8% of the tension steel area, spacing <= 300 mm,
        // and diameter not less than phi >= sqrt(Sb x b / fy) with b capped at 500 mm.
        val asRequired = 2500.0
        val width = 600.0
        val group = sideBarGroup(depth = 1200.0, width = width, asRequired = asRequired)
        assertNotNull(
            "ECP 203-2025 6-3-1-9 item 6 (printed 6-39): a 1200 mm deep beam must carry side shrinkage " +
                "bars. The drawing package has no mark 05 group.",
            group
        )
        group!!
        val bEffective = minOf(width, 500.0)
        val spacing = group.spacingMm
        assertNotNull(
            "6-3-1-9 item 6: the diameter equation needs the side bar spacing Sb. The package sets none.",
            spacing
        )
        val requiredDiameter = sqrt(spacing!! * bEffective / 500.0)
        assertTrue(
            "6-3-1-9 item 6: phi >= sqrt(Sb x b / fy) = sqrt(${"%.0f".format(spacing)} x " +
                "${"%.0f".format(bEffective)} / 500) = ${"%.2f".format(requiredDiameter)} mm. The package " +
                "uses ${group.diameterMm} mm.",
            group.diameterMm >= requiredDiameter
        )
        assertTrue(
            "6-3-1-9 item 6: side area >= 8% x $asRequired = 200 mm2. The package gives " +
                "${"%.1f".format(group.totalAreaMm2)} mm2.",
            group.totalAreaMm2 >= 0.08 * asRequired
        )
    }

    // ----------------------------------------------------------------- control

    @Test
    fun `control - a beam under 600 mm takes no side bars`() {
        assertNull(
            "A 500 mm deep beam is below the 600 mm threshold of 6-3-1-9 item 5 and takes no side bars.",
            sideBarGroup(depth = 500.0, width = 300.0, asRequired = 1200.0)
        )
    }
}
