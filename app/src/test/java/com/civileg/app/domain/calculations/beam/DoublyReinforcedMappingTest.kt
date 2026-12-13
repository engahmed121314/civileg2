package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DoublyReinforcedBeamResult
import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI

/**
 * The mapping's two silent failure modes, pinned by hand.
 *
 * The numbers are written here, not read off a run: a design that asks for 7.63 cm² of tension steel over
 * 4 dia 18 is 763 mm² required and 4 x PI/4 x 18² = 1017.88 mm² provided, and a design that asks for 3.39 cm²
 * of compression steel over 3 dia 18 is 339 mm² and 763.41 mm².
 */
class DoublyReinforcedMappingTest {

    private fun base() = ReinforcementResult(
        astRequired = 0.0,
        astProvided = 0.0,
        barDiameter = 16.0,
        numberOfBars = 0,
        tiesDiameter = 10.0,
        tiesSpacing = 100.0,
        isSafe = true,
        utilizationRatio = 0.0
    )

    private fun design() = DoublyReinforcedBeamResult(
        mu = 300.0,
        muMaxSingle = 250.0,
        needsCompressionSteel = true,
        k = 0.2,
        kBal = 0.16,
        r = 0.2,
        rBal = 0.16,
        asRequired = 7.63,
        asCompression = 3.39,
        asTensionFromConcrete = 5.0,
        asTensionFromCompression = 2.63,
        asMin = 1.2,
        asMax = 30.0,
        tensionBars = "4Ø18",
        compressionBars = "3Ø18",
        tensionBarCount = 4,
        tensionBarDia = 18,
        compressionBarCount = 3,
        compressionBarDia = 18,
        d = 341.0,
        dPrime = 50.0,
        na = 140.0,
        isSafe = true,
        utilizationRatio = 0.93,
        warnings = emptyList()
    )

    @Test
    fun theAreaIsConvertedFromSquareCentimetresToSquareMillimetres() {
        val face = DoublyReinforcedMapping.face(
            base = base(),
            barCount = 4,
            barDiameterMm = 18,
            areaCm2 = 7.63,
            isSafe = true,
            utilizationRatio = 0.93
        )
        // 7.63 cm² is 763 mm². Without the conversion this reads 7.63 and every comparison downstream is off by 100.
        assertEquals(763.0, face.astRequired, 1e-9)
        assertEquals(4 * PI / 4.0 * 18.0 * 18.0, face.astProvided, 1e-9)
        assertEquals(18.0, face.barDiameter, 1e-9)
        assertEquals(4, face.numberOfBars)
    }

    @Test
    fun aCantileverPutsTheTensionSteelOnTopAndTheCompressionSteelAtTheBottom() {
        val (top, bottom) = DoublyReinforcedMapping.faces(
            governing = DoublyReinforcedMapping.GoverningFace.TOP,
            tensionBase = base(),
            compressionBase = base(),
            design = design()
        )
        assertEquals(4, top.numberOfBars)
        assertEquals(18.0, top.barDiameter, 1e-9)
        assertEquals(763.0, top.astRequired, 1e-9)
        assertEquals(3, bottom.numberOfBars)
        assertEquals(339.0, bottom.astRequired, 1e-9)
    }

    @Test
    fun aSimplySupportedSpanPutsTheTensionSteelAtTheBottom() {
        val (top, bottom) = DoublyReinforcedMapping.faces(
            governing = DoublyReinforcedMapping.GoverningFace.BOTTOM,
            tensionBase = base(),
            compressionBase = base(),
            design = design()
        )
        assertEquals(3, top.numberOfBars)
        assertEquals(339.0, top.astRequired, 1e-9)
        assertEquals(4, bottom.numberOfBars)
        assertEquals(763.0, bottom.astRequired, 1e-9)
    }

    @Test
    fun theTieFieldsComeFromTheShearDesignAndAreNotTouched() {
        val withTies = base().copy(tiesDiameter = 10.0, tiesSpacing = 100.0, numLegs = 2)
        val face = DoublyReinforcedMapping.face(
            base = withTies,
            barCount = 4,
            barDiameterMm = 18,
            areaCm2 = 7.63,
            isSafe = true,
            utilizationRatio = 0.93
        )
        assertEquals(10.0, face.tiesDiameter, 1e-9)
        assertEquals(100.0, face.tiesSpacing, 1e-9)
        assertEquals(2, face.numLegs)
    }
}
