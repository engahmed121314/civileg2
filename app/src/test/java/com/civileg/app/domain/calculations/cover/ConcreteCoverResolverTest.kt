package com.civileg.app.domain.calculations.cover

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * One test per code, each pinning a value to the row and the printed page it was read from. These are
 * the tests that make a cover number traceable: if a value moves, the row, the table or the page it
 * names has to move with it, and the test fails rather than the number changing quietly.
 */
class ConcreteCoverResolverTest {

    // ── ECP ───────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `ECP foundation in contact with water is 35 mm, Table 2-21, printed 2-32`() {
        val reinforced = EcpCover.cover(EcpEnvironment.NEAR_CONTINUOUS_WETTING)
        assertEquals(35, reinforced.millimetres)
        assertEquals("Table 2-21", reinforced.table)
        assertEquals("2-32", reinforced.printedPage)
        assertEquals("2-4-3-2-7", reinforced.clause)

        // The table prints the prestressed value in brackets beside it.
        assertEquals(45, EcpCover.cover(EcpEnvironment.NEAR_CONTINUOUS_WETTING, prestressed = true).millimetres)
    }

    @Test
    fun `ECP chloride and seawater rows carry their own tables and pages`() {
        val chloride = EcpCover.cover(EcpEnvironment.CHLORIDES_NEAR_CONTINUOUS_WETTING)
        assertEquals(50, chloride.millimetres)
        assertEquals("Table 2-22", chloride.table)
        assertEquals("2-33", chloride.printedPage)

        val seawater = EcpCover.cover(EcpEnvironment.SEAWATER_CONTINUOUSLY_SUBMERGED)
        assertEquals(50, seawater.millimetres)
        assertEquals("Table 2-23", seawater.table)
        assertEquals("2-34", seawater.printedPage)

        assertEquals(60, EcpCover.cover(EcpEnvironment.SEAWATER_TIDAL_AND_SPLASH).millimetres)
        assertEquals(40, EcpCover.cover(EcpEnvironment.WET_DRY_CYCLES).millimetres)
    }

    /**
     * The ECP tables key on environment and never on the surface the concrete was cast against, so no
     * row of that code reaches 75 mm. This is the assertion that keeps the SBC cast-against-ground
     * number from being read back into an ECP design.
     */
    @Test
    fun `no ECP row is 75 mm`() {
        for (environment in EcpEnvironment.values()) {
            assertNotEquals(environment.name, 75, EcpCover.cover(environment).millimetres)
            assertNotEquals(environment.name, 75, EcpCover.cover(environment, prestressed = true).millimetres)
        }
    }

    // ── SBC ───────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `SBC cast against ground is 75 mm, Table 20_6_1_3_1, printed 165`() {
        val cast = SbcCover.cover(
            CoverExposure.CAST_AGAINST_GROUND, CoverMember.ALL, barSizeMm = 16.0
        )
        assertEquals(75, cast.millimetres)
        assertEquals("Table 20.6.1.3.1", cast.table)
        assertEquals("165", cast.printedPage)
        assertEquals("20.6.1.3.1", cast.clause)

        // The prestressed table prints the same 75 for the same condition.
        assertEquals(
            75,
            SbcCover.cover(CoverExposure.CAST_AGAINST_GROUND, CoverMember.ALL, 16.0, prestressed = true).millimetres
        )
    }

    @Test
    fun `SBC exposed row turns on bar size at Dia 18`() {
        assertEquals(
            50,
            SbcCover.cover(
                CoverExposure.EXPOSED_TO_WEATHER_OR_IN_CONTACT_WITH_GROUND, CoverMember.ALL, barSizeMm = 18.0
            ).millimetres
        )
        assertEquals(
            40,
            SbcCover.cover(
                CoverExposure.EXPOSED_TO_WEATHER_OR_IN_CONTACT_WITH_GROUND, CoverMember.ALL, barSizeMm = 16.0
            ).millimetres
        )
    }

    @Test
    fun `SBC not-exposed rows split by member and bar size`() {
        assertEquals(
            20,
            SbcCover.cover(CoverExposure.NOT_EXPOSED, CoverMember.SLABS_JOISTS_WALLS, barSizeMm = 36.0).millimetres
        )
        assertEquals(
            40,
            SbcCover.cover(CoverExposure.NOT_EXPOSED, CoverMember.SLABS_JOISTS_WALLS, barSizeMm = 40.0).millimetres
        )
        assertEquals(
            40,
            SbcCover.cover(
                CoverExposure.NOT_EXPOSED, CoverMember.BEAMS_COLUMNS_PEDESTALS_AND_TENSION_TIES, barSizeMm = 25.0
            ).millimetres
        )
    }

    // ── ACI ──────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `ACI cast against ground is 75 mm on the page the value was read from`() {
        val cast = AciCover.cover(CoverExposure.CAST_AGAINST_GROUND, CoverMember.ALL, barSizeMm = 20.0)
        assertEquals(75, cast.millimetres)
        assertEquals("165", cast.printedPage)
        assertEquals("Table 20.6.1.3.1", cast.table)
    }
}
