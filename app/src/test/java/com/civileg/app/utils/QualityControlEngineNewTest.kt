// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [QualityControlEngineNew] — the 15 additional civil
 * engineering discipline QC engines (Earthworks … Fire Protection).
 */
class QualityControlEngineNewTest {

    // ==================================================================
    // EARTHWORKS
    // ==================================================================
    @Test
    fun earthworksQc_compliantBackfill_passes() {
        val outcome = QualityControlEngineNew.earthworksQc(
            excavationDepth = 3.0, excavationLength = 20.0, excavationWidth = 10.0,
            slopeAngle = 45.0, soilType = "SAND", groundwaterLevel = 5.0,
            backfillType = "Compacted Sand", compactionMethod = "Vibratory",
            layerThickness = 250.0, fieldDensity = 20.0, maxDryDensity = 20.0,
            optimumMoisture = 12.0, fieldMoisture = 12.0
        )
        assertTrue(outcome.passed)
        assertEquals(8, outcome.checks.size)
        assertEquals(1.0, outcome.utilizationRatio, 1e-9)
    }

    @Test
    fun earthworksQc_unsafeSlope_fails() {
        val outcome = QualityControlEngineNew.earthworksQc(
            excavationDepth = 3.0, excavationLength = 20.0, excavationWidth = 10.0,
            slopeAngle = 20.0, soilType = "SAND", groundwaterLevel = 5.0,
            backfillType = "Sand", compactionMethod = "Vibratory",
            layerThickness = 250.0, fieldDensity = 20.0, maxDryDensity = 20.0,
            optimumMoisture = 12.0, fieldMoisture = 12.0
        )
        assertFalse(outcome.passed)
        assertFalse(outcome.checks[1].passed)
    }

    // ==================================================================
    // PILING
    // ==================================================================
    @Test
    fun pilingQc_adequateCapacity_passes() {
        val outcome = QualityControlEngineNew.pilingQc(
            pileType = "BORED", pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 9,
            pileSpacing = 1.8, axialLoad = 400.0, lateralLoad = 80.0, momentLoad = 150.0,
            cu = 75.0, phi = 30.0, gammaSoil = 18.0, waterTableDepth = 3.0,
            safetyFactor = 2.5, pileGroupPattern = "3x3", scourDepth = 0.5,
            capConcreteCover = 75.0, columnWidth = 600.0, columnLength = 600.0
        )
        assertTrue(outcome.passed)
        assertEquals(11, outcome.checks.size)
    }

    /**
     * QC-LAT-1: the axial rows compared a single-pile capacity against the TOTAL axial load, so 1000 kN
     * total on 9 piles failed against a 728.749 kN single-pile allowable even though each pile carried
     * 1000 / 9 = 111.111 kN. The rows are per pile now. Ultimate per pile at cu 75, d 0.6 m, L 15 m,
     * gamma 18, water table 3 m, phi 30: undrained 1272.345 + 190.852 = 1463.197 kN, drained
     * 1029.591 + 792.282 = 1821.873 kN, so the drained governs at 1821.873 and the allowable per pile is
     * 1821.873 / 2.5 = 728.749 kN.
     * The failing case therefore has to be a real overload: 9000 kN total is 1000 kN per pile, above
     * 728.749, and 1821.873 < 1000 x 2.5 also fails the ultimate row. The old 1000 kN input is now a pass,
     * pinned in pilingQc_axialRowsArePerPile.
     */
    @Test
    fun pilingQc_overloadedPile_fails() {
        val outcome = QualityControlEngineNew.pilingQc(
            pileType = "BORED", pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 9,
            pileSpacing = 1.8, axialLoad = 9000.0, lateralLoad = 80.0, momentLoad = 150.0,
            cu = 75.0, phi = 30.0, gammaSoil = 18.0, waterTableDepth = 3.0,
            safetyFactor = 2.5, pileGroupPattern = "3x3", scourDepth = 0.5,
            capConcreteCover = 75.0, columnWidth = 600.0, columnLength = 600.0
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // RETAINING WALLS
    // ==================================================================
    @Test
    fun retainingWallQc_stableWall_passes() {
        val outcome = QualityControlEngineNew.retainingWallQc(
            wallHeight = 5.0, wallThickness = 300.0, soilType = "SAND",
            backfillUnitWeight = 18.0, backfillFrictionAngle = 30.0, backfillCohesion = 0.0,
            surchargeLoad = 10.0, groundwaterLevel = 3.0, foundationDepth = 1.5,
            foundationWidth = 4.0, foundationSoilBearing = 200.0,
            concreteStrength = 30.0, steelGrade = 400.0, seismicCoefficient = 0.1
        )
        assertTrue(outcome.passed)
        assertEquals(10, outcome.checks.size)
    }

    @Test
    fun retainingWallQc_thinWallOverturns_fails() {
        val outcome = QualityControlEngineNew.retainingWallQc(
            wallHeight = 5.0, wallThickness = 100.0, soilType = "SAND",
            backfillUnitWeight = 18.0, backfillFrictionAngle = 30.0, backfillCohesion = 0.0,
            surchargeLoad = 10.0, groundwaterLevel = 3.0, foundationDepth = 1.5,
            foundationWidth = 1.5, foundationSoilBearing = 200.0,
            concreteStrength = 30.0, steelGrade = 400.0, seismicCoefficient = 0.1
        )
        assertFalse(outcome.passed)
        assertFalse(outcome.checks[0].passed)
    }

    @Test
    fun retainingWallQc_lowConcreteStrength_fails() {
        val outcome = QualityControlEngineNew.retainingWallQc(
            wallHeight = 5.0, wallThickness = 300.0, soilType = "SAND",
            backfillUnitWeight = 18.0, backfillFrictionAngle = 30.0, backfillCohesion = 0.0,
            surchargeLoad = 10.0, groundwaterLevel = 3.0, foundationDepth = 1.5,
            foundationWidth = 4.0, foundationSoilBearing = 200.0,
            concreteStrength = 20.0, steelGrade = 400.0, seismicCoefficient = 0.1
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // WATERPROOFING
    // ==================================================================
    @Test
    fun waterproofingQc_compliantSystem_passes() {
        val outcome = QualityControlEngineNew.waterproofingQc(
            waterproofingType = "Bituminous Membrane", membraneThickness = 2.0,
            coatingThickness = 1.5, adhesionStrength = 0.6, overlapWidth = 100.0,
            leakTestResult = true, cornerDetails = true, drainageLayer = true,
            protectionLayer = true, substrateCondition = "Dry",
            applicationTemperature = 25.0, curingTime = 24.0
        )
        assertTrue(outcome.passed)
        assertEquals(11, outcome.checks.size)
    }

    @Test
    fun waterproofingQc_leakTestFailure_fails() {
        val outcome = QualityControlEngineNew.waterproofingQc(
            waterproofingType = "Membrane", membraneThickness = 2.0,
            coatingThickness = 1.5, adhesionStrength = 0.6, overlapWidth = 100.0,
            leakTestResult = false, cornerDetails = true, drainageLayer = true,
            protectionLayer = true, substrateCondition = "Dry",
            applicationTemperature = 25.0, curingTime = 24.0
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // MASONRY
    // ==================================================================
    @Test
    fun masonryQc_withinTolerances_passes() {
        val outcome = QualityControlEngineNew.masonryQc(
            masonryType = "Block", blockDimensions = "200x200x400", mortarType = "M10",
            mortarStrength = 10.0, wallThickness = 200.0, plasterThickness = 15.0,
            plasterType = "Cement", surfaceFlatness = 2.0, verticality = 3.0,
            adhesionStrength = 0.4, curingMethod = "Wet", jointThickness = 10.0
        )
        assertTrue(outcome.passed)
        assertEquals(11, outcome.checks.size)
    }

    @Test
    fun masonryQc_excessiveFlatnessDeviation_fails() {
        val outcome = QualityControlEngineNew.masonryQc(
            masonryType = "Block", blockDimensions = "200x200x400", mortarType = "M10",
            mortarStrength = 10.0, wallThickness = 200.0, plasterThickness = 15.0,
            plasterType = "Cement", surfaceFlatness = 5.0, verticality = 3.0,
            adhesionStrength = 0.4, curingMethod = "Wet", jointThickness = 10.0
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // FLOORING
    // ==================================================================
    @Test
    fun flooringQc_withinTolerances_passes() {
        val outcome = QualityControlEngineNew.flooringQc(
            flooringType = "Granite", slabThickness = 150.0, surfaceFlatness = 2.0,
            compressiveStrength = 30.0, tensileStrength = 3.0, jointSpacing = 5.0,
            jointWidth = 6.0, finishType = "Polished", curingMethod = "Wet", levelness = 5.0
        )
        assertTrue(outcome.passed)
        assertEquals(9, outcome.checks.size)
    }

    @Test
    fun flooringQc_poorLevelness_fails() {
        val outcome = QualityControlEngineNew.flooringQc(
            flooringType = "Granite", slabThickness = 150.0, surfaceFlatness = 2.0,
            compressiveStrength = 30.0, tensileStrength = 3.0, jointSpacing = 5.0,
            jointWidth = 6.0, finishType = "Polished", curingMethod = "Wet", levelness = 15.0
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // PRECAST
    // ==================================================================
    @Test
    fun precastQc_soundElement_passes() {
        val outcome = QualityControlEngineNew.precastQc(
            elementType = "Beam", elementDimensions = "300x600x6000", concreteStrength = 40.0,
            steelGrade = 400.0, coverThickness = 40.0, surfaceFinish = "Fair",
            liftingAnchors = true, connectionDetails = "Bolted", transportDamage = false,
            erectionTolerance = 5.0, groutStrength = 50.0
        )
        assertTrue(outcome.passed)
        assertEquals(10, outcome.checks.size)
    }

    @Test
    fun precastQc_transportDamage_fails() {
        val outcome = QualityControlEngineNew.precastQc(
            elementType = "Beam", elementDimensions = "300x600x6000", concreteStrength = 40.0,
            steelGrade = 400.0, coverThickness = 40.0, surfaceFinish = "Fair",
            liftingAnchors = true, connectionDetails = "Bolted", transportDamage = true,
            erectionTolerance = 5.0, groutStrength = 50.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun precastQc_lowConcreteStrength_fails() {
        val outcome = QualityControlEngineNew.precastQc(
            elementType = "Beam", elementDimensions = "300x600x6000", concreteStrength = 20.0,
            steelGrade = 400.0, coverThickness = 40.0, surfaceFinish = "Fair",
            liftingAnchors = true, connectionDetails = "Bolted", transportDamage = false,
            erectionTolerance = 5.0, groutStrength = 50.0
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // POST-TENSION
    // ==================================================================
    @Test
    fun postTensionQc_withinElongationTolerance_passes() {
        val outcome = QualityControlEngineNew.postTensionQc(
            tendonType = "7-wire strand", tendonDiameter = 15.2, jackingForce = 200.0,
            elongation = 180.0, expectedElongation = 180.0, groutStrength = 35.0,
            groutFlow = 20.0, anchorageType = "Wedge", ductMaterial = "HDPE",
            corrosionProtection = "Galvanized", stressLoss = 15.0,
            frictionCoefficient = 0.20, wobbleCoefficient = 0.002
        )
        assertTrue(outcome.passed)
        assertEquals(10, outcome.checks.size)
    }

    @Test
    fun postTensionQc_excessElongationDeviation_fails() {
        val outcome = QualityControlEngineNew.postTensionQc(
            tendonType = "7-wire strand", tendonDiameter = 15.2, jackingForce = 200.0,
            elongation = 210.0, expectedElongation = 180.0, groutStrength = 35.0,
            groutFlow = 20.0, anchorageType = "Wedge", ductMaterial = "HDPE",
            corrosionProtection = "Galvanized", stressLoss = 15.0,
            frictionCoefficient = 0.20, wobbleCoefficient = 0.002
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun postTensionQc_jackingForceAboveLimit_fails() {
        val outcome = QualityControlEngineNew.postTensionQc(
            tendonType = "7-wire strand", tendonDiameter = 15.2, jackingForce = 1500.0,
            elongation = 180.0, expectedElongation = 180.0, groutStrength = 35.0,
            groutFlow = 20.0, anchorageType = "Wedge", ductMaterial = "HDPE",
            corrosionProtection = "Galvanized", stressLoss = 15.0,
            frictionCoefficient = 0.20, wobbleCoefficient = 0.002
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // GROUTING
    // ==================================================================
    @Test
    fun groutingQc_compliantGrout_passes() {
        val outcome = QualityControlEngineNew.groutingQc(
            groutType = "Cementitious", flowTime = 20.0, shrinkage = 0.05,
            compressiveStrength = 40.0, viscosity = 500.0, gelTime = 10.0,
            bondStrength = 2.0, injectionPressure = 0.35, injectionVolume = 100.0,
            curingTime = 7.0, substrateCondition = "Clean"
        )
        assertTrue(outcome.passed)
        assertEquals(10, outcome.checks.size)
    }

    @Test
    fun groutingQc_lowFlowTime_fails() {
        val outcome = QualityControlEngineNew.groutingQc(
            groutType = "Cementitious", flowTime = 5.0, shrinkage = 0.05,
            compressiveStrength = 40.0, viscosity = 500.0, gelTime = 10.0,
            bondStrength = 2.0, injectionPressure = 0.35, injectionVolume = 100.0,
            curingTime = 7.0, substrateCondition = "Clean"
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // SOIL IMPROVEMENT
    // ==================================================================
    @Test
    fun soilImprovementQc_successfulTreatment_passes() {
        val outcome = QualityControlEngineNew.soilImprovementQc(
            improvementType = "Stone Columns", improvementDepth = 8.0,
            improvementDiameter = 0.8, spacing = 2.0, preImprovementBearing = 80.0,
            postImprovementBearing = 160.0, preImprovementSPT = 8, postImprovementSPT = 18,
            settlementBefore = 50.0, settlementAfter = 20.0,
            improvementMaterial = "Crushed Stone", qualityControlTest = "Plate Load"
        )
        assertTrue(outcome.passed)
        assertEquals(10, outcome.checks.size)
    }

    @Test
    fun soilImprovementQc_excessSettlement_fails() {
        val outcome = QualityControlEngineNew.soilImprovementQc(
            improvementType = "Stone Columns", improvementDepth = 8.0,
            improvementDiameter = 0.8, spacing = 2.0, preImprovementBearing = 80.0,
            postImprovementBearing = 160.0, preImprovementSPT = 8, postImprovementSPT = 18,
            settlementBefore = 50.0, settlementAfter = 40.0,
            improvementMaterial = "Crushed Stone", qualityControlTest = "Plate Load"
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // WATER TANKS
    // ==================================================================
    @Test
    fun waterTanksQc_tightTank_passes() {
        val outcome = QualityControlEngineNew.waterTanksQc(
            tankType = "Rectangular", tankCapacity = 500.0, tankDimensions = "20x10x3",
            concreteStrength = 30.0, steelGrade = 400.0, wallThickness = 250.0,
            floorThickness = 200.0, roofThickness = 150.0, waterproofingType = "Crystalline",
            leakTestResult = true, hydrostaticTest = true, valveType = "Gate",
            drainageSystem = true
        )
        assertTrue(outcome.passed)
        assertEquals(11, outcome.checks.size)
    }

    @Test
    fun waterTanksQc_hydrostaticTestFailure_fails() {
        val outcome = QualityControlEngineNew.waterTanksQc(
            tankType = "Rectangular", tankCapacity = 500.0, tankDimensions = "20x10x3",
            concreteStrength = 30.0, steelGrade = 400.0, wallThickness = 250.0,
            floorThickness = 200.0, roofThickness = 150.0, waterproofingType = "Crystalline",
            leakTestResult = true, hydrostaticTest = false, valveType = "Gate",
            drainageSystem = true
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun waterTanksQc_thinWall_fails() {
        val outcome = QualityControlEngineNew.waterTanksQc(
            tankType = "Rectangular", tankCapacity = 500.0, tankDimensions = "20x10x3",
            concreteStrength = 30.0, steelGrade = 400.0, wallThickness = 150.0,
            floorThickness = 200.0, roofThickness = 150.0, waterproofingType = "Crystalline",
            leakTestResult = true, hydrostaticTest = true, valveType = "Gate",
            drainageSystem = true
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // DRAINAGE
    // ==================================================================
    @Test
    fun drainageQc_adequateSlope_passes() {
        val outcome = QualityControlEngineNew.drainageQc(
            pipeMaterial = "RCP", pipeDiameter = 600.0, pipeLength = 100.0, slope = 1.5,
            jointType = "Rubber Gasket", leakTestResult = true, manholeSpacing = 40.0,
            manholeDepth = 3.0, flowRate = 150.0, invertLevel = 0.0, backfillCompaction = 96.0
        )
        assertTrue(outcome.passed)
        assertEquals(10, outcome.checks.size)
    }

    @Test
    fun drainageQc_insufficientSlope_fails() {
        val outcome = QualityControlEngineNew.drainageQc(
            pipeMaterial = "RCP", pipeDiameter = 600.0, pipeLength = 100.0, slope = 0.5,
            jointType = "Rubber Gasket", leakTestResult = true, manholeSpacing = 40.0,
            manholeDepth = 3.0, flowRate = 150.0, invertLevel = 0.0, backfillCompaction = 96.0
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // PAINTING
    // ==================================================================
    @Test
    fun paintingQc_compliantCoating_passes() {
        val outcome = QualityControlEngineNew.paintingQc(
            paintType = "Epoxy", dft = 150.0, adhesionStrength = 2.0, colorUniformity = true,
            surfacePreparation = "SSPC-SP6", numberOfCoats = 2, coatingThickness = 0.15,
            fireRating = "None", curingTime = 24.0, ambientTemperature = 25.0, humidity = 60.0
        )
        assertTrue(outcome.passed)
        assertEquals(10, outcome.checks.size)
    }

    @Test
    fun paintingQc_lowAdhesion_fails() {
        val outcome = QualityControlEngineNew.paintingQc(
            paintType = "Epoxy", dft = 150.0, adhesionStrength = 1.0, colorUniformity = true,
            surfacePreparation = "SSPC-SP6", numberOfCoats = 2, coatingThickness = 0.15,
            fireRating = "None", curingTime = 24.0, ambientTemperature = 25.0, humidity = 60.0
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // SITE WORKS
    // ==================================================================
    @Test
    fun siteWorksQc_completeInstallations_passes() {
        val outcome = QualityControlEngineNew.siteWorksQc(
            gradingLevel = 100.0, slope = 0.5, fenceType = "Chain Link", gateType = "Swing",
            lightingType = "LED", landscapingType = "Grass", pavementType = "Interlock",
            drainageSystem = true, safetySigns = true, fireExtinguishers = true, firstAidKit = true
        )
        assertTrue(outcome.passed)
        assertEquals(11, outcome.checks.size)
    }

    @Test
    fun siteWorksQc_missingSafetySigns_fails() {
        val outcome = QualityControlEngineNew.siteWorksQc(
            gradingLevel = 100.0, slope = 0.5, fenceType = "Chain Link", gateType = "Swing",
            lightingType = "LED", landscapingType = "Grass", pavementType = "Interlock",
            drainageSystem = true, safetySigns = false, fireExtinguishers = true, firstAidKit = true
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun siteWorksQc_missingFence_fails() {
        val outcome = QualityControlEngineNew.siteWorksQc(
            gradingLevel = 100.0, slope = 0.5, fenceType = "None", gateType = "Swing",
            lightingType = "LED", landscapingType = "Grass", pavementType = "Interlock",
            drainageSystem = true, safetySigns = true, fireExtinguishers = true, firstAidKit = true
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // FIRE PROTECTION
    // ==================================================================
    @Test
    fun fireProtectionQc_compliantSystem_passes() {
        val outcome = QualityControlEngineNew.fireProtectionQc(
            protectionType = "Intumescent", coatingThickness = 0.8, adhesionStrength = 1.2,
            fireRating = "2 hr", coverageArea = 500.0, applicationMethod = "Spray",
            curingTime = 24.0, ambientTemperature = 25.0, humidity = 60.0,
            surfacePreparation = "SSPC-SP6"
        )
        assertTrue(outcome.passed)
        assertEquals(9, outcome.checks.size)
    }

    @Test
    fun fireProtectionQc_extremeTemperature_fails() {
        val outcome = QualityControlEngineNew.fireProtectionQc(
            protectionType = "Intumescent", coatingThickness = 0.8, adhesionStrength = 1.2,
            fireRating = "2 hr", coverageArea = 500.0, applicationMethod = "Spray",
            curingTime = 24.0, ambientTemperature = 50.0, humidity = 60.0,
            surfacePreparation = "SSPC-SP6"
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun fireProtectionQc_missingFireRating_fails() {
        val outcome = QualityControlEngineNew.fireProtectionQc(
            protectionType = "Intumescent", coatingThickness = 0.8, adhesionStrength = 1.2,
            fireRating = "None", coverageArea = 500.0, applicationMethod = "Spray",
            curingTime = 24.0, ambientTemperature = 25.0, humidity = 60.0,
            surfacePreparation = "SSPC-SP6"
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun masonryQc_lowMortarStrength_fails() {
        val outcome = QualityControlEngineNew.masonryQc(
            masonryType = "Block", blockDimensions = "200x200x400", mortarType = "M10",
            mortarStrength = 3.0, wallThickness = 200.0, plasterThickness = 15.0,
            plasterType = "Cement", surfaceFlatness = 2.0, verticality = 3.0,
            adhesionStrength = 0.4, curingMethod = "Wet", jointThickness = 10.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun flooringQc_lowCompressiveStrength_fails() {
        val outcome = QualityControlEngineNew.flooringQc(
            flooringType = "Granite", slabThickness = 150.0, surfaceFlatness = 2.0,
            compressiveStrength = 20.0, tensileStrength = 3.0, jointSpacing = 5.0,
            jointWidth = 6.0, finishType = "Polished", curingMethod = "Wet", levelness = 5.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun soilImprovementQc_tightSpacing_fails() {
        val outcome = QualityControlEngineNew.soilImprovementQc(
            improvementType = "Stone Columns", improvementDepth = 8.0,
            improvementDiameter = 0.8, spacing = 1.0, preImprovementBearing = 80.0,
            postImprovementBearing = 160.0, preImprovementSPT = 8, postImprovementSPT = 18,
            settlementBefore = 50.0, settlementAfter = 20.0,
            improvementMaterial = "Crushed Stone", qualityControlTest = "Plate Load"
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun drainageQc_zeroFlowRate_fails() {
        val outcome = QualityControlEngineNew.drainageQc(
            pipeMaterial = "RCP", pipeDiameter = 600.0, pipeLength = 100.0, slope = 1.5,
            jointType = "Rubber Gasket", leakTestResult = true, manholeSpacing = 40.0,
            manholeDepth = 3.0, flowRate = 0.0, invertLevel = 0.0, backfillCompaction = 96.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun paintingQc_lowDft_fails() {
        val outcome = QualityControlEngineNew.paintingQc(
            paintType = "Epoxy", dft = 50.0, adhesionStrength = 2.0, colorUniformity = true,
            surfacePreparation = "SSPC-SP6", numberOfCoats = 2, coatingThickness = 0.15,
            fireRating = "None", curingTime = 24.0, ambientTemperature = 25.0, humidity = 60.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun retainingWallQc_aciAllowsLowerCylinderStrength() {
        val outcome = QualityControlEngineNew.retainingWallQc(
            wallHeight = 5.0, wallThickness = 300.0, soilType = "SAND",
            backfillUnitWeight = 18.0, backfillFrictionAngle = 30.0, backfillCohesion = 0.0,
            surchargeLoad = 10.0, groundwaterLevel = 3.0, foundationDepth = 1.5,
            foundationWidth = 4.0, foundationSoilBearing = 200.0,
            concreteStrength = 25.0, steelGrade = 400.0, seismicCoefficient = 0.1,
            designCode = DesignCode.ACI
        )
        assertTrue(outcome.passed)
    }

    @Test
    fun retainingWallQc_ecpRejectsLowerCubeStrength() {
        val outcome = QualityControlEngineNew.retainingWallQc(
            wallHeight = 5.0, wallThickness = 300.0, soilType = "SAND",
            backfillUnitWeight = 18.0, backfillFrictionAngle = 30.0, backfillCohesion = 0.0,
            surchargeLoad = 10.0, groundwaterLevel = 3.0, foundationDepth = 1.5,
            foundationWidth = 4.0, foundationSoilBearing = 200.0,
            concreteStrength = 25.0, steelGrade = 400.0, seismicCoefficient = 0.1,
            designCode = DesignCode.ECP
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun waterTanksQc_aciAllows200mmWall() {
        val outcome = QualityControlEngineNew.waterTanksQc(
            tankType = "Rectangular", tankCapacity = 500.0, tankDimensions = "20x10x3",
            concreteStrength = 30.0, steelGrade = 400.0, wallThickness = 200.0,
            floorThickness = 200.0, roofThickness = 150.0, waterproofingType = "Crystalline",
            leakTestResult = true, hydrostaticTest = true, valveType = "Gate",
            drainageSystem = true, designCode = DesignCode.ACI
        )
        assertTrue(outcome.passed)
    }

    @Test
    fun waterTanksQc_ecpRequires250mmWall() {
        val outcome = QualityControlEngineNew.waterTanksQc(
            tankType = "Rectangular", tankCapacity = 500.0, tankDimensions = "20x10x3",
            concreteStrength = 30.0, steelGrade = 400.0, wallThickness = 200.0,
            floorThickness = 200.0, roofThickness = 150.0, waterproofingType = "Crystalline",
            leakTestResult = true, hydrostaticTest = true, valveType = "Gate",
            drainageSystem = true, designCode = DesignCode.ECP
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun precastQc_aciAllowsLowerCylinderStrength() {
        val outcome = QualityControlEngineNew.precastQc(
            elementType = "Beam", elementDimensions = "300x600x6000", concreteStrength = 25.0,
            steelGrade = 400.0, coverThickness = 40.0, surfaceFinish = "Fair",
            liftingAnchors = true, connectionDetails = "Bolted", transportDamage = false,
            erectionTolerance = 5.0, groutStrength = 50.0, designCode = DesignCode.ACI
        )
        assertTrue(outcome.passed)
    }

    @Test
    fun precastQc_ecpRejectsLowerCubeStrength() {
        val outcome = QualityControlEngineNew.precastQc(
            elementType = "Beam", elementDimensions = "300x600x6000", concreteStrength = 25.0,
            steelGrade = 400.0, coverThickness = 40.0, surfaceFinish = "Fair",
            liftingAnchors = true, connectionDetails = "Bolted", transportDamage = false,
            erectionTolerance = 5.0, groutStrength = 50.0, designCode = DesignCode.ECP
        )
        assertFalse(outcome.passed)
    }

    // ==================================================================
    // INPUT-DRIVEN REGRESSION TESTS
    // Every input must be able to change the outcome.
    // ==================================================================

    /**
     * QC-LAT-1: the lateral row used to compare a single-pile ultimate against the TOTAL lateral load
     * entered, so "overload" meant anything above 9 cu d (L - 1.5d) whatever the pile count. The row now
     * compares the per-pile demand against the per-pile allowable:
     *   9 cu d (L - 1.5d) = 9 x 75 x 0.6 x (15 - 0.9) = 405 x 14.1 = 5710.5 kN
     *   allowable per pile  = 5710.5 / FS 2.5 = 2284.2 kN
     *   demand per pile     = total / 9
     * so the failing case has to be a real overload: 30000 kN total is 30000 / 9 = 3333.333 kN per pile,
     * which is above 2284.2. The old 10000 kN input (1111.111 per pile) is no longer an overload, and it
     * is pinned as a pass in pilingQc_lateralUsesPerPileAllowableWithFs.
     */
    @Test
    fun pilingQc_lateralOverload_fails() {
        val outcome = QualityControlEngineNew.pilingQc(
            pileType = "BORED", pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 9,
            pileSpacing = 1.8, axialLoad = 400.0, lateralLoad = 30000.0, momentLoad = 50.0,
            cu = 75.0, phi = 30.0, gammaSoil = 18.0, waterTableDepth = 3.0,
            safetyFactor = 2.5, pileGroupPattern = "3x3", scourDepth = 0.5,
            capConcreteCover = 75.0, columnWidth = 600.0, columnLength = 600.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun pilingQc_lateralUsesPerPileAllowableWithFs() {
        // QC-LAT-1, arithmetic: cu 75, d 0.6 m, L 15 m -> 9 x 75 x 0.6 x 14.1 = 5710.5 kN ultimate,
        // / 2.5 = 2284.2 kN per pile allowable. 10000 kN over 9 piles = 1111.111 kN per pile, which passes
        // now that the demand is divided and the factor of safety applied; the same input failed under the
        // old row, which compared 5710.5 kN against the 10000 kN total with no FS at all.
        val passing = QualityControlEngineNew.pilingQc(
            pileType = "BORED", pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 9,
            pileSpacing = 1.8, axialLoad = 400.0, lateralLoad = 10000.0, momentLoad = 50.0,
            cu = 75.0, phi = 30.0, gammaSoil = 18.0, waterTableDepth = 3.0,
            safetyFactor = 2.5, pileGroupPattern = "3x3", scourDepth = 0.5,
            capConcreteCover = 75.0, columnWidth = 600.0, columnLength = 600.0
        )
        assertTrue(passing.passed)
        val lateralRow = passing.checks.first { it.reference == "Broms method" }
        assertEquals(2284.2, lateralRow.calculated, 0.1)   // allowable per pile
        assertEquals(1111.111, lateralRow.limit, 0.01)     // demand per pile
        // the same total on one pile is an overload: 10000 kN against 2284.2 kN allowable
        val singlePile = QualityControlEngineNew.pilingQc(
            pileType = "BORED", pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 1,
            pileSpacing = 1.8, axialLoad = 400.0, lateralLoad = 10000.0, momentLoad = 50.0,
            cu = 75.0, phi = 30.0, gammaSoil = 18.0, waterTableDepth = 3.0,
            safetyFactor = 2.5, pileGroupPattern = "3x3", scourDepth = 0.5,
            capConcreteCover = 75.0, columnWidth = 600.0, columnLength = 600.0
        )
        assertFalse(singlePile.checks.first { it.reference == "Broms method" }.passed)
    }

    @Test
    fun pilingQc_axialRowsArePerPile() {
        // QC-LAT-1 arithmetic at cu 75, d 0.6 m, L 15 m, gamma 18, water table 3 m, phi 30:
        //   undrained: shaft 0.6 x 75 x pi x 0.6 x 15 = 1272.345, end 9 x 75 x pi x 0.36 / 4 = 190.852,
        //              total 1463.197 kN
        //   drained:   sigma'v toe = 18 x 3 + 8.19 x 12 = 152.28 kPa, sigma'v avg = 87.912 kPa,
        //              delta = 0.75 x 30 = 22.5 deg, shaft 1029.591, Nq 18.397, end 792.282,
        //              total 1821.873 kN - drained governs
        //   allowable per pile = 1821.873 / 2.5 = 728.749 kN; 1000 kN total over 9 piles = 111.111 kN per
        //   pile, a 6.6x margin, so the outcome passes. Under the old rows the same input failed
        //   (728.749 >= 1000 was false).
        val outcome = QualityControlEngineNew.pilingQc(
            pileType = "BORED", pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 9,
            pileSpacing = 1.8, axialLoad = 1000.0, lateralLoad = 80.0, momentLoad = 150.0,
            cu = 75.0, phi = 30.0, gammaSoil = 18.0, waterTableDepth = 3.0,
            safetyFactor = 2.5, pileGroupPattern = "3x3", scourDepth = 0.5,
            capConcreteCover = 75.0, columnWidth = 600.0, columnLength = 600.0
        )
        assertTrue(outcome.passed)
        val axialRow = outcome.checks.first { it.name.startsWith("Allowable capacity per pile") }
        assertEquals(728.749, axialRow.calculated, 0.01)   // allowable per pile
        assertEquals(111.111, axialRow.limit, 0.01)        // demand per pile
        assertEquals(0.152, outcome.utilizationRatio, 0.001)
    }

    @Test
    fun pilingQc_nonPositiveFactorOfSafetyIsAnInputErrorNotAPass() {
        // QC-LAT-2: a zero or negative factor of safety must not become a capacity. It fails, names the
        // input, and the three rows that divide by it are left out rather than computed with a substitute.
        val outcome = QualityControlEngineNew.pilingQc(
            pileType = "BORED", pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 9,
            pileSpacing = 1.8, axialLoad = 400.0, lateralLoad = 80.0, momentLoad = 50.0,
            cu = 75.0, phi = 30.0, gammaSoil = 18.0, waterTableDepth = 3.0,
            safetyFactor = 0.0, pileGroupPattern = "3x3", scourDepth = 0.5,
            capConcreteCover = 75.0, columnWidth = 600.0, columnLength = 600.0
        )
        assertFalse(outcome.passed)
        val fsRow = outcome.checks.first { it.reference == "Input" }
        assertFalse(fsRow.passed)
        assertTrue(fsRow.name.contains("Factor of safety"))
        assertTrue(outcome.checks.none { it.name.startsWith("Allowable capacity per pile") })
        assertTrue(outcome.checks.none { it.name.startsWith("Allowable lateral capacity per pile") })
        // 11 rows on a valid form, minus the three that divide by the FS, plus the input error
        assertEquals(9, outcome.checks.size)
    }

    @Test
    fun pilingQc_patternMismatch_fails() {
        val outcome = QualityControlEngineNew.pilingQc(
            pileType = "BORED", pileDiameter = 600.0, pileLength = 15.0, numberOfPiles = 9,
            pileSpacing = 1.8, axialLoad = 400.0, lateralLoad = 80.0, momentLoad = 50.0,
            cu = 75.0, phi = 30.0, gammaSoil = 18.0, waterTableDepth = 3.0,
            safetyFactor = 2.5, pileGroupPattern = "2x2", scourDepth = 0.5,
            capConcreteCover = 75.0, columnWidth = 600.0, columnLength = 600.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun retainingWallQc_highSeismicCoefficient_fails() {
        val outcome = QualityControlEngineNew.retainingWallQc(
            wallHeight = 5.0, wallThickness = 300.0, soilType = "SAND",
            backfillUnitWeight = 18.0, backfillFrictionAngle = 30.0, backfillCohesion = 0.0,
            surchargeLoad = 10.0, groundwaterLevel = 3.0, foundationDepth = 1.5,
            foundationWidth = 4.0, foundationSoilBearing = 200.0,
            concreteStrength = 30.0, steelGrade = 400.0, seismicCoefficient = 0.35
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun retainingWallQc_lowSteelGrade_fails() {
        val outcome = QualityControlEngineNew.retainingWallQc(
            wallHeight = 5.0, wallThickness = 300.0, soilType = "SAND",
            backfillUnitWeight = 18.0, backfillFrictionAngle = 30.0, backfillCohesion = 0.0,
            surchargeLoad = 10.0, groundwaterLevel = 3.0, foundationDepth = 1.5,
            foundationWidth = 4.0, foundationSoilBearing = 200.0,
            concreteStrength = 30.0, steelGrade = 280.0, seismicCoefficient = 0.1
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun waterproofingQc_wetSubstrate_fails() {
        val outcome = QualityControlEngineNew.waterproofingQc(
            waterproofingType = "Bituminous Membrane", membraneThickness = 2.0,
            coatingThickness = 1.5, adhesionStrength = 0.6, overlapWidth = 100.0,
            leakTestResult = true, cornerDetails = true, drainageLayer = true,
            protectionLayer = true, substrateCondition = "Wet",
            applicationTemperature = 25.0, curingTime = 24.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun masonryQc_invalidBlockDimensions_fails() {
        val outcome = QualityControlEngineNew.masonryQc(
            masonryType = "Block", blockDimensions = "200x", mortarType = "M10",
            mortarStrength = 10.0, wallThickness = 200.0, plasterThickness = 15.0,
            plasterType = "Cement", surfaceFlatness = 2.0, verticality = 3.0,
            adhesionStrength = 0.4, curingMethod = "Wet", jointThickness = 10.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun flooringQc_unknownFinish_fails() {
        val outcome = QualityControlEngineNew.flooringQc(
            flooringType = "Granite", slabThickness = 150.0, surfaceFlatness = 2.0,
            compressiveStrength = 30.0, tensileStrength = 3.0, jointSpacing = 5.0,
            jointWidth = 6.0, finishType = "Unknown", curingMethod = "Wet", levelness = 5.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun precastQc_lowSteelGrade_fails() {
        val outcome = QualityControlEngineNew.precastQc(
            elementType = "Beam", elementDimensions = "300x600x6000", concreteStrength = 40.0,
            steelGrade = 280.0, coverThickness = 40.0, surfaceFinish = "Fair",
            liftingAnchors = true, connectionDetails = "Bolted", transportDamage = false,
            erectionTolerance = 5.0, groutStrength = 50.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun postTensionQc_unknownAnchorage_fails() {
        val outcome = QualityControlEngineNew.postTensionQc(
            tendonType = "7-wire strand", tendonDiameter = 15.2, jackingForce = 1500.0,
            elongation = 180.0, expectedElongation = 180.0, groutStrength = 35.0,
            groutFlow = 20.0, anchorageType = "Unknown", ductMaterial = "HDPE",
            corrosionProtection = "Galvanized", stressLoss = 15.0,
            frictionCoefficient = 0.20, wobbleCoefficient = 0.002
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun groutingQc_shortCuring_fails() {
        val outcome = QualityControlEngineNew.groutingQc(
            groutType = "Cementitious", flowTime = 20.0, shrinkage = 0.05,
            compressiveStrength = 40.0, viscosity = 500.0, gelTime = 10.0,
            bondStrength = 2.0, injectionPressure = 0.35, injectionVolume = 100.0,
            curingTime = 2.0, substrateCondition = "Clean"
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun soilImprovementQc_insufficientSettlementReduction_fails() {
        val outcome = QualityControlEngineNew.soilImprovementQc(
            improvementType = "Stone Columns", improvementDepth = 8.0,
            improvementDiameter = 0.8, spacing = 2.0, preImprovementBearing = 80.0,
            postImprovementBearing = 160.0, preImprovementSPT = 8, postImprovementSPT = 18,
            settlementBefore = 100.0, settlementAfter = 80.0,
            improvementMaterial = "Crushed Stone", qualityControlTest = "Plate Load"
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun waterTanksQc_dimensionsMismatch_fails() {
        val outcome = QualityControlEngineNew.waterTanksQc(
            tankType = "Rectangular", tankCapacity = 500.0, tankDimensions = "40x20x5",
            concreteStrength = 30.0, steelGrade = 400.0, wallThickness = 250.0,
            floorThickness = 200.0, roofThickness = 150.0, waterproofingType = "Crystalline",
            leakTestResult = true, hydrostaticTest = true, valveType = "Gate",
            drainageSystem = true
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun drainageQc_unknownJointType_fails() {
        val outcome = QualityControlEngineNew.drainageQc(
            pipeMaterial = "RCP", pipeDiameter = 600.0, pipeLength = 100.0, slope = 1.5,
            jointType = "Unknown", leakTestResult = true, manholeSpacing = 40.0,
            manholeDepth = 3.0, flowRate = 150.0, invertLevel = 0.0, backfillCompaction = 96.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun paintingQc_intumescentWithoutFireRating_fails() {
        val outcome = QualityControlEngineNew.paintingQc(
            paintType = "Intumescent", dft = 150.0, adhesionStrength = 2.0,
            colorUniformity = true, surfacePreparation = "SSPC-SP6", numberOfCoats = 2,
            coatingThickness = 0.15, fireRating = "None", curingTime = 24.0,
            ambientTemperature = 25.0, humidity = 60.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun siteWorksQc_missingFirstAidKit_fails() {
        val outcome = QualityControlEngineNew.siteWorksQc(
            gradingLevel = 100.0, slope = 0.5, fenceType = "Chain Link",
            gateType = "Swing", lightingType = "LED", landscapingType = "Grass",
            pavementType = "Interlock", drainageSystem = true, safetySigns = true,
            fireExtinguishers = true, firstAidKit = false
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun fireProtectionQc_highHumidity_fails() {
        val outcome = QualityControlEngineNew.fireProtectionQc(
            protectionType = "Intumescent", coatingThickness = 0.8, adhesionStrength = 1.2,
            fireRating = "2 hr", coverageArea = 500.0, applicationMethod = "Spray",
            curingTime = 24.0, ambientTemperature = 25.0, humidity = 95.0,
            surfacePreparation = "SSPC-SP6"
        )
        assertFalse(outcome.passed)
    }
    @Test
    fun masonryQc_thinWallOrPlaster_fails() {
        val outcome = QualityControlEngineNew.masonryQc(
            masonryType = "Block", blockDimensions = "200x200x400", mortarType = "M10",
            mortarStrength = 10.0, wallThickness = 90.0, plasterThickness = 30.0,
            plasterType = "Cement", surfaceFlatness = 2.0, verticality = 3.0,
            adhesionStrength = 0.4, curingMethod = "Wet", jointThickness = 10.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun drainageQc_unknownPipeMaterial_fails() {
        val outcome = QualityControlEngineNew.drainageQc(
            pipeMaterial = "Bamboo", pipeDiameter = 600.0, pipeLength = 100.0, slope = 1.5,
            jointType = "Rubber Gasket", leakTestResult = true, manholeSpacing = 40.0,
            manholeDepth = 3.0, flowRate = 150.0, invertLevel = -2.0, backfillCompaction = 96.0
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun retainingWallQc_slenderWall_fails() {
        val outcome = QualityControlEngineNew.retainingWallQc(
            wallHeight = 7.0, wallThickness = 300.0, soilType = "SAND",
            backfillUnitWeight = 18.0, backfillFrictionAngle = 30.0, backfillCohesion = 0.0,
            surchargeLoad = 10.0, groundwaterLevel = 3.0, foundationDepth = 1.5,
            foundationWidth = 5.0, foundationSoilBearing = 250.0,
            concreteStrength = 30.0, steelGrade = 400.0, seismicCoefficient = 0.1
        )
        assertFalse(outcome.passed)
    }

    @Test
    fun siteWorksQc_negativeCrossFallWithinTolerance_passes() {
        val outcome = QualityControlEngineNew.siteWorksQc(
            gradingLevel = -5.0, slope = -0.5, fenceType = "Chain Link",
            gateType = "Swing", lightingType = "LED", landscapingType = "Grass",
            pavementType = "Interlock", drainageSystem = true, safetySigns = true,
            fireExtinguishers = true, firstAidKit = true
        )
        assertTrue(outcome.passed)
    }
}
