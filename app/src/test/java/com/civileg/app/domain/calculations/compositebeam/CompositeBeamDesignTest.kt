package com.civileg.app.domain.calculations.compositebeam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Golden vectors re-derived by hand from the printed AISC 360-16 Chapter I text
 * (I3.1a effective width, I3.2a phi_b = 0.90 plastic distribution, I8-1 stud
 * strength with Rg = 1.0 / Rp = 0.75 for studs welded directly to the flange),
 * with fc' = 0.8*fcu per the app-wide convention. No expected value is copied
 * from engine output.
 */
class CompositeBeamDesignTest {

    private fun input(code: CompositeDesignCode = CompositeDesignCode.AISC_LRFD): CompositeBeamInput =
        CompositeBeamInput(
            code = code,
            spanM = 8.0,
            beamSpacingM = 3.0,
            slabThicknessMm = 120.0,
            steelBeamDepthMm = 500.0,
            steelBeamAreaMm2 = 8000.0,
            steelBeamInertiaMm4 = 400_000_000.0,
            steelYieldStrengthMPa = 345.0,
            concreteStrengthMPa = 30.0,
            steelFlangeWidthMm = 200.0,
            shearStudDiameterMm = 19.0,
            shearStudHeightMm = 100.0,
            shearStudUltimateStrengthMPa = 450.0,
            studsPerRow = 2,
            liveLoadKPa = 5.0,
            superimposedDeadLoadKPa = 2.0,
            steelSelfWeightKNPerM = 0.6,
            deflectionLimitRatio = 360.0
        )

    @Test
    fun effectiveWidthIsSpanQuarterOrSpacingOnly() {
        // I3.1a: min(L/4, s) = min(2000, 3000); no slab-thickness term.
        assertEquals(2000.0, CompositeBeamDesign.effectiveWidthMm(input()), 1e-9)
        assertEquals(500.0, CompositeBeamDesign.effectiveWidthMm(input().copy(beamSpacingM = 0.5)), 1e-9)
        // Flange width and slab thickness play no role in I3.1a.
        assertEquals(
            2000.0,
            CompositeBeamDesign.effectiveWidthMm(input().copy(steelFlangeWidthMm = 400.0, slabThicknessMm = 200.0)),
            1e-9
        )
    }

    @Test
    fun concreteDesignStrengthUsesCylinderFromCube() {
        // fc' = 0.8*30 = 24; plastic block stress 0.85*fc' = 20.4 MPa.
        assertEquals(20.4, CompositeBeamDesign.concreteDesignStrengthMPa(input()), 1e-9)
        assertEquals(24.0, CompositeBeamDesign.cylinderStrengthMPa(input()), 1e-9)
    }

    @Test
    fun concreteModulusUsesCylinderStrength() {
        // 4700*sqrt(24) for normal-weight concrete.
        assertEquals(4700.0 * kotlin.math.sqrt(24.0), CompositeBeamDesign.concreteModulusMPa(input()), 1e-9)
    }

    @Test
    fun shearStudCapacityMatchesEqI8_1WithRgRp() {
        // Asa = pi*19^2/4 = 283.529 mm2; Ec = 23025.2 MPa.
        // concrete: 0.5*283.529*sqrt(24*23025.2) = 105.38 kN
        // steel:    Rg*Rp*Asa*Fu = 1.0*0.75*283.529*450 = 95.69 kN  <- governs
        assertEquals(95.6909, CompositeBeamDesign.shearStudCapacityKN(input()), 0.001)
    }

    @Test
    fun fullShearConnectionForceIsMinimumOfSteelAndConcrete() {
        // min(8000*345/1000, 20.4*2000*120/1000) = min(2760, 4896)
        assertEquals(2760.0, CompositeBeamDesign.fullShearConnectionForceKN(input()), 1e-9)
    }

    @Test
    fun designProducesCapacityAndUtilization() {
        val result = CompositeBeamDesign.design(input())
        assertNotNull(result)
        // a = 2760e3/(20.4*2000) = 67.647 mm; Mn = 2760*(250+120-33.82)/1000 = 927.85;
        // phiMn = 0.9*Mn = 835.06; Mu = 42.288*8^2/8 = 338.30; util = 0.4051.
        assertEquals(67.6471, result.compressionBlockDepthMm, 1e-3)
        assertEquals(835.0624, result.flexuralCapacityKNm, 1e-3)
        assertEquals(338.304, result.designMomentKNm, 1e-6)
        assertEquals(0.405124, result.momentUtilization, 1e-5)
        assertTrue(result.flexureOk)
        assertTrue(result.deflectionOk)
    }

    @Test
    fun fullConnectionRequiredStudsAndRows() {
        val result = CompositeBeamDesign.design(input())
        // ceil(2760 / 95.6909) = 29; rows = ceil(29/2) = 15
        assertEquals(29, result.requiredStuds)
        assertEquals(15, result.requiredStudRows)
        assertEquals(result.requiredStuds, result.providedStuds)
    }

    @Test
    fun partialConnectionReducesForceAndStuds() {
        val full = CompositeBeamDesign.design(input())
        val partial = CompositeBeamDesign.design(
            input().copy(partialShearConnectionRatio = 0.5)
        )
        assertEquals(full.fullShearConnectionForceKN / 2.0, partial.designShearConnectionForceKN, 1e-9)
        // ceil(1380 / 95.6909) = 15
        assertEquals(15, partial.requiredStuds)
        assertTrue(partial.flexuralCapacityKNm < full.flexuralCapacityKNm)
        assertTrue(partial.notes.any { it.contains("Partial shear connection") })
    }

    @Test
    fun nonPositivePartialConnectionRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            input().copy(partialShearConnectionRatio = 0.0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            input().copy(partialShearConnectionRatio = 1.2)
        }
    }

    @Test
    fun invalidSpanRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            input().copy(spanM = 0.0)
        }
    }

    @Test
    fun invalidStudsPerRowRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            input().copy(studsPerRow = 0)
        }
    }

    @Test
    fun designMomentMatchesSimplySupportedFormula() {
        val base = input()
        val expected = CompositeBeamDesign.factoredLoadKNPerM(base) * 64.0 / 8.0
        assertEquals(expected, CompositeBeamDesign.designMomentKNm(base), 1e-9)
        // dead = 24*0.12*3 + 2*3 + 0.6 = 15.24; live = 15; wu = 1.2*15.24 + 1.6*15 = 42.288
        assertEquals(338.304, CompositeBeamDesign.designMomentKNm(base), 1e-6)
        assertEquals(338.304, CompositeBeamDesign.design(base).designMomentKNm, 1e-6)
    }

    @Test
    fun ecpLoadOptionFactorsDeadHigherThanLrfd() {
        val lrfdMoment = CompositeBeamDesign.design(input()).designMomentKNm
        val ecpLoadsMoment = CompositeBeamDesign.design(input(CompositeDesignCode.AISC_ECP_LOADS)).designMomentKNm
        // wu = 1.4*15.24 + 1.6*15 = 45.336 -> M = 362.688 > 338.304
        assertEquals(362.688, ecpLoadsMoment, 1e-6)
        assertTrue(ecpLoadsMoment > lrfdMoment)
        // Member strength is unchanged between the two options (AISC Chapter I in both).
        assertEquals(
            CompositeBeamDesign.design(input()).flexuralCapacityKNm,
            CompositeBeamDesign.design(input(CompositeDesignCode.AISC_ECP_LOADS)).flexuralCapacityKNm,
            1e-9
        )
    }

    @Test
    fun deflectionWithinLimitForTypicalBeam() {
        val result = CompositeBeamDesign.design(input())
        // Itr = 1.0211e9 mm4; delta = 5*30.24*8000^4/(384*210000*Itr) = 7.52 mm < 22.22 mm
        assertEquals(7.521, result.deflectionMm, 0.001)
        assertEquals(22.2222, result.deflectionLimitMm, 1e-3)
        assertTrue(result.deflectionOk)
    }

    @Test
    fun deflectionIncreasesWithSpan() {
        val short = CompositeBeamDesign.design(input())
        val long = CompositeBeamDesign.design(input().copy(spanM = 12.0))
        assertTrue(long.deflectionMm > short.deflectionMm)
    }

    @Test
    fun longSpanFailsDeflection() {
        val result = CompositeBeamDesign.design(input().copy(spanM = 20.0))
        assertFalse(result.deflectionOk)
        assertTrue(result.warnings.any { it.contains("deflection") })
    }

    @Test
    fun transformedInertiaExceedsSteelInertia() {
        val base = input()
        val result = CompositeBeamDesign.design(base)
        assertTrue(result.transformedInertiaMm4 > base.steelBeamInertiaMm4)
        assertEquals(210000.0 / (4700.0 * kotlin.math.sqrt(24.0)), result.modularRatio, 1e-6)
        assertTrue(result.concreteModulusMPa > 0.0)
    }

    @Test
    fun providedStudsBelowRequiredFlagged() {
        val result = CompositeBeamDesign.design(input().copy(providedStuds = 5))
        assertFalse(result.shearConnectionOk)
        assertTrue(result.warnings.any { it.contains("fewer") })
    }

    @Test
    fun shallowStudTriggersHeightWarning() {
        val result = CompositeBeamDesign.design(input().copy(shearStudHeightMm = 50.0))
        assertTrue(result.warnings.any { it.contains("4 stud diameters") && it.contains("AISC 360-16 I8.2") })
    }

    @Test
    fun steelGovernsWarningWhenSteelForceExceedsConcrete() {
        val result = CompositeBeamDesign.design(input().copy(steelBeamAreaMm2 = 20000.0))
        assertTrue(result.warnings.any { it.contains("neutral axis") })
    }

    @Test
    fun excessiveLoadFailsFlexure() {
        val result = CompositeBeamDesign.design(
            input().copy(liveLoadKPa = 50.0, superimposedDeadLoadKPa = 20.0)
        )
        assertFalse(result.flexureOk)
        assertTrue(result.momentUtilization > 1.0)
        assertTrue(result.warnings.any { it.contains("Flexural demand") })
    }

    @Test
    fun partialConnectionNoteAndWarningsOnlyWhenNeeded() {
        val full = CompositeBeamDesign.design(input())
        assertFalse(full.notes.any { it.contains("Partial shear connection") })
        assertTrue(full.warnings.isEmpty())
    }
}
