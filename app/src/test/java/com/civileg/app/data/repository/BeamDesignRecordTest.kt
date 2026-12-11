package com.civileg.app.data.repository

import com.civileg.app.db.BeamDao
import com.civileg.app.db.ColumnDao
import com.civileg.app.db.Design
import com.civileg.app.db.DesignDao
import com.civileg.app.db.FootingDao
import com.civileg.app.db.InventoryDao
import com.civileg.app.db.RetainingWallDao
import com.civileg.app.db.SlabDao
import com.civileg.app.db.StairDao
import com.civileg.app.db.TankDao
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.BoqCategory
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.usecases.CalculateElementBoq
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A saved beam reopens with the stirrups it was designed with. The saved record is the only thing the quantities page
 * sees, so the zone has to be in it: with no zone the page priced one spacing over the span, and a three-zone beam came
 * back with fewer stirrups and a lighter total than the card had shown.
 */
@RunWith(RobolectricTestRunner::class) // org.json is a throwing stub on the plain JVM unit-test classpath
@Config(sdk = [34])
class BeamDesignRecordTest {

    private val saved = slot<Design>()

    private fun save(result: CalculatorEngine.BeamResult): Design {
        val designDao = mockk<DesignDao>(relaxed = true)
        coEvery { designDao.insertDesign(capture(saved)) } returns 1L
        val repository = DesignRepositoryImpl(
            designDao = designDao,
            footingDao = mockk<FootingDao>(relaxed = true),
            columnDao = mockk<ColumnDao>(relaxed = true),
            slabDao = mockk<SlabDao>(relaxed = true),
            beamDao = mockk<BeamDao>(relaxed = true),
            stairDao = mockk<StairDao>(relaxed = true),
            retainingWallDao = mockk<RetainingWallDao>(relaxed = true),
            tankDao = mockk<TankDao>(relaxed = true),
            inventoryDao = mockk<InventoryDao>(relaxed = true)
        )
        runBlocking { repository.saveBeamDesign(1L, "B1", result, "ECP") }
        return saved.captured
    }

    /**
     * The cantilever the zone test uses: 250x600 over 3 m with 40/25, 288 kN at the fixed end, 144 mm of spacing needed
     * there, the cap taking over about 632 mm out. A cantilever because its bent-up bars do not apply, so the record's
     * four marks and the card's four marks are the same bars and the totals can be compared exactly.
     */
    private fun threeZoneBeam(): CalculatorEngine.BeamResult =
        CalculatorEngine(mockk(relaxed = true)).designBeam(
            width = 250.0, height = 600.0, span = 3.0, fcu = 30.0, fy = 420.0,
            deadLoad = 40.0, liveLoad = 25.0, preferredDiameter = 16, code = DesignCode.ECP,
            supportType = CalculatorEngine.SupportType.CANTILEVER
        )

    @Test
    fun `a saved beam carries the zone and the two spacings`() {
        val r = threeZoneBeam()
        assertEquals(3, r.stirrups.zones.size)
        val input = JSONObject(save(r).inputData)
        assertEquals(r.stirrups.condensationZoneLength, input.getDouble("supportZoneMm"), 1e-9)
        assertEquals(r.stirrups.spacingAtSupport, input.getDouble("supportSpacingMm"), 1e-9)
        assertEquals(r.stirrups.spacingAtMidspan, input.getDouble("midSpacingMm"), 1e-9)
        assertEquals(r.span, input.getDouble("span"), 1e-9)
        assertEquals(r.stirrups.numLegs, input.getInt("stirrupLegs"))
    }

    @Test
    fun `the reopened record prices the steel the card showed`() {
        val r = threeZoneBeam()
        val input = JSONObject(save(r).inputData)
        // Read back the way the quantities page reads a saved record (BOQViewModel.calculateFromDetailedInput).
        val items = CalculateElementBoq().calculateBeamBoq(
            width = input.getDouble("width"),
            depth = input.getDouble("depth"),
            span = input.getDouble("span"),
            bottomDiaMm = input.getDouble("mainDia"),
            bottomCount = input.getInt("mainBars"),
            topDiaMm = input.getDouble("topDia"),
            topCount = input.getInt("topBars"),
            stirrupDiaMm = input.getDouble("stirrupDia"),
            stirrupLegs = input.getInt("stirrupLegs"),
            stirrupSpacingMm = input.getDouble("stirrupSpacing"),
            prices = MaterialPrices(),
            supportSpacingMm = input.getDouble("supportSpacingMm"),
            midSpacingMm = input.getDouble("midSpacingMm"),
            supportZoneMm = input.getDouble("supportZoneMm")
        )
        val tons = items.filter { it.category == BoqCategory.REINFORCEMENT }.sumOf { it.quantity }
        assertEquals(r.steelWeight * 1.10 / 1000.0, tons, 1e-9)
    }
}
