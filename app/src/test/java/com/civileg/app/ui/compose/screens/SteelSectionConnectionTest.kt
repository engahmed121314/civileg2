package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine
import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import com.civileg.app.domain.entities.area
import com.civileg.app.viewmodel.steelBoltedConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steel section page's connection choice: what each choice hands the tension design, and what the design then does
 * with it.
 *
 * The page used to hand nothing, so every tensile member was refused before AISC D2/D3/J4.3 could run: the design was
 * in the engine and no page could reach it. These tests pin both ends of that - NOT KNOWN stays a refusal, and a welded
 * choice reaches a design whose governing limit is the gross area and nothing else.
 */
class SteelSectionConnectionTest {

    private fun ipe300() = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1,
        grade = SteelGrade.ST37, customName = "IPE 300"
    )

    @Test
    fun thePageOpensWithNoConnection() {
        // NOT KNOWN is the first choice and it must stay a refusal: a page that guessed a connection would design the
        // member on a connection nobody stated, and the net area, U and the block-shear plane all come from it.
        assertEquals(STEEL_CONNECTION_NOT_KNOWN, STEEL_CONNECTION_CHOICES.first().first)
        assertNull(steelSectionConnection(STEEL_CONNECTION_NOT_KNOWN))
        assertNull(steelSectionConnection(-1))
    }

    @Test
    fun aWeldedChoiceReachesTheDesignOnTheGrossArea() {
        val section = ipe300()
        val connection = steelSectionConnection(STEEL_CONNECTION_WELDED)!!
        assertTrue(connection.type is ConnectionType.Welded)

        val design = AISCSteelDesignEngine().designTensionMember(section, section.grade, 500.0, connection.type)

        // The gross area is derived from the section's own four dimensions - h, bf, tf, tw - rather than typed in as a
        // table value, so the expectation moves with the section. ISection carries no area of its own: two rectangles,
        // the flange plate minus the web that cuts through it.
        val ag = section.h * section.bf - (section.bf - section.tw) * (section.h - 2 * section.tf)

        // Welded: An = Ag with U = 1.0, and J4.3 is not a welded limit state (the engine returns +infinity for it), so
        // D2-1 gross yielding is the only limit that can govern - which is exactly the caveat the page prints.
        assertEquals(0.90 * section.grade.fy * ag / 1000.0, design.grossYielding, 1e-6)
        assertTrue(design.blockShear.isInfinite())
        assertEquals(design.grossYielding, design.designCapacity, 1e-6)
        assertEquals(500.0 / design.designCapacity, design.utilizationRatio, 1e-9)
    }

    @Test
    fun aPressedChoiceAlsoReachesTheDesign() {
        val connection = steelSectionConnection(STEEL_CONNECTION_PRESSED)!!
        assertTrue(connection.type is ConnectionType.Pressed)
    }

    @Test
    fun aBoltedLayoutReachesTheDesignWithItsHoles() {
        val section = ipe300()
        val connection = steelBoltedConnection("20", "4", BoltPattern.DOUBLE_ROW, BoltGrade.GRADE_8_8)!!
        assertTrue(connection.type is ConnectionType.Bolted)

        val design = AISCSteelDesignEngine().designTensionMember(section, section.grade, 500.0, connection.type)

        // The difference from the welded branch, measured rather than argued: J4.3 is a bolted limit state, so it is a
        // number here and infinity there, and the rupture limit is formed on an area with the holes taken out of it.
        assertTrue("a bolted member has a block-shear plane", design.blockShear.isFinite())
        assertTrue(
            "rupture must be on the net area, not the gross: ${design.netRupture}",
            design.netRupture < 0.75 * section.grade.fu * section.area / 1000.0
        )
        assertEquals(minOf(design.grossYielding, design.netRupture, design.blockShear), design.designCapacity, 1e-9)
    }

    @Test
    fun aBoltedLayoutThatIsNotRecordedIsNoConnection() {
        // Every one of these is a layout that does not describe a connection, and the member is refused rather than
        // designed on a number nobody typed.
        assertNull(steelBoltedConnection("", "4", BoltPattern.DOUBLE_ROW, BoltGrade.GRADE_8_8))
        assertNull(steelBoltedConnection("20", "", BoltPattern.DOUBLE_ROW, BoltGrade.GRADE_8_8))
        assertNull(steelBoltedConnection("20", "4", null, BoltGrade.GRADE_8_8))
        assertNull(steelBoltedConnection("0", "4", BoltPattern.DOUBLE_ROW, BoltGrade.GRADE_8_8))
        assertNull(steelBoltedConnection("abc", "4", BoltPattern.DOUBLE_ROW, BoltGrade.GRADE_8_8))
    }
}
