package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The cover a design was read at reaches its moment capacity.
 *
 * The capacity is formed on h_eff = section less cover less ties, and the deduction used to be a literal 50 mm that
 * stood for a cover of 40 plus ties of about 10. The cover the design reads from Table 4-13 never arrived: a column at
 * 20 mm of cover and the same column at 60 mm returned the identical number, to the last digit. The deduction now
 * comes from the design - the cover this column was given, floored by Table 4-13's footnote at the largest bar, plus
 * the ties it places - so two designs that differ only in exposure differ in capacity, and each one equals Eq 4-1 and
 * 4-2 at its own depth.
 *
 * The expected value is formed here from the same equations the engine applies, at the depth the design reports, so
 * the case fails if either side moves. The default design (no exposure entered) still deducts 50 mm, because its
 * cover is the engine constant of 40 and its ties are 10.
 */
class EcpAdvancedColumnCoverReachesCapacityTest {

    private val fcu = 30.0
    private val fy = 420.0
    private val b = 400.0
    private val h = 500.0

    private fun engineFor(cover: EcpColumnInputs?) = ECPAdvancedColumn(cover)

    private fun design(cover: EcpColumnInputs?) = engineFor(cover).designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(b, h),
        fcu = fcu, fy = fy, axialLoad = 1500.0, momentX = 60.0, momentY = 0.0,
        unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        braced = true
    )

    /**
     * Eq 4-1 and 4-2 at the depth the design used: section, less cover floored at the bar, less ties, less half the bar.
     *
     * The half bar is the bar centroid. It was missing here, and that is why these two cases drifted: the test formed
     * d' = cover + ties while the engine forms d' = cover + ties + bar/2, so the two agreed only while the engine put
     * the steel at the tie face. With the steel at its centroid the engine's d is smaller and its capacity is less,
     * and a test that hardcodes a capacity beside a depth it derived separately cannot see that - it just fails.
     */
    private fun capacityAt(result: AdvancedColumnResult, coverMm: Double): Double {
        val asProvided = result.reinforcementResult.astProvided
        val cover = maxOf(coverMm, result.reinforcementResult.barDiameter)
        val dPrime = cover + result.reinforcementResult.tiesDiameter + result.reinforcementResult.barDiameter / 2.0
        val d = h - dPrime
        val fs = EcpColumnRules.columnFy(fy) / 1.15
        val a = asProvided * fs / (0.67 * fcu / ECP2025Flexure.GAMMA_C * b)
        val z = minOf(0.95 * d, d - a / 2.0)
        return asProvided * fs * z / 1e6
    }

    @Test
    fun `the capacity is formed at the cover the design was read at`() {
        val dryEngine = engineFor(EcpColumnInputs(EcpExposureClass.FIRST, fcu, EcpDurabilityRow.CARBONATION_VERY_DRY))
        val wetEngine = engineFor(EcpColumnInputs(EcpExposureClass.FIRST, fcu, EcpDurabilityRow.SEA_WATER_TIDAL))
        val dry = design(EcpColumnInputs(EcpExposureClass.FIRST, fcu, EcpDurabilityRow.CARBONATION_VERY_DRY))
        val wet = design(EcpColumnInputs(EcpExposureClass.FIRST, fcu, EcpDurabilityRow.SEA_WATER_TIDAL))
        assertTrue("the two designs read different covers: ${dryEngine.coverMm} against ${wetEngine.coverMm}",
            dryEngine.coverMm != wetEngine.coverMm)
        assertEquals("the dry column's capacity is Eq 4-1 at its own depth",
            capacityAt(dry, dryEngine.coverMm), dry.momentCapacityX, 1e-6)
        assertEquals("the wet column's capacity is Eq 4-1 at its own depth",
            capacityAt(wet, wetEngine.coverMm), wet.momentCapacityX, 1e-6)
        assertTrue(
            "the smaller cover carries the larger capacity: ${dry.momentCapacityX} against ${wet.momentCapacityX}",
            dry.momentCapacityX > wet.momentCapacityX + 1e-6
        )
    }

    @Test
    fun `a design that entered no exposure deducts the cover constant and its ties, as before`() {
        val plain = design(null)
        assertEquals("no exposure entered reads the engine cover", 40.0, engineFor(null).coverMm, 0.0)
        assertEquals("and its capacity is Eq 4-1 at that depth",
            capacityAt(plain, engineFor(null).coverMm), plain.momentCapacityX, 1e-6)
    }
}
